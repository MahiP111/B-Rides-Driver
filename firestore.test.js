const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const DRIVER_A = "driver_vizag_001";
const DRIVER_B = "driver_vizag_002";
const CUSTOMER_1 = "customer_vizag_999";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validDriverCreatePayload(uid) {
  const now = new Date(Date.now() - 2000);
  return {
    driverId: uid,
    phoneNumber: "+919848012345",
    fullName: "Ravi Kumar",
    address: "MVP Colony Sector 4, Visakhapatnam",
    vehicleCategory: "AUTO_RICKSHAW",
    vehicleRegistrationNumber: "AP39AB1234",
    vehicleModel: "Bajaj RE Compact",
    drivingLicenceNumber: "AP03120200012345",
    drivingLicenceExpiry: "2032-08-15",
    approvalStatus: "PENDING",
    online: false,
    subscriptionStatus: "NONE",
    preferredLanguage: "en",
    notifyRideRequests: true,
    notifySubscriptionReminders: true,
    notifyPromotions: false,
    createdAt: now,
    updatedAt: now,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("drivers").doc(DRIVER_A).get());
  await assertFails(unauth.collection("drivers").doc(DRIVER_A).set(validDriverCreatePayload(DRIVER_A)));
  await assertFails(unauth.collection("rides").get());
  await assertFails(unauth.collection("subscriptionPlans").get());
});

test("Driver can register own profile as PENDING/offline/NONE, but cannot self-approve or forge subscription", async () => {
  const driverA = testEnv.authenticatedContext(DRIVER_A).firestore();

  // Valid registration succeeds
  await assertSucceeds(driverA.collection("drivers").doc(DRIVER_A).set(validDriverCreatePayload(DRIVER_A)));

  // Reject self-approval on create
  const forgedApproval = { ...validDriverCreatePayload(DRIVER_B), approvalStatus: "APPROVED" };
  const driverB = testEnv.authenticatedContext(DRIVER_B).firestore();
  await assertFails(driverB.collection("drivers").doc(DRIVER_B).set(forgedApproval));

  // Reject self-granted subscription on update
  await assertFails(
    driverA.collection("drivers").doc(DRIVER_A).update({
      subscriptionStatus: "ACTIVE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject going online while PENDING
  await assertFails(
    driverA.collection("drivers").doc(DRIVER_A).update({
      online: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Approved driver with ACTIVE subscription can go online; cross-driver access is denied", async () => {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("drivers").doc(DRIVER_A).set({
      ...validDriverCreatePayload(DRIVER_A),
      approvalStatus: "APPROVED",
      subscriptionStatus: "ACTIVE",
    });
  });

  const driverA = testEnv.authenticatedContext(DRIVER_A).firestore();
  const driverB = testEnv.authenticatedContext(DRIVER_B).firestore();

  await assertSucceeds(
    driverA.collection("drivers").doc(DRIVER_A).update({
      online: true,
      currentLat: 17.6868,
      currentLng: 83.2185,
      locationUpdatedAt: now,
      updatedAt: now,
    })
  );

  // Approved/subscribed driver cannot switch vehicleCategory to bypass tier pricing
  await assertFails(
    driverA.collection("drivers").doc(DRIVER_A).update({
      vehicleCategory: "CAR_TAXI",
      updatedAt: now,
    })
  );

  // Approved/subscribed driver can still update permitted details when keeping vehicleCategory unchanged
  await assertSucceeds(
    driverA.collection("drivers").doc(DRIVER_A).update({
      fullName: "Ravi Kumar K",
      vehicleCategory: "AUTO_RICKSHAW",
      updatedAt: now,
    })
  );

  // Reject out-of-range GPS coordinates
  await assertFails(
    driverA.collection("drivers").doc(DRIVER_A).update({
      currentLat: 95.0,
      currentLng: 83.2185,
      updatedAt: now,
    })
  );

  // Pending & unsubscribed driver B can update vehicleCategory before approval/subscription
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("drivers").doc(DRIVER_B).set(validDriverCreatePayload(DRIVER_B));
  });
  await assertSucceeds(
    driverB.collection("drivers").doc(DRIVER_B).update({
      vehicleCategory: "BIKE_TAXI",
      updatedAt: now,
    })
  );

  // Driver B cannot read or update Driver A
  await assertFails(driverB.collection("drivers").doc(DRIVER_A).get());
  await assertFails(driverB.collection("drivers").doc(DRIVER_A).update({ fullName: "Hijack" }));
});

