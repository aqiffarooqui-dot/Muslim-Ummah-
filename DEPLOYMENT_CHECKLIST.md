# Muslim Ummah beta deployment checklist

This branch contains code changes only. The steps below require project-owner account access and must be completed before a production release.

## Firebase

- [ ] Publish the reviewed `firestore.rules` to the `muslim-ummah-d970c` project. The existing `muslim-ummah-main` secrets do not currently include a Firebase service-account credential, so CI cannot deploy rules automatically; use Firebase Console → Firestore Database → Rules, or add a dedicated deploy credential later only with owner approval.
- [ ] Confirm Firestore rules deploy successfully. Do not rely on the repository copy alone.
- [ ] Add the release APK signing certificate SHA-1 to Firebase Project Settings for Android package `com.aistudio.muslimpro.mupv`, then download and replace `app/google-services.json` so Google Sign-In is registered for the actual release key.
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
- [ ] Build the signed APK using `.github/workflows/build-official-muslim-ummah.yml` in `aqiffarooqui-dot/muslim-ummah-main`; it checks out this repository as the only app source and uses only that repository's existing Android signing secrets.
- [ ] Verify the signed APK package, version, SHA-1/SHA-256, and release asset before distribution.
- [ ] Confirm app upgrade/signature compatibility before publishing a release.
- [ ] Confirm `update.json` is published after each release. OTA checks can download the APK, but Android still requires the user to approve installation.

## Current limitations

- Quran tab is intentionally retained but disabled with Coming Soon until the full source-verified corpus and translations are ready.
- Hadith content is selected/partial; it is not the complete Kutub al-Sittah corpus.
- Remote push and subscription verification code are prepared but not active until the owner-side deployments above are completed.
- Apps Script is a free beta relay subject to quotas; it is not a high-volume production messaging service.
- No Firebase Blaze upgrade or paid infrastructure is required by this plan.
