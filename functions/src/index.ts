import * as crypto from "crypto";
import * as admin from "firebase-admin";
import { getFirestore } from "firebase-admin/firestore";
import { HttpsError, onCall, onRequest } from "firebase-functions/v2/https";
import { onSchedule } from "firebase-functions/v2/scheduler";

admin.initializeApp();
const DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || "ai-studio-android-bridesdr-c949f129-0eb2-421f-be9f-99dbcb91e889";
const db = getFirestore(admin.app(), DATABASE_ID);
const REGION = "asia-south1"; // Mumbai — lowest latency for Visakhapatnam, India

const DEV_DAILY_DEFAULTS: Record<string, { vehicleCategory: string; priceInr: number }> = {
  DEV_DAILY_BIKE_TAXI: { vehicleCategory: "BIKE_TAXI", priceInr: 18 },
  DEV_DAILY_AUTO_RICKSHAW: { vehicleCategory: "AUTO_RICKSHAW", priceInr: 27 },
  DEV_DAILY_CAR_TAXI: { vehicleCategory: "CAR_TAXI", priceInr: 45 },
};

const IST_OFFSET_MS = 5.5 * 60 * 60 * 1000;

/**
 * Computes midnight (23:59:59.999) in Asia/Kolkata for the expiry calendar date.
 * Grace period continues until midnight Asia/Kolkata on the applicable expiry date.
 */
function computeIstGraceEnd(expiryDateUtc: Date): admin.firestore.Timestamp {
  const istShifted = new Date(expiryDateUtc.getTime() + IST_OFFSET_MS);
  const year = istShifted.getUTCFullYear();
  const month = istShifted.getUTCMonth();
  const day = istShifted.getUTCDate();
  const istEndOfDayAsUtcMs = Date.UTC(year, month, day, 23, 59, 59, 999) - IST_OFFSET_MS;
  return admin.firestore.Timestamp.fromMillis(istEndOfDayAsUtcMs);
}

function isDriverSubscriptionEligible(driver: FirebaseFirestore.DocumentData, nowMs: number): boolean {
  const status = driver.subscriptionStatus;
  if (status !== "ACTIVE" && status !== "GRACE_PERIOD") return false;
  const graceTs = driver.subscriptionGraceUntil as admin.firestore.Timestamp | undefined;
  if (!graceTs) return false;
  return nowMs <= graceTs.toMillis();
}

function requireAuthUid(request: { auth?: { uid: string } }): string {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Authentication is required.");
  }
  return request.auth.uid;
}

/**
 * 1. Atomic, idempotent ride offer acceptance.
 * Never allows client-side self-assignment or conflicting concurrent rides.
 */
