import * as crypto from "crypto";
import * as https from "https";
import * as admin from "firebase-admin";
import { getFirestore } from "firebase-admin/firestore";
import { onDocumentCreated } from "firebase-functions/v2/firestore";
import { HttpsError, onCall, onRequest } from "firebase-functions/v2/https";
import { onSchedule } from "firebase-functions/v2/scheduler";

admin.initializeApp();
const DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || "ai-studio-android-bridesdr-c949f129-0eb2-421f-be9f-99dbcb91e889";
const db = getFirestore(admin.app(), DATABASE_ID);
const REGION = "asia-south1"; // Mumbai — lowest latency for Visakhapatnam, India
const ENFORCE_APP_CHECK = process.env.ENFORCE_APP_CHECK === "true";

const RIDE_OFFER_WINDOW_MS = 15_000; // 15-second alert window per broadcast round
const OFFER_ACCEPT_NETWORK_GRACE_MS = 3_000;
const DEFAULT_DISPATCH_RADIUS_KM = 5.0;
const MAX_BROADCAST_ROUNDS = 12;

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

function haversineDistanceKm(lat1: number, lng1: number, lat2: number, lng2: number): number {
  const toRad = (deg: number) => (deg * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLng = toRad(lng2 - lng1);
  const a =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) *
    Math.sin(dLng / 2) * Math.sin(dLng / 2);
  return 6371 * (2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a)));
}

async function getDispatchRadiusKm(): Promise<number> {
  try {
    const snap = await db.collection("platformConfig").doc("dispatch").get();
    const configured = snap.data()?.radiusKm;
    if (typeof configured === "number" && configured > 0 && configured <= 50) {
      return configured;
    }
  } catch {
    // Fallback to default radius
  }
  return DEFAULT_DISPATCH_RADIUS_KM;
}

/**
 * Broadcasts a SEARCHING ride simultaneously to ALL nearby online, approved,
 * subscription-eligible, idle drivers for a 15-second acceptance window.
 */