test("Driver KYC documents are strictly isolated per driver and cannot self-approve", async () => {
  const driverA = testEnv.authenticatedContext(DRIVER_A).firestore();
  const driverB = testEnv.authenticatedContext(DRIVER_B).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    driverA.collection("drivers").doc(DRIVER_A).collection("documents").doc("DRIVING_LICENCE").set({
      driverId: DRIVER_A,
      docType: "DRIVING_LICENCE",
      documentNumber: "AP03120200012345",
      expiryDate: "2032-08-15",
      storagePath: `drivers/${DRIVER_A}/kyc/dl_123.jpg`,
      fileName: "dl_123.jpg",
      mimeType: "image/jpeg",
      verificationStatus: "PENDING_REVIEW",
      uploadedAt: now,
      updatedAt: now,
    })
  );

  // Cannot self-approve KYC document
  await assertFails(
    driverA.collection("drivers").doc(DRIVER_A).collection("documents").doc("DRIVING_LICENCE").update({
      verificationStatus: "APPROVED",
      updatedAt: now,
    })
  );

  // Driver B cannot read Driver A's documents
  await assertFails(
    driverB.collection("drivers").doc(DRIVER_A).collection("documents").doc("DRIVING_LICENCE").get()
  );

  // Driver A can re-upload a REJECTED KYC document (clearing rejectionReason) via .set()
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("drivers").doc(DRIVER_A).collection("documents").doc("VEHICLE_RC").set({
      driverId: DRIVER_A,
      docType: "VEHICLE_RC",
      documentNumber: "AP39AB1234",
      storagePath: `drivers/${DRIVER_A}/kyc/rc_old.jpg`,
      fileName: "rc_old.jpg",
      mimeType: "image/jpeg",
      verificationStatus: "REJECTED",
      rejectionReason: "Blurry photo",
      uploadedAt: now,
      updatedAt: now,
    });
  });

  await assertSucceeds(
    driverA.collection("drivers").doc(DRIVER_A).collection("documents").doc("VEHICLE_RC").set({
      driverId: DRIVER_A,
      docType: "VEHICLE_RC",
      documentNumber: "AP39AB1234",
      storagePath: `drivers/${DRIVER_A}/kyc/rc_new.jpg`,
      fileName: "rc_new.jpg",
      mimeType: "image/jpeg",
      verificationStatus: "PENDING_REVIEW",
      uploadedAt: now,
      updatedAt: now,
    })
  );
});

test("Rides, earnings, and subscription payments are server-write-only and driver-scoped", async () => {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("rides").doc("ride_101").set({
      customerId: CUSTOMER_1,
      driverId: DRIVER_A,
      customerName: "Sita",
      customerMaskedPhone: "+91 ******4321",
      vehicleCategory: "AUTO_RICKSHAW",
      pickupAddress: "RTC Complex, Vizag",
      pickupLat: 17.7215,
      pickupLng: 83.3077,
      dropAddress: "RK Beach, Vizag",
      dropLat: 17.7143,
      dropLng: 83.3237,
      estimatedDistanceKm: 3.4,
      estimatedFareInr: 75,
      paymentMethod: "UPI",
      paymentCollected: false,
      status: "DRIVER_ASSIGNED",
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("driverEarnings").doc("ride_101").set({
      driverId: DRIVER_A,
      rideId: "ride_101",
      grossFareInr: 75,
      commissionInr: 0,
      netDriverEarningInr: 75,
      paymentMethod: "UPI",
      rideCompletedAt: now,
      createdAt: now,
    });
  });

  const driverA = testEnv.authenticatedContext(DRIVER_A).firestore();
  const driverB = testEnv.authenticatedContext(DRIVER_B).firestore();

  // Driver A can query own rides, rideOffers, & earnings
  await assertSucceeds(driverA.collection("rides").where("driverId", "==", DRIVER_A).get());
  await assertSucceeds(
    driverA.collection("drivers").doc(DRIVER_A).collection("rideOffers").where("status", "==", "PENDING").get()
  );
  await assertSucceeds(driverA.collection("driverEarnings").where("driverId", "==", DRIVER_A).get());

  // Driver B cannot query Driver A's rideOffers
  await assertFails(
    driverB.collection("drivers").doc(DRIVER_A).collection("rideOffers").where("status", "==", "PENDING").get()
  );

  // Unfiltered rides query fails
  await assertFails(driverA.collection("rides").get());

  // Client cannot write rides or earnings directly
  await assertFails(driverA.collection("rides").doc("ride_101").update({ status: "COMPLETED" }));
  await assertFails(driverA.collection("driverEarnings").doc("fake_earn").set({ driverId: DRIVER_A }));

  // Driver B cannot read Driver A's ride or earnings
  await assertFails(driverB.collection("rides").doc("ride_101").get());
  await assertFails(driverB.collection("driverEarnings").doc("ride_101").get());
});