export const acceptRideOffer = onCall(
  { region: REGION, enforceAppCheck: true },
  async (request) => {
    const driverId = requireAuthUid(request);
    const { rideId, idempotencyKey } = request.data as { rideId?: string; idempotencyKey?: string };
    if (!rideId || !idempotencyKey) {
      throw new HttpsError("invalid-argument", "rideId and idempotencyKey are required.");
    }

    const driverRef = db.collection("drivers").doc(driverId);
    const offerRef = driverRef.collection("rideOffers").doc(rideId);
    const rideRef = db.collection("rides").doc(rideId);
    const idemRef = db.collection("idempotencyKeys").doc(`${driverId}_accept_${idempotencyKey}`);

    return db.runTransaction(async (tx) => {
      const existingIdem = await tx.get(idemRef);
      if (existingIdem.exists) {
        return existingIdem.data()!.response;
      }

      const [driverSnap, offerSnap, rideSnap] = await Promise.all([
        tx.get(driverRef),
        tx.get(offerRef),
        tx.get(rideRef),
      ]);

      if (!driverSnap.exists) throw new HttpsError("failed-precondition", "Driver profile not found.");
      if (!offerSnap.exists) throw new HttpsError("not-found", "Ride offer no longer exists.");
      if (!rideSnap.exists) throw new HttpsError("not-found", "Ride does not exist.");

      const driver = driverSnap.data()!;
      const offer = offerSnap.data()!;
      const ride = rideSnap.data()!;
      const now = admin.firestore.Timestamp.now();
      const nowMs = now.toMillis();

      if (driver.approvalStatus !== "APPROVED") {
        throw new HttpsError("permission-denied", "Only admin-approved drivers can accept rides.");
      }
      if (!driver.online) {
        throw new HttpsError("failed-precondition", "Driver must be online to accept rides.");
      }
      if (!isDriverSubscriptionEligible(driver, nowMs)) {
        throw new HttpsError("failed-precondition", "Subscription expired past midnight IST grace period.");
      }
      if (driver.activeRideId) {
        throw new HttpsError("already-exists", "Driver already has an active ride.");
      }
      if (offer.status !== "PENDING") {
        throw new HttpsError("failed-precondition", `Offer already ${offer.status}.`);
      }
      if ((offer.expiresAt as admin.firestore.Timestamp).toMillis() < nowMs) {
        tx.update(offerRef, { status: "EXPIRED", updatedAt: now });
        throw new HttpsError("deadline-exceeded", "Ride offer expired.");
      }
      if (ride.status !== "SEARCHING" || ride.driverId) {
        tx.update(offerRef, { status: "EXPIRED", updatedAt: now });
        throw new HttpsError("already-exists", "Ride was already assigned to another driver.");
      }
      if (ride.vehicleCategory !== driver.vehicleCategory) {
        throw new HttpsError("failed-precondition", "Vehicle category mismatch.");
      }

      const historyEntry = { status: "DRIVER_ASSIGNED", timestamp: now, actorRole: "DRIVER", actorId: driverId };
      const existingHistory = Array.isArray(ride.statusHistory) ? ride.statusHistory : [];

      tx.update(rideRef, {
        driverId,
        driverName: driver.fullName,
        driverVehicleNumber: driver.vehicleRegistrationNumber,
        driverVehicleModel: driver.vehicleModel,
        status: "DRIVER_ASSIGNED",
        assignedAt: now,
        updatedAt: now,
        statusHistory: [...existingHistory, historyEntry],
      });
      tx.update(offerRef, { status: "ACCEPTED", updatedAt: now });
      tx.update(driverRef, { activeRideId: rideId, updatedAt: now });

      const response = { rideId, status: "DRIVER_ASSIGNED" };
      tx.set(idemRef, { response, createdAt: now });
      return response;
    });
  }
);

export const rejectRideOffer = onCall(
  { region: REGION, enforceAppCheck: true },
  async (request) => {
    const driverId = requireAuthUid(request);
    const { rideId } = request.data as { rideId?: string };
    if (!rideId) throw new HttpsError("invalid-argument", "rideId is required.");

    const offerRef = db.collection("drivers").doc(driverId).collection("rideOffers").doc(rideId);
    const now = admin.firestore.Timestamp.now();

    await db.runTransaction(async (tx) => {
      const offerSnap = await tx.get(offerRef);
      if (!offerSnap.exists) return;
      if (offerSnap.data()!.status === "PENDING") {
        tx.update(offerRef, { status: "REJECTED", updatedAt: now });
      }
    });
    return { rideId, status: "REJECTED" };
  }
);

export const markDriverArrived = onCall(
  { region: REGION, enforceAppCheck: true },
  async (request) => {
    const driverId = requireAuthUid(request);
    const { rideId } = request.data as { rideId?: string };
    if (!rideId) throw new HttpsError("invalid-argument", "rideId is required.");

    const rideRef = db.collection("rides").doc(rideId);
    const now = admin.firestore.Timestamp.now();

    await db.runTransaction(async (tx) => {
      const snap = await tx.get(rideRef);
      if (!snap.exists) throw new HttpsError("not-found", "Ride not found.");
      const ride = snap.data()!;
      if (ride.driverId !== driverId) throw new HttpsError("permission-denied", "Not assigned to this ride.");
      if (ride.status === "DRIVER_ARRIVED") return; // idempotent
      if (ride.status !== "DRIVER_ASSIGNED") {
        throw new HttpsError("failed-precondition", `Cannot mark arrived from ${ride.status}.`);
      }
      const existingHistory = Array.isArray(ride.statusHistory) ? ride.statusHistory : [];
      tx.update(rideRef, {
        status: "DRIVER_ARRIVED",
        arrivedAt: now,
        updatedAt: now,
        statusHistory: [...existingHistory, { status: "DRIVER_ARRIVED", timestamp: now, actorRole: "DRIVER", actorId: driverId }],
      });
    });
    return { rideId, status: "DRIVER_ARRIVED" };
  }
);