async function broadcastRideToNearbyDrivers(
  rideId: string,
  ride: FirebaseFirestore.DocumentData,
  round: number
): Promise<{ notifiedCount: number; expiresAt: admin.firestore.Timestamp }> {
  const now = admin.firestore.Timestamp.now();
  const nowMs = now.toMillis();
  const expiresAt = admin.firestore.Timestamp.fromMillis(nowMs + RIDE_OFFER_WINDOW_MS);
  const radiusKm = await getDispatchRadiusKm();

  const pickupLat = typeof ride.pickupLat === "number" ? ride.pickupLat : 0;
  const pickupLng = typeof ride.pickupLng === "number" ? ride.pickupLng : 0;
  const hasPickupCoords = pickupLat !== 0 || pickupLng !== 0;

  const driversSnap = await db.collection("drivers")
    .where("online", "==", true)
    .where("approvalStatus", "==", "APPROVED")
    .where("vehicleCategory", "==", ride.vehicleCategory)
    .get();

  const matchedDrivers: Array<{ id: string; fcmToken?: string }> = [];
  for (const doc of driversSnap.docs) {
    const d = doc.data();
    if (d.activeRideId) continue;
    if (!isDriverSubscriptionEligible(d, nowMs)) continue;

    if (hasPickupCoords && typeof d.currentLat === "number" && typeof d.currentLng === "number") {
      const distKm = haversineDistanceKm(pickupLat, pickupLng, d.currentLat, d.currentLng);
      if (distKm > radiusKm) continue;
    }
    matchedDrivers.push({
      id: doc.id,
      fcmToken: typeof d.fcmToken === "string" && d.fcmToken.length > 0 ? d.fcmToken : undefined,
    });
  }

  const batch = db.batch();
  const driverIds: string[] = [];
  const fcmTokens: string[] = [];

  for (const driver of matchedDrivers) {
    driverIds.push(driver.id);
    if (driver.fcmToken) fcmTokens.push(driver.fcmToken);

    const offerRef = db.collection("drivers").doc(driver.id).collection("rideOffers").doc(rideId);
    batch.set(
      offerRef,
      {
        rideId,
        driverId: driver.id,
        vehicleCategory: ride.vehicleCategory || "AUTO_RICKSHAW",
        pickupAddress: ride.pickupAddress || "",
        pickupLat,
        pickupLng,
        dropAddress: ride.dropAddress || "",
        dropLat: typeof ride.dropLat === "number" ? ride.dropLat : 0,
        dropLng: typeof ride.dropLng === "number" ? ride.dropLng : 0,
        estimatedDistanceKm: typeof ride.estimatedDistanceKm === "number" ? ride.estimatedDistanceKm : 0,
        estimatedDurationMin: typeof ride.estimatedDurationMin === "number" ? ride.estimatedDurationMin : 0,
        estimatedFareInr: typeof ride.estimatedFareInr === "number" ? ride.estimatedFareInr : 0,
        paymentMethod: ride.paymentMethod || "CASH",
        status: "PENDING",
        broadcastRound: round,
        expiresAt,
        createdAt: now,
        updatedAt: now,
      },
      { merge: true }
    );
  }

  const rideRef = db.collection("rides").doc(rideId);
  batch.set(
    rideRef,
    {
      broadcastRound: round,
      offerExpiresAt: expiresAt,
      lastBroadcastAt: now,
      ...(driverIds.length > 0
        ? { notifiedDriverIds: admin.firestore.FieldValue.arrayUnion(...driverIds) }
        : {}),
      updatedAt: now,
    },
    { merge: true }
  );

  await batch.commit();

  if (fcmTokens.length > 0) {
    const fareStr = Math.round(Number(ride.estimatedFareInr || 0));
    const roundSuffix = round > 1 ? ` • Retry #${round}` : "";
    try {
      await admin.messaging().sendEachForMulticast({
        tokens: fcmTokens,
        android: { priority: "high", ttl: RIDE_OFFER_WINDOW_MS },
        data: {
          category: "RIDE",
          rideId,
          broadcastRound: String(round),
          expiresAtSec: String(Math.floor(expiresAt.toMillis() / 1000)),
          title: `New Ride • ₹${fareStr} (${ride.paymentMethod || "CASH"})${roundSuffix}`,
          body: `Pickup: ${ride.pickupAddress || ""} → ${ride.dropAddress || ""} (15s to accept)`,
        },
      });
    } catch {
      // Best-effort push; real-time Firestore listener also alerts online drivers
    }
  }

  return { notifiedCount: matchedDrivers.length, expiresAt };
}

/**
 * Immediately marks all remaining drivers' offers for [rideId] as TAKEN and sends
 * high-priority FCM cancellation pushes so the popup & notification disappear everywhere.
 */
async function cancelOtherDriverOffers(
  rideId: string,
  acceptedDriverId: string,
  notifiedDriverIds: string[]
): Promise<void> {
  const now = admin.firestore.Timestamp.now();
  const otherDriverIds = new Set<string>(
    notifiedDriverIds.filter((id) => typeof id === "string" && id.length > 0 && id !== acceptedDriverId)
  );

  // Also catch any pending offers created by an external customer/dispatch service
  try {
    const pendingOffersSnap = await db.collectionGroup("rideOffers")
      .where("rideId", "==", rideId)
      .where("status", "==", "PENDING")
      .get();
    for (const doc of pendingOffersSnap.docs) {
      const dId = doc.data().driverId as string | undefined;
      if (dId && dId !== acceptedDriverId) {
        otherDriverIds.add(dId);
      }
    }
  } catch {
    // Fallback to notifiedDriverIds if collectionGroup index is not deployed yet
  }

  if (otherDriverIds.size === 0) return;

  const otherIdsArray = Array.from(otherDriverIds);
  const batch = db.batch();
  for (const otherId of otherIdsArray) {
    const otherOfferRef = db.collection("drivers").doc(otherId).collection("rideOffers").doc(rideId);
    batch.set(
      otherOfferRef,
      {
        status: "TAKEN",
        takenByOtherDriver: true,
        updatedAt: now,
      },
      { merge: true }
    );
  }
  await batch.commit();

  // Send silent high-priority FCM cancellation to erase notifications even on minimized/Doze devices
  try {
    const driverSnaps = await Promise.all(
      otherIdsArray.map((id) => db.collection("drivers").doc(id).get())
    );
    const tokens = driverSnaps
      .map((s) => s.data()?.fcmToken)
      .filter((t): t is string => typeof t === "string" && t.length > 0);
    if (tokens.length > 0) {
      await admin.messaging().sendEachForMulticast({
        tokens,
        android: { priority: "high", ttl: 30_000 },
        data: {
          category: "RIDE_CANCELLED",
          rideId,
        },
      });
    }
  } catch {
    // Best-effort push; Firestore snapshot listener already removed the offer
  }
}

