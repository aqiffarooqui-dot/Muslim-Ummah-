# Free FCM relay (Google Apps Script)

This optional relay lets the Muslim Ummah admin send Android push notifications without deploying Firebase Cloud Functions or enabling the Firebase Blaze plan.

The Android app:
- Registers each signed-in device token at `users/{uid}/deviceTokens/{token}`.
- Stores the Apps Script Web App URL in the admin-only Firestore configuration document `configuration/fcm_push`.
- Sends the current Firebase ID token, announcement title, message, and ID to the relay.

The Apps Script:
- Verifies the Firebase ID token with Firebase Authentication.
- Allows only the verified owner admin account `aqiffarooqui@gmail.com`.
- Reads device tokens from Firestore using a service account.
- Sends FCM HTTP v1 messages and removes tokens that FCM reports as unregistered.
- Keeps all service-account credentials in Apps Script Script Properties, never in the APK or repository.

## Setup

1. Open [Google Apps Script](https://script.google.com/) and create a standalone project.
2. Add the contents of `Code.gs` from this folder as the script source.
3. In **Project Settings → Script Properties**, add:
   - `FIREBASE_WEB_API_KEY`: the Web API key from Firebase Console → Project settings → General.
   - `FIREBASE_SERVICE_ACCOUNT_JSON`: the complete JSON key for a service account in the `muslim-ummah-d970c` Google Cloud project.
   - `PLAY_PURCHASE_VERIFICATION_ENABLED`: set to `true` only after the service account has been granted access to the app in Google Play Console and the Android Publisher API is enabled. Leave it unset/false until that is complete.
4. Enable the **Firebase Cloud Messaging API** and **Google Play Android Developer API** for the Google Cloud project. Grant the service account only the permissions needed to read/delete Firestore device-token documents, send FCM messages, and view/verify subscriptions in Google Play Console. Add the service account under Play Console → Setup → API access and grant the required app permissions.
5. Deploy → **New deployment** → **Web app**:
   - Execute as: **Me**
   - Who has access: **Anyone**
6. Copy the deployed URL ending in `/exec`.
7. In Muslim Ummah, sign in with the verified admin account, open **Admin → Announcements**, paste the URL under **Push notification setup**, and save.
8. Publish a short test announcement. The app reports the number of device notifications accepted by FCM.
9. Keep `PLAY_PURCHASE_VERIFICATION_ENABLED` false until Play Console API access is confirmed. When it is true, the Android app enables checkout only after the relay health endpoint confirms server verification is ready. Each purchase token is then checked with Google Play Developer API before Firestore Premium access is granted.
10. After the Play Console API setup is confirmed, run `setupSubscriptionSyncTrigger` once from the Apps Script editor and approve its requested permissions. It schedules a free six-hour refresh to sync subscription renewals, cancellations, refunds, and expiries to Firestore.

## Important

- Do not put the service-account JSON, private key, or FCM credentials in GitHub source, app resources, or Android preferences.
- The Web App endpoint is publicly reachable by design, but it rejects requests without a valid Firebase ID token for the verified admin email.
- Android 13+ users must grant notification permission. Users must also be signed in at least once so their device token can be registered.
- Apps Script quotas and execution time limits apply. This is suitable as a free beta relay for modest volumes, not a guaranteed high-volume production messaging platform.
- Google Play purchase verification requires a Play Console API-linked service account. The Android app binds each purchase to the signed-in Firebase UID using a SHA-256 obfuscated account ID; the relay checks that binding before granting entitlement. Until Play API access is correctly configured and explicitly enabled in Script Properties, checkout remains disabled rather than accepting payment without server verification.
- The six-hour Apps Script trigger is a best-effort free sync subject to Apps Script quotas. It does not replace Play Real-time Developer Notifications for high-volume production workloads.
- This does not require Firebase Blaze. Firebase Authentication, Firestore, and FCM still need to be enabled in the existing project.
- Firestore rules in the repository must be deployed separately. The Apps Script service account uses Google Cloud IAM for its server-side Firestore access.


## Google Play subscription verification

The relay verifies subscriptions for Android package `com.aistudio.muslimpro.mupv` and the configured products:

- `muslim_ummah_sub_7d`
- `muslim_ummah_sub_1m`
- `muslim_ummah_sub_3m`
- `muslim_ummah_sub_9m`

The Play Billing client attaches a SHA-256 obfuscated Firebase UID to each new purchase. The relay compares this with Google Play's `externalAccountIdentifiers.obfuscatedExternalAccountId` before it writes Premium entitlement fields. It rejects unknown product IDs, expired/non-entitled subscription states, and purchase tokens already linked to another Muslim Ummah account.