/**
 * Validates customer 4-digit ride start OTP server-side before starting trip.
 */
export const startRideTrip = onCall(
  { region: REGION, enforceAppCheck: true },
  async (request) => {
    const driverId = requireAuthUid(request);
    const { rideId, startOtp } = request.data as { rideId?: string; startOtp?: string };
    if (!rideId || !startOtp) {
      throw new HttpsError("invalid-argument", "rideId and startOtp are required.");
    }

    const rideRef = db.collection("rides").doc(rideId);
    const now = admin.firestore.Timestamp.now();

    await db.runTransaction(async (tx) => {
      const snap = await tx.get(rideRef);
      if (!snap.exists) throw new HttpsError("not-found", "Ride not found.");
      const ride = snap.data()!;
      if (ride.driverId !== driverId) throw new HttpsError("permission-denied", "Not assigned to this ride.");
      if (ride.status === "IN_PROGRESS") return;
      if (ride.status !== "DRIVER_ARRIVED") {
        throw new HttpsError("failed-precondition", "Driver must arrive at pickup before starting trip.");
      }

      const expectedOtpHash = ride.startOtpHash as string | undefined;
      const providedHash = crypto.createHash("sha256").update(startOtp.trim()).digest("hex");
      if (expectedOtpHash && expectedOtpHash !== providedHash) {
        throw new HttpsError("permission-denied", "Invalid customer start OTP.");
      }
      if (!expectedOtpHash && ride.startOtp && ride.startOtp !== startOtp.trim()) {
        throw new HttpsError("permission-denied", "Invalid customer start OTP.");
      }

      const existingHistory = Array.isArray(ride.statusHistory) ? ride.statusHistory : [];
      tx.update(rideRef, {
        status: "IN_PROGRESS",
        startedAt: now,
        updatedAt: now,
        statusHistory: [...existingHistory, { status: "IN_PROGRESS", timestamp: now, actorRole: "DRIVER", actorId: driverId }],
      });
    });
    return { rideId, status: "IN_PROGRESS" };
  }
);

/**
 * Completes an active ride atomically and writes DriverEarning ledger.
 * Explicitly permits an already active ride to finish even if subscription expired mid-trip.
 */
export const completeRideTrip = onCall(
  { region: REGION, enforceAppCheck: true },
  async (request) => {
    const driverId = requireAuthUid(request);
    const { rideId, actualDistanceKm, paymentCollected, idempotencyKey } = request.data as {
      rideId?: string;
      actualDistanceKm?: number;
      paymentCollected?: boolean;
      idempotencyKey?: string;
    };
    if (!rideId || !idempotencyKey) {
      throw new HttpsError("invalid-argument", "rideId and idempotencyKey are required.");
    }

    const rideRef = db.collection("rides").doc(rideId);
    const driverRef = db.collection("drivers").doc(driverId);
    const commissionRef = db.collection("platformConfig").doc("commission");
    const earningRef = db.collection("driverEarnings").doc(rideId);
    const now = admin.firestore.Timestamp.now();

    return db.runTransaction(async (tx) => {
      const [rideSnap, commSnap, earningSnap] = await Promise.all([
        tx.get(rideRef),
        tx.get(commissionRef),
        tx.get(earningRef),
      ]);
      if (!rideSnap.exists) throw new HttpsError("not-found", "Ride not found.");
      const ride = rideSnap.data()!;
      if (ride.driverId !== driverId) throw new HttpsError("permission-denied", "Not assigned to this ride.");
      if (ride.status === "COMPLETED" && earningSnap.exists) {
        return { rideId, status: "COMPLETED", finalFareInr: ride.finalFareInr };
      }
      if (ride.status !== "IN_PROGRESS") {
        throw new HttpsError("failed-precondition", `Cannot complete ride from ${ride.status}.`);
      }

      const finalFareInr = Number(ride.estimatedFareInr ?? 0);
      const commData = commSnap.exists ? commSnap.data()! : { enabled: false, ratePercent: 0 };
      const commissionEnabled = commData.enabled === true;
      const ratePercent = commissionEnabled ? Number(commData.ratePercent ?? 0) : 0;
      const commissionInr = Math.round((finalFareInr * ratePercent) / 100 * 100) / 100;
      const netDriverEarningInr = Math.max(0, Math.round((finalFareInr - commissionInr) * 100) / 100);

      const existingHistory = Array.isArray(ride.statusHistory) ? ride.statusHistory : [];
      tx.update(rideRef, {
        status: "COMPLETED",
        actualDistanceKm: typeof actualDistanceKm === "number" ? actualDistanceKm : ride.estimatedDistanceKm,
        finalFareInr,
        paymentCollected: paymentCollected ?? (ride.paymentMethod === "CASH"),
        completedAt: now,
        updatedAt: now,
        statusHistory: [...existingHistory, { status: "COMPLETED", timestamp: now, actorRole: "DRIVER", actorId: driverId }],
      });

      tx.set(earningRef, {
        driverId,
        rideId,
        grossFareInr: finalFareInr,
        commissionInr,
        netDriverEarningInr,
        paymentMethod: ride.paymentMethod,
        rideCompletedAt: now,
        createdAt: now,
      });

      tx.update(driverRef, {
        activeRideId: admin.firestore.FieldValue.delete(),
        updatedAt: now,
      });

      return { rideId, status: "COMPLETED", finalFareInr, netDriverEarningInr };
    });
  }
);