/**
 * 0. Auto-dispatch new customer rides to ALL nearby available drivers for 15 seconds.
 */
export const onRideCreatedDispatch = onDocumentCreated(
  { document: "rides/{rideId}", database: DATABASE_ID, region: REGION },
  async (event) => {
    const snap = event.data;
    if (!snap) return;
    const ride = snap.data();
    if (!ride || ride.status !== "SEARCHING" || ride.driverId) return;
    await broadcastRideToNearbyDrivers(event.params.rideId, ride, 1);
  }
);

/**
 * 0b. Re-broadcasts an unassigned SEARCHING ride to all nearby available drivers
 * after its 15-second alert window elapses without acceptance.
 */
export const rebroadcastRideIfUnassigned = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    requireAuthUid(request);
    const { rideId } = request.data as { rideId?: string };
    if (!rideId) throw new HttpsError("invalid-argument", "rideId is required.");

    const rideRef = db.collection("rides").doc(rideId);
    const decision = await db.runTransaction(async (tx) => {
      const rideSnap = await tx.get(rideRef);
      if (!rideSnap.exists) return { action: "NOT_FOUND" as const };
      const ride = rideSnap.data()!;
      if (ride.status !== "SEARCHING" || ride.driverId) {
        return { action: "ALREADY_ASSIGNED" as const, notifiedDriverIds: (ride.notifiedDriverIds as string[]) || [], driverId: String(ride.driverId || "") };
      }

      const now = admin.firestore.Timestamp.now();
      const nowMs = now.toMillis();
      const currentRound = typeof ride.broadcastRound === "number" ? ride.broadcastRound : 1;
      const offerExpiresAt = ride.offerExpiresAt as admin.firestore.Timestamp | undefined;

      // Idempotent guard: if another driver already triggered the new 15s round, don't duplicate it
      if (offerExpiresAt && offerExpiresAt.toMillis() > nowMs + 1500) {
        return { action: "STILL_ACTIVE" as const, broadcastRound: currentRound };
      }
      if (currentRound >= MAX_BROADCAST_ROUNDS) {
        return { action: "MAX_ROUNDS" as const, broadcastRound: currentRound };
      }

      const nextRound = currentRound + 1;
      const nextExpiresAt = admin.firestore.Timestamp.fromMillis(nowMs + RIDE_OFFER_WINDOW_MS);
      tx.update(rideRef, {
        broadcastRound: nextRound,
        offerExpiresAt: nextExpiresAt,
        lastBroadcastAt: now,
        updatedAt: now,
      });
      return { action: "REBROADCAST" as const, nextRound, ride };
    });

    if (decision.action === "REBROADCAST") {
      const res = await broadcastRideToNearbyDrivers(rideId, decision.ride, decision.nextRound);
      return { status: "REBROADCAST", broadcastRound: decision.nextRound, notifiedCount: res.notifiedCount };
    }
    if (decision.action === "ALREADY_ASSIGNED" && decision.driverId) {
      await cancelOtherDriverOffers(rideId, decision.driverId, decision.notifiedDriverIds);
    }
    return { status: decision.action };
  }
);

/**
 * 1. Atomic, idempotent ride offer acceptance.
 * First driver to accept wins atomically; all remaining drivers' offers & notifications are cleared immediately.
 */
