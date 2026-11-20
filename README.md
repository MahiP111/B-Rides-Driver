# B RIDES Driver App — Visakhapatnam (Vizag), India

Production-oriented native Android Driver Application for the **B RIDES** ride-hailing platform operating in Visakhapatnam, Andhra Pradesh, India. Built with **Kotlin**, **Jetpack Compose (Material 3)**, **Clean Architecture (MVVM + Repository Pattern)**, **Google Maps Platform**, and a shared **Firebase** backend designed to connect directly to the **B RIDES Customer App** Firebase project.

---

## Architecture Overview

- **UI Layer (`ui/`)**: Jetpack Compose Material 3 screens (`AuthScreen`, `DriverOnboardingScreen`, `HomeDashboardScreen`, `KycDocumentsScreen`, `SubscriptionScreen`, `EarningsScreen`, `ProfileAndSupportScreen`), adaptive `NavigationBar` / `NavigationRail`, type-safe `@Serializable` Navigation Compose routes, and instant English / Telugu (`en` / `te`) localization.
- **ViewModel Layer (`ui/viewmodel/`)**: `AuthViewModel` and UID-scoped `DriverSessionViewModel` using `StateFlow` + `collectAsStateWithLifecycle()` with two-tier Flow error unwrapping (`CancellationException` safety).
- **Repository Layer (`data/repository/`)**:
  - `AuthRepository`: Firebase Phone Auth (`+91` + 6-digit OTP) & `NonCancellable` sign-out.
  - `DriverRepository`: Driver profile CRUD, private Firebase Storage KYC uploads (zero-permission Photo Picker & PDF `OpenDocument`), notification inbox, GPS location updates, and support ticket creation.
  - `RideRepository`: Real-time matched ride offer & active ride listeners + server-authoritative Cloud Functions calls (`acceptRideOffer`, `rejectRideOffer`, `markDriverArrived`, `startRideTrip`, `completeRideTrip`, `cancelActiveRide`) with UUID idempotency keys.
  - `SubscriptionAndEarningsRepository`: Admin-configured subscription plans, server-verified payment orders (`createSubscriptionOrder`, `verifySubscriptionPayment`), separate ride earnings ledger (`driverEarnings`), and admin-controlled `platformConfig/commission` (disabled by default).
- **Services (`service/`)**:
  - `DriverLocationService`: Foreground location service (`foregroundServiceType="location"`) active during online shifts and trips.
  - `BRidesMessagingService`: Firebase Cloud Messaging (FCM) push notifications & token sync.
- **Shared Backend Contracts**:
  - `firebase-blueprint.json`: Complete Firestore entity & collection blueprint.
  - `firestore.rules`: Zero-trust security rules (driver isolation, server-only writes to `rides`, `driverEarnings`, `subscriptionPayments`, `auditLogs`, and strict field locks on `approvalStatus` and `subscription*`).
  - `storage.rules`: Private per-driver KYC & profile storage isolation.
  - `functions/src/index.ts`: Cloud Functions (`asia-south1`) with atomic Firestore transactions, idempotency keys, OTP start verification, HMAC payment signature verification, `Asia/Kolkata` midnight grace period enforcement, and admin audit logs.

---

## Required Manual Configuration (Shared Firebase Project)

Because this Driver App must share the **exact same Firebase project** as the B RIDES Customer App (without creating a new project or inventing credentials), complete these steps before running live operations:

1. **Register Android App in the Shared B RIDES Firebase Project**:
   - Package name (`applicationId`): `com.aistudio.brides.driver.vzqmkx`
   - Register your Debug & Release **SHA-1** and **SHA-256** signing fingerprints in Firebase Project Settings (required for Phone Auth & App Check).
   - Download `google-services.json` from the shared Firebase project and place it at:
     `app/google-services.json`
2. **Firestore Database ID**:
   - Defaults to `(default)` in `app/src/main/res/values/strings.xml` (`firestore_database_id`). If your shared project uses a named Firestore database, update `firestore_database_id` to match.
3. **Google Maps Platform API Key**:
   - Enable **Maps SDK for Android** in Google Cloud Console on the billing-enabled project, restrict the key to `com.aistudio.brides.driver.vzqmkx` + SHA-1.
   - Add `MAPS_API_KEY` in the **AI Studio Secrets panel** (or `.env` locally — never commit `.env`).
4. **Firebase Console & Backend Deployment (requires your explicit approval)**:
   - Enable **Phone Authentication** in Firebase Auth.
   - Enable **Firebase App Check** (Play Integrity for release, Debug token for emulator/dev).
   - Deploy `firestore.rules`, `storage.rules`, and `functions/src/index.ts` (configure `PAYMENT_GATEWAY_WEBHOOK_SECRET` in Cloud Functions secrets for Razorpay/Cashfree HMAC verification).
   - Seed `subscriptionPlans` and `platformConfig/commission` (`enabled: false, ratePercent: 0`) via Admin SDK.
   - Note: Daily defaults (`Bike ₹18`, `Auto ₹27`, `Car ₹45`) are development defaults only and are NOT approved production prices; Weekly & Monthly prices must be set by Admin in `subscriptionPlans`.

---

## Build, Test & APK Instructions

### Run Local Unit & Robolectric Tests
```bash
gradle :app:testDebugUnitTest
```

### Run Local Firestore Security Rules Tests (Port 8085 Emulator)
```bash
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```

### Build Debug & Release APKs
```bash
# Debug APK (output: app/build/outputs/apk/debug/app-debug.apk)
gradle :app:assembleDebug

# Release APK / App Bundle (requires upload keystore env vars)
gradle :app:assembleRelease
gradle :app:bundleRelease
```

---

## Integration Test Plan (Shared Backend Verification)

1. **Phone Auth & Onboarding**: Verify `+91` OTP login -> onboarding submission -> confirm `drivers/{uid}` created with `approvalStatus = "PENDING"`, `online = false`, `subscriptionStatus = "NONE"`.
2. **KYC & Private Storage Isolation**: Upload Licence, RC, Insurance, PUC, and Identity -> confirm Storage path `drivers/{uid}/kyc/...` succeeds for owner and returns `403` for any other driver or customer token.
3. **Approval & Subscription Eligibility Gate**: Attempt to toggle `online = true` while `PENDING` or `EXPIRED` -> verify blocked both in UI and in `firestore.rules`. Admin approves driver via `adminReviewDriver` -> verify `auditLogs` entry created.
4. **Subscription Payment & Midnight IST Grace**: Call `createSubscriptionOrder`, complete gateway checkout, verify signature via `verifySubscriptionPayment` -> confirm `subscriptionGraceUntil` equals `23:59:59.999 Asia/Kolkata` on expiry date. Verify new ride acceptance is blocked after midnight IST, while an in-progress ride can still call `completeRideTrip`.
5. **Atomic Ride Lifecycle**: Dispatch test `rideOffer` -> verify countdown -> `acceptRideOffer` (verify second concurrent offer fails) -> `markDriverArrived` -> `startRideTrip` (wrong OTP rejected, valid OTP accepted) -> `completeRideTrip` -> verify `driverEarnings/{rideId}` created with `commissionInr = 0` when commission disabled, and Cash/UPI totals update separately from subscription history.