export const cancelActiveRide = onCall(
  { region: REGION, enforceAppCheck: true },
  async (request) => {
    const driverId = requireAuthUid(request);
    const { rideId, reason } = request.data as { rideId?: string; reason?: string };
    if (!rideId || !reason || reason.trim().length < 3) {
      throw new HttpsError("invalid-argument", "rideId and valid cancellation reason are required.");
    }

    const rideRef = db.collection("rides").doc(rideId);
    const driverRef = db.collection("drivers").doc(driverId);
    const now = admin.firestore.Timestamp.now();

    await db.runTransaction(async (tx) => {
      const snap = await tx.get(rideRef);
      if (!snap.exists) throw new HttpsError("not-found", "Ride not found.");
      const ride = snap.data()!;
      if (ride.driverId !== driverId) throw new HttpsError("permission-denied", "Not assigned to this ride.");
      if (ride.status !== "DRIVER_ASSIGNED" && ride.status !== "DRIVER_ARRIVED") {
        throw new HttpsError("failed-precondition", "Cannot cancel trip once in progress or completed.");
      }

      const existingHistory = Array.isArray(ride.statusHistory) ? ride.statusHistory : [];
      tx.update(rideRef, {
        status: "CANCELLED_BY_DRIVER",
        cancellationReason: reason.trim().slice(0, 240),
        cancelledAt: now,
        updatedAt: now,
        statusHistory: [...existingHistory, { status: "CANCELLED_BY_DRIVER", timestamp: now, actorRole: "DRIVER", actorId: driverId }],
      });
      tx.update(driverRef, {
        activeRideId: admin.firestore.FieldValue.delete(),
        updatedAt: now,
      });
    });

    return { rideId, status: "CANCELLED_BY_DRIVER" };
  }
);

/**
 * Creates a server-side subscription payment order (manual renewal only).
 * Weekly and monthly plans must be configured by admin in `subscriptionPlans`.
 */
