# Muslim Ummah beta deployment checklist

This branch contains code changes only. The steps below require project-owner account access and must be completed before a production release.

## Firebase

- [ ] Add GitHub Actions secret `FIREBASE_SERVICE_ACCOUNT_MUSLIM_UMMAH` with a service-account JSON authorized for the `muslim-ummah-d970c` project.
- [ ] Merge the reviewed PR to `main` or manually run the Firebase rules workflow.
- [ ] Confirm Firestore rules deploy successfully. Do not rely on the repository copy alone.
- [ ] Confirm the verified admin account `aqiffarooqui@gmail.com` can open Admin and publish announcements.
- [ ] Confirm ordinary users cannot edit `role`, `isPremium`, `planType`, `expiresAt`, or purchase-token fields.

## Free Apps Script push relay

Follow [apps-script/README.md](apps-script/README.md).

- [ ] Create the Apps Script project and add `Code.gs` and `appsscript.json`.
- [ ] Store the Firebase Web API key and service-account JSON in Script Properties (never in GitHub or the APK).
- [ ] Enable Firebase Cloud Messaging API and grant the service account the required Firestore and FCM permissions.
- [ ] Deploy as a Web App, executing as the script owner and allowing public access; the script verifies Firebase ID tokens itself.
- [ ] Paste the deployed `/exec` URL in Admin → Announcements and save.
- [ ] Send a test announcement and confirm FCM acceptance, then verify delivery on a physical Android device in foreground, background, and screen-off states.

## Google Play subscription verification

- [ ] Configure the four subscription products in Play Console using the exact product IDs documented in `apps-script/README.md`.
- [ ] Add the service account under Play Console API access and grant the required subscription/order permissions.
- [ ] Enable the Android Publisher API.
- [ ] Confirm the Apps Script health endpoint reports purchase verification ready, then set `PLAY_PURCHASE_VERIFICATION_ENABLED=true`.
- [ ] Run `setupSubscriptionSyncTrigger` once in Apps Script and approve the requested permissions.
- [ ] Test a real Play test purchase, account binding, acknowledgement, restore, cancellation, expiry, and refund behavior before production.

## Android and release

- [ ] Verify Android 13+ notification permission and Android 12+ Alarms & reminders access on physical devices.
- [ ] Test prayer times across calculation methods, Hanafi/Shafi Asr, city timezones, DST boundaries, and high-latitude fallback against trusted local timetables.
- [ ] Test Qibla compass calibration and sensor behavior on devices with and without a rotation-vector sensor.
- [ ] Configure release signing secrets in GitHub Actions and verify the signed APK.
- [ ] Confirm app upgrade/signature compatibility before publishing a release.

## Current limitations

- Quran tab is intentionally retained but disabled with Coming Soon until the full source-verified corpus and translations are ready.
- Hadith content is selected/partial; it is not the complete Kutub al-Sittah corpus.
- Remote push and subscription verification code are prepared but not active until the owner-side deployments above are completed.
- Apps Script is a free beta relay subject to quotas; it is not a high-volume production messaging service.
- No Firebase Blaze upgrade or paid infrastructure is required by this plan.