export const acceptRideOffer = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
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

    const txResult = await db.runTransaction(async (tx) => {
      const existingIdem = await tx.get(idemRef);
      if (existingIdem.exists) {
        return { response: existingIdem.data()!.response, notifiedDriverIds: [] as string[], newlyAssigned: false };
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
      if (
        offer.expiresAt &&
        (offer.expiresAt as admin.firestore.Timestamp).toMillis() + OFFER_ACCEPT_NETWORK_GRACE_MS < nowMs &&
        ride.status === "SEARCHING"
      ) {
        // If ride is still SEARCHING, still allow first-come acceptance rather than blocking a ready driver
      }
      if (ride.status !== "SEARCHING" || ride.driverId) {
        tx.update(offerRef, { status: "TAKEN", takenByOtherDriver: true, updatedAt: now });
        throw new HttpsError("already-exists", "Ride was already assigned to another driver.");
      }
      if (ride.vehicleCategory !== driver.vehicleCategory) {
        throw new HttpsError("failed-precondition", "Vehicle category mismatch.");
      }

      const historyEntry = { status: "DRIVER_ASSIGNED", timestamp: now, actorRole: "DRIVER", actorId: driverId };
      const existingHistory = Array.isArray(ride.statusHistory) ? ride.statusHistory : [];
      const notifiedDriverIds = Array.isArray(ride.notifiedDriverIds) ? (ride.notifiedDriverIds as string[]) : [];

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
      return { response, notifiedDriverIds, newlyAssigned: true };
    });

    if (txResult.newlyAssigned) {
      // Immediately clear the ride offer and notification in ALL remaining driver apps
      await cancelOtherDriverOffers(rideId, driverId, txResult.notifiedDriverIds);
    }

    return txResult.response;
  }
);

export const rejectRideOffer = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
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
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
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
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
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
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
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
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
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

function safeHmacEquals(expectedHex: string, actualHex: string): boolean {
  const expectedBuf = Buffer.from(expectedHex.trim().toLowerCase(), "utf8");
  const actualBuf = Buffer.from(actualHex.trim().toLowerCase(), "utf8");
  if (expectedBuf.length === 0 || expectedBuf.length !== actualBuf.length) {
    return false;
  }
  return crypto.timingSafeEqual(expectedBuf, actualBuf);
}

function getRazorpayCredentials(): { keyId: string; keySecret: string } {
  const keyId = (process.env.RAZORPAY_KEY_ID || "").trim();
  const keySecret = (process.env.RAZORPAY_KEY_SECRET || "").trim();
  if (
    !keyId ||
    !keySecret ||
    keyId.includes("YOUR_") ||
    keySecret.includes("YOUR_")
  ) {
    throw new HttpsError(
      "failed-precondition",
      "Razorpay API keys (RAZORPAY_KEY_ID and RAZORPAY_KEY_SECRET) are not configured on Firebase Cloud Functions."
    );
  }
  return { keyId, keySecret };
}

function postRazorpayOrder(
  keyId: string,
  keySecret: string,
  payload: Record<string, unknown>
): Promise<{ statusCode: number; body: { id?: string; error?: { description?: string; code?: string } } }> {
  return new Promise((resolve, reject) => {
    const bodyText = JSON.stringify(payload);
    const basicAuth = Buffer.from(`${keyId}:${keySecret}`).toString("base64");
    const req = https.request(
      {
        hostname: "api.razorpay.com",
        port: 443,
        path: "/v1/orders",
        method: "POST",
        headers: {
          Authorization: `Basic ${basicAuth}`,
          "Content-Type": "application/json",
          "Content-Length": Buffer.byteLength(bodyText),
        },
      },
      (res) => {
        let raw = "";
        res.on("data", (chunk) => {
          raw += chunk;
        });
        res.on("end", () => {
          try {
            const parsed = raw ? JSON.parse(raw) : {};
            resolve({ statusCode: res.statusCode ?? 500, body: parsed });
          } catch {
            resolve({ statusCode: res.statusCode ?? 500, body: {} });
          }
        });
      }
    );
    req.on("error", reject);
    req.write(bodyText);
    req.end();
  });
}

/**
 * Shared idempotent transaction to activate a driver's subscription once Razorpay payment
 * is cryptographically verified (via Checkout HMAC signature or Razorpay Webhook).
 */