export const createSubscriptionOrder = onCall(
  { region: REGION, enforceAppCheck: true },
  async (request) => {
    const driverId = requireAuthUid(request);
    const { planId, idempotencyKey } = request.data as { planId?: string; idempotencyKey?: string };
    if (!planId || !idempotencyKey) {
      throw new HttpsError("invalid-argument", "planId and idempotencyKey are required.");
    }

    const [driverSnap, planSnap] = await Promise.all([
      db.collection("drivers").doc(driverId).get(),
      db.collection("subscriptionPlans").doc(planId).get(),
    ]);

    if (!driverSnap.exists) throw new HttpsError("failed-precondition", "Driver profile not found.");

    const driver = driverSnap.data()!;
    let plan: FirebaseFirestore.DocumentData;
    if (planSnap.exists) {
      plan = planSnap.data()!;
    } else if (DEV_DAILY_DEFAULTS[planId]) {
      const devDef = DEV_DAILY_DEFAULTS[planId];
      plan = {
        planType: "DAILY",
        vehicleCategory: devDef.vehicleCategory,
        durationDays: 1,
        priceInr: devDef.priceInr,
        developmentDefault: true,
        active: true,
        currency: "INR",
      };
    } else {
      throw new HttpsError("not-found", "Subscription plan not found.");
    }

    if (!plan.active || typeof plan.priceInr !== "number" || plan.priceInr <= 0) {
      throw new HttpsError("failed-precondition", "Plan is not active or admin pricing is not configured.");
    }
    if (plan.vehicleCategory !== driver.vehicleCategory) {
      throw new HttpsError("failed-precondition", "Plan does not match driver vehicle category.");
    }

    const paymentRef = db.collection("subscriptionPayments").doc(`${driverId}_${idempotencyKey}`);
    const existing = await paymentRef.get();
    if (existing.exists) {
      return {
        paymentId: existing.id,
        gatewayOrderId: existing.data()!.gatewayOrderId,
        amountInr: existing.data()!.amountInr,
        currency: "INR",
      };
    }

    // Integrate payment gateway (e.g., Razorpay Orders API) using secret env var process.env.RAZORPAY_KEY_SECRET
    const gatewayOrderId = `order_brides_${crypto.randomUUID().replace(/-/g, "").slice(0, 16)}`;
    const now = admin.firestore.Timestamp.now();

    await paymentRef.set({
      driverId,
      planId,
      planType: plan.planType,
      vehicleCategory: plan.vehicleCategory,
      amountInr: plan.priceInr,
      currency: "INR",
      paymentMode: "GATEWAY",
      gatewayOrderId,
      idempotencyKey,
      status: "CREATED",
      createdAt: now,
      updatedAt: now,
    });

    return { paymentId: paymentRef.id, gatewayOrderId, amountInr: plan.priceInr, currency: "INR" };
  }
);

/**
 * Verifies gateway signature on the server before activating driver subscription.
 * Never activates subscription from client-side claims alone.
 */
export const verifySubscriptionPayment = onCall(
  { region: REGION, enforceAppCheck: true },
  async (request) => {
    const driverId = requireAuthUid(request);
    const { paymentId, gatewayOrderId, gatewayPaymentId, gatewaySignature } = request.data as {
      paymentId?: string;
      gatewayOrderId?: string;
      gatewayPaymentId?: string;
      gatewaySignature?: string;
    };
    if (!paymentId || !gatewayOrderId || !gatewayPaymentId || !gatewaySignature) {
      throw new HttpsError("invalid-argument", "Missing payment verification fields.");
    }

    const gatewaySecret = process.env.PAYMENT_GATEWAY_WEBHOOK_SECRET;
    if (!gatewaySecret) {
      throw new HttpsError("failed-precondition", "Payment gateway secret is not configured on backend.");
    }

    const expectedSig = crypto
      .createHmac("sha256", gatewaySecret)
      .update(`${gatewayOrderId}|${gatewayPaymentId}`)
      .digest("hex");

    if (!crypto.timingSafeEqual(Buffer.from(expectedSig), Buffer.from(gatewaySignature))) {
      throw new HttpsError("permission-denied", "Payment signature verification failed.");
    }

    const paymentRef = db.collection("subscriptionPayments").doc(paymentId);
    const driverRef = db.collection("drivers").doc(driverId);

    return db.runTransaction(async (tx) => {
      const [paySnap, drvSnap] = await Promise.all([tx.get(paymentRef), tx.get(driverRef)]);
      if (!paySnap.exists) throw new HttpsError("not-found", "Payment order not found.");
      const pay = paySnap.data()!;
      if (pay.driverId !== driverId || pay.gatewayOrderId !== gatewayOrderId) {
        throw new HttpsError("permission-denied", "Payment ownership mismatch.");
      }
      if (pay.status === "VERIFIED_PAID") {
        return { status: "ACTIVE", periodExpiresAt: pay.periodExpiresAt, graceUntil: pay.graceUntil };
      }

      const planSnap = await tx.get(db.collection("subscriptionPlans").doc(pay.planId));
      const durationDays = Number(planSnap.data()?.durationDays ?? 1);
      const now = admin.firestore.Timestamp.now();
      const existingGrace = drvSnap.data()?.subscriptionGraceUntil as admin.firestore.Timestamp | undefined;
      const baseStartMs = existingGrace && existingGrace.toMillis() > now.toMillis()
        ? existingGrace.toMillis()
        : now.toMillis();

      const periodStartAt = admin.firestore.Timestamp.fromMillis(baseStartMs);
      const expiryDate = new Date(baseStartMs + durationDays * 24 * 60 * 60 * 1000);
      const periodExpiresAt = admin.firestore.Timestamp.fromDate(expiryDate);
      const graceUntil = computeIstGraceEnd(expiryDate);

      tx.update(paymentRef, {
        gatewayPaymentId,
        status: "VERIFIED_PAID",
        periodStartAt,
        periodExpiresAt,
        graceUntil,
        updatedAt: now,
      });

      tx.update(driverRef, {
        subscriptionPlanType: pay.planType,
        subscriptionStatus: "ACTIVE",
        subscriptionStartAt: periodStartAt,
        subscriptionExpiresAt: periodExpiresAt,
        subscriptionGraceUntil: graceUntil,
        updatedAt: now,
      });

      return { status: "ACTIVE", periodExpiresAt, graceUntil };
    });
  }
);