test("Support ticket creation succeeds with OPEN status and blocks tampering", async () => {
  const driverA = testEnv.authenticatedContext(DRIVER_A).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    driverA.collection("supportTickets").doc("ticket_1").set({
      driverId: DRIVER_A,
      category: "KYC_HELP",
      subject: "RC verification query",
      description: "Uploaded updated RC front and back photo for AP39 vehicle.",
      status: "OPEN",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Driver cannot mark own ticket RESOLVED
  await assertFails(
    driverA.collection("supportTickets").doc("ticket_1").update({ status: "RESOLVED" })
  );
});

test("Driver can submit PENDING_VERIFICATION manual UPI subscription payment but cannot self-verify or forge category", async () => {
  const now = new Date(Date.now() - 2000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("drivers").doc(DRIVER_A).set(validDriverCreatePayload(DRIVER_A));
  });

  const driverA = testEnv.authenticatedContext(DRIVER_A).firestore();
  const driverB = testEnv.authenticatedContext(DRIVER_B).firestore();

  const validManualPayment = {
    driverId: DRIVER_A,
    planId: "DEV_DAILY_AUTO_RICKSHAW",
    planType: "DAILY",
    vehicleCategory: "AUTO_RICKSHAW",
    amountInr: 27,
    currency: "INR",
    paymentMode: "UPI_MANUAL",
    gatewayOrderId: "UPI_1732091234567",
    upiTransactionRef: "432198765432",
    idempotencyKey: "abcdef1234567890abcd",
    status: "PENDING_VERIFICATION",
    createdAt: now,
    updatedAt: now,
  };

  // Valid manual UPI proof succeeds
  await assertSucceeds(
    driverA.collection("subscriptionPayments").doc("upi_pay_001").set(validManualPayment)
  );

  // Driver A can query own subscriptionPayments (matches Kotlin single-field query)
  await assertSucceeds(
    driverA.collection("subscriptionPayments").where("driverId", "==", DRIVER_A).get()
  );

  // Driver A cannot forge VERIFIED_PAID on create
  await assertFails(
    driverA.collection("subscriptionPayments").doc("upi_pay_forged").set({
      ...validManualPayment,
      status: "VERIFIED_PAID",
    })
  );

  // Driver A cannot submit a payment for another vehicle category (BIKE_TAXI != AUTO_RICKSHAW)
  await assertFails(
    driverA.collection("subscriptionPayments").doc("upi_pay_wrong_cat").set({
      ...validManualPayment,
      planId: "DEV_DAILY_BIKE_TAXI",
      vehicleCategory: "BIKE_TAXI",
      amountInr: 18,
    })
  );

  // Driver A cannot update own payment to VERIFIED_PAID
  await assertFails(
    driverA.collection("subscriptionPayments").doc("upi_pay_001").update({
      status: "VERIFIED_PAID",
    })
  );

  // Driver B cannot read Driver A's payment
  await assertFails(
    driverB.collection("subscriptionPayments").doc("upi_pay_001").get()
  );
});