async function activateVerifiedSubscription(
  paymentRef: FirebaseFirestore.DocumentReference,
  gatewayPaymentId: string,
  expectedDriverId?: string,
  expectedOrderId?: string
): Promise<{
  status: string;
  periodExpiresAt: admin.firestore.Timestamp;
  graceUntil: admin.firestore.Timestamp;
}> {
  return db.runTransaction(async (tx) => {
    const paySnap = await tx.get(paymentRef);
    if (!paySnap.exists) {
      throw new HttpsError("not-found", "Payment order not found.");
    }
    const pay = paySnap.data()!;
    if (expectedDriverId && pay.driverId !== expectedDriverId) {
      throw new HttpsError("permission-denied", "Payment ownership mismatch.");
    }
    if (expectedOrderId && pay.gatewayOrderId !== expectedOrderId) {
      throw new HttpsError("permission-denied", "Payment order ID mismatch.");
    }
    if (pay.status === "VERIFIED_PAID") {
      return {
        status: "ACTIVE",
        periodExpiresAt: pay.periodExpiresAt as admin.firestore.Timestamp,
        graceUntil: pay.graceUntil as admin.firestore.Timestamp,
      };
    }

    const driverRef = db.collection("drivers").doc(pay.driverId);
    const [drvSnap, planSnap] = await Promise.all([
      tx.get(driverRef),
      tx.get(db.collection("subscriptionPlans").doc(pay.planId)),
    ]);
    if (!drvSnap.exists) {
      throw new HttpsError("not-found", "Driver profile not found.");
    }

    const fallbackDays = pay.planType === "MONTHLY" ? 30 : pay.planType === "WEEKLY" ? 7 : 1;
    const durationDays = Number(planSnap.data()?.durationDays ?? fallbackDays);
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

/**
 * Creates a server-side Razorpay Order (`POST https://api.razorpay.com/v1/orders`)
 * for manual driver subscription renewal.
 * Weekly and monthly plans must be configured by admin in `subscriptionPlans`.
 */
export const createSubscriptionOrder = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const driverId = requireAuthUid(request);
    const { planId, idempotencyKey } = request.data as { planId?: string; idempotencyKey?: string };
    if (!planId || !idempotencyKey) {
      throw new HttpsError("invalid-argument", "planId and idempotencyKey are required.");
    }

    const { keyId: razorpayKeyId, keySecret: razorpayKeySecret } = getRazorpayCredentials();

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

    const durationDays = Number(plan.durationDays ?? (plan.planType === "MONTHLY" ? 30 : plan.planType === "WEEKLY" ? 7 : 1));
    const planDescription = `B RIDES ${plan.planType} Driver Plan (${durationDays} day${durationDays === 1 ? "" : "s"})`;

    const paymentRef = db.collection("subscriptionPayments").doc(`${driverId}_${idempotencyKey}`);
    const existing = await paymentRef.get();
    if (existing.exists) {
      const existingData = existing.data()!;
      const existingAmountInr = Number(existingData.amountInr ?? plan.priceInr);
      return {
        paymentId: existing.id,
        gatewayOrderId: existingData.gatewayOrderId,
        amountInr: existingAmountInr,
        amountPaise: Math.round(existingAmountInr * 100),
        currency: "INR",
        razorpayKeyId,
        planType: String(existingData.planType ?? plan.planType),
        planDescription,
        driverName: String(driver.fullName ?? ""),
        driverPhone: String(driver.phoneNumber ?? ""),
      };
    }

    const amountPaise = Math.round(Number(plan.priceInr) * 100);
    const receipt = `br_${driverId.replace(/[^a-zA-Z0-9]/g, "").slice(0, 12)}_${idempotencyKey.replace(/[^a-zA-Z0-9]/g, "").slice(0, 20)}`;

    const { statusCode, body: razorpayBody } = await postRazorpayOrder(
      razorpayKeyId,
      razorpayKeySecret,
      {
        amount: amountPaise,
        currency: "INR",
        receipt,
        notes: {
          driverId,
          planId,
          planType: String(plan.planType),
          vehicleCategory: String(plan.vehicleCategory),
          app: "BRIDES_DRIVER",
        },
      }
    );

    if (statusCode < 200 || statusCode >= 300 || !razorpayBody.id) {
      const reason = razorpayBody.error?.description || `Razorpay API returned HTTP ${statusCode}`;
      throw new HttpsError("internal", `Razorpay order creation failed: ${reason}`);
    }

    const gatewayOrderId = razorpayBody.id;
    const now = admin.firestore.Timestamp.now();

    await paymentRef.set({
      driverId,
      planId,
      planType: plan.planType,
      vehicleCategory: plan.vehicleCategory,
      amountInr: plan.priceInr,
      currency: "INR",
      paymentMode: "RAZORPAY",
      gatewayOrderId,
      idempotencyKey,
      status: "CREATED",
      createdAt: now,
      updatedAt: now,
    });

    return {
      paymentId: paymentRef.id,
      gatewayOrderId,
      amountInr: plan.priceInr,
      amountPaise,
      currency: "INR",
      razorpayKeyId,
      planType: String(plan.planType),
      planDescription,
      driverName: String(driver.fullName ?? ""),
      driverPhone: String(driver.phoneNumber ?? ""),
    };
  }
);

/**
 * Verifies Razorpay Checkout HMAC-SHA256 signature on the server using RAZORPAY_KEY_SECRET
 * before activating the driver's subscription.
 * Never activates subscription from client-side claims alone.
 */
export const verifySubscriptionPayment = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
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

    const { keySecret } = getRazorpayCredentials();

    const expectedSig = crypto
      .createHmac("sha256", keySecret)
      .update(`${gatewayOrderId}|${gatewayPaymentId}`)
      .digest("hex");

    if (!safeHmacEquals(expectedSig, gatewaySignature)) {
      throw new HttpsError("permission-denied", "Razorpay payment signature verification failed.");
    }

    const paymentRef = db.collection("subscriptionPayments").doc(paymentId);
    return activateVerifiedSubscription(paymentRef, gatewayPaymentId, driverId, gatewayOrderId);
  }
);