/**
 * Webhook endpoint for asynchronous gateway confirmation.
 */
export const paymentGatewayWebhook = onRequest({ region: REGION }, async (req, res) => {
  const secret = process.env.PAYMENT_GATEWAY_WEBHOOK_SECRET;
  const sig = req.header("x-razorpay-signature");
  if (!secret || !sig) {
    res.status(401).send("Unauthorized");
    return;
  }
  const expected = crypto.createHmac("sha256", secret).update(req.rawBody).digest("hex");
  if (!crypto.timingSafeEqual(Buffer.from(expected), Buffer.from(sig))) {
    res.status(403).send("Invalid signature");
    return;
  }
  res.status(200).json({ received: true });
});

/**
 * Scheduled job to transition expired subscriptions past midnight Asia/Kolkata grace period.
 */
export const enforceSubscriptionGraceExpiry = onSchedule(
  { schedule: "every 15 minutes", timeZone: "Asia/Kolkata", region: REGION },
  async () => {
    const now = admin.firestore.Timestamp.now();
    const expiredSnap = await db
      .collection("drivers")
      .where("subscriptionStatus", "in", ["ACTIVE", "GRACE_PERIOD"])
      .where("subscriptionGraceUntil", "<", now)
      .limit(200)
      .get();

    const batch = db.batch();
    for (const doc of expiredSnap.docs) {
      const data = doc.data();
      const updates: Record<string, unknown> = {
        subscriptionStatus: "EXPIRED",
        updatedAt: now,
      };
      // Only force offline if driver does not have an active ride in progress
      if (!data.activeRideId) {
        updates.online = false;
      }
      batch.update(doc.ref, updates);
    }
    if (!expiredSnap.empty) {
      await batch.commit();
    }
  }
);

/**
 * Admin-only KYC & driver approval action with immutable audit logging.
 */
export const adminReviewDriver = onCall(
  { region: REGION, enforceAppCheck: true },
  async (request) => {
    const adminId = requireAuthUid(request);
    const adminSnap = await db.collection("admins").doc(adminId).get();
    if (!adminSnap.exists) {
      throw new HttpsError("permission-denied", "Admin privileges required.");
    }

    const { driverId, approvalStatus, approvalNote } = request.data as {
      driverId?: string;
      approvalStatus?: "PENDING" | "APPROVED" | "REJECTED" | "SUSPENDED";
      approvalNote?: string;
    };
    if (!driverId || !approvalStatus) {
      throw new HttpsError("invalid-argument", "driverId and approvalStatus are required.");
    }

    const now = admin.firestore.Timestamp.now();
    const driverRef = db.collection("drivers").doc(driverId);
    const auditRef = db.collection("auditLogs").doc();

    await db.runTransaction(async (tx) => {
      const drv = await tx.get(driverRef);
      if (!drv.exists) throw new HttpsError("not-found", "Driver not found.");
      const prevStatus = drv.data()!.approvalStatus;

      const updateFields: Record<string, unknown> = {
        approvalStatus,
        approvalNote: approvalNote ?? "",
        updatedAt: now,
      };
      if (approvalStatus !== "APPROVED") {
        updateFields.online = false;
      }
      tx.update(driverRef, updateFields);
      tx.set(auditRef, {
        action: "DRIVER_APPROVAL_CHANGED",
        actorAdminId: adminId,
        targetDriverId: driverId,
        previousStatus: prevStatus,
        newStatus: approvalStatus,
        note: approvalNote ?? "",
        createdAt: now,
      });
    });

    return { driverId, approvalStatus };
  }
);