/**
 * Razorpay Webhook endpoint (`payment.captured`, `order.paid`, `payment.failed`)
 * for asynchronous server-to-server subscription activation and failure tracking.
 */
export const paymentGatewayWebhook = onRequest({ region: REGION }, async (req, res) => {
  if (req.method !== "POST") {
    res.status(405).send("Method Not Allowed");
    return;
  }

  const webhookSecret = (
    process.env.RAZORPAY_WEBHOOK_SECRET ||
    process.env.PAYMENT_GATEWAY_WEBHOOK_SECRET ||
    ""
  ).trim();
  const sig = req.header("x-razorpay-signature");

  if (!webhookSecret || !sig) {
    res.status(401).send("Unauthorized");
    return;
  }

  const expected = crypto.createHmac("sha256", webhookSecret).update(req.rawBody).digest("hex");
  if (!safeHmacEquals(expected, sig)) {
    res.status(403).send("Invalid signature");
    return;
  }

  try {
    const event = req.body as {
      event?: string;
      payload?: {
        payment?: {
          entity?: {
            id?: string;
            order_id?: string;
            error_description?: string;
          };
        };
        order?: {
          entity?: {
            id?: string;
          };
        };
      };
    };

    const eventType = event?.event || "";
    const paymentEntity = event?.payload?.payment?.entity;
    const orderEntity = event?.payload?.order?.entity;
    const razorpayOrderId = paymentEntity?.order_id || orderEntity?.id;
    const razorpayPaymentId = paymentEntity?.id || "";

    if (razorpayOrderId && (eventType === "payment.captured" || eventType === "order.paid")) {
      const snap = await db
        .collection("subscriptionPayments")
        .where("gatewayOrderId", "==", razorpayOrderId)
        .limit(1)
        .get();

      if (!snap.empty && razorpayPaymentId) {
        await activateVerifiedSubscription(snap.docs[0].ref, razorpayPaymentId, undefined, razorpayOrderId);
      }
    } else if (razorpayOrderId && eventType === "payment.failed") {
      const snap = await db
        .collection("subscriptionPayments")
        .where("gatewayOrderId", "==", razorpayOrderId)
        .limit(1)
        .get();

      if (!snap.empty) {
        const docSnap = snap.docs[0];
        if (docSnap.data().status !== "VERIFIED_PAID") {
          await docSnap.ref.update({
            status: "FAILED",
            gatewayPaymentId: razorpayPaymentId || null,
            rejectionReason: (paymentEntity?.error_description || "Razorpay payment failed").slice(0, 240),
            updatedAt: admin.firestore.Timestamp.now(),
          });
        }
      }
    }

    res.status(200).json({ received: true });
  } catch (err) {
    console.error("Razorpay webhook processing failed", err);
    res.status(500).json({ error: "Webhook processing failed" });
  }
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
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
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
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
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