/**
 * Admin-only verification for driver-submitted manual UPI UTR subscription payments.
 * Approving marks the payment VERIFIED_PAID and activates the driver's subscription with IST midnight grace.
 */
export const adminApproveSubscriptionPayment = onCall(
  { region: REGION, enforceAppCheck: true },
  async (request) => {
    const adminId = requireAuthUid(request);
    const adminSnap = await db.collection("admins").doc(adminId).get();
    if (!adminSnap.exists) {
      throw new HttpsError("permission-denied", "Admin privileges required.");
    }

    const { paymentId, approve, rejectionReason } = request.data as {
      paymentId?: string;
      approve?: boolean;
      rejectionReason?: string;
    };
    if (!paymentId || typeof approve !== "boolean") {
      throw new HttpsError("invalid-argument", "paymentId and approve (boolean) are required.");
    }

    const paymentRef = db.collection("subscriptionPayments").doc(paymentId);
    const auditRef = db.collection("auditLogs").doc();

    return db.runTransaction(async (tx) => {
      const paySnap = await tx.get(paymentRef);
      if (!paySnap.exists) throw new HttpsError("not-found", "Subscription payment not found.");
      const pay = paySnap.data()!;
      if (pay.status === "VERIFIED_PAID") {
        return { paymentId, status: "VERIFIED_PAID" };
      }

      const now = admin.firestore.Timestamp.now();
      if (!approve) {
        tx.update(paymentRef, {
          status: "REJECTED",
          rejectionReason: (rejectionReason || "UTR verification failed").slice(0, 240),
          updatedAt: now,
        });
        tx.set(auditRef, {
          action: "SUBSCRIPTION_PAYMENT_REJECTED",
          actorAdminId: adminId,
          targetDriverId: pay.driverId,
          paymentId,
          note: rejectionReason ?? "",
          createdAt: now,
        });
        return { paymentId, status: "REJECTED" };
      }

      const driverRef = db.collection("drivers").doc(pay.driverId);
      const [drvSnap, planSnap] = await Promise.all([
        tx.get(driverRef),
        tx.get(db.collection("subscriptionPlans").doc(pay.planId)),
      ]);
      if (!drvSnap.exists) throw new HttpsError("not-found", "Driver profile not found.");

      const fallbackDays = pay.planType === "MONTHLY" ? 30 : pay.planType === "WEEKLY" ? 7 : 1;
      const durationDays = Number(planSnap.data()?.durationDays ?? fallbackDays);
      const existingGrace = drvSnap.data()?.subscriptionGraceUntil as admin.firestore.Timestamp | undefined;
      const baseStartMs = existingGrace && existingGrace.toMillis() > now.toMillis()
        ? existingGrace.toMillis()
        : now.toMillis();

      const periodStartAt = admin.firestore.Timestamp.fromMillis(baseStartMs);
      const expiryDate = new Date(baseStartMs + durationDays * 24 * 60 * 60 * 1000);
      const periodExpiresAt = admin.firestore.Timestamp.fromDate(expiryDate);
      const graceUntil = computeIstGraceEnd(expiryDate);

      tx.update(paymentRef, {
        status: "VERIFIED_PAID",
        periodStartAt,
        periodExpiresAt,
        graceUntil,
        updatedAt: now,
      });
      tx.update(driverRef, {
        subscriptionPlanType: pay.planType,
        subscriptionStatus: "ACTIVE",
        subscriptionStartAt: periodStartAt,
        subscriptionExpiresAt: periodExpiresAt,
        subscriptionGraceUntil: graceUntil,
        updatedAt: now,
      });
      tx.set(auditRef, {
        action: "SUBSCRIPTION_PAYMENT_APPROVED",
        actorAdminId: adminId,
        targetDriverId: pay.driverId,
        paymentId,
        planType: pay.planType,
        amountInr: pay.amountInr,
        createdAt: now,
      });

      return { paymentId, status: "VERIFIED_PAID", periodExpiresAt, graceUntil };
    });
  }
);
