# Firebase deployment notes

The Android app uses Firebase project `muslim-ummah-d970c`.

## Deploy Firestore security rules

The repository's `firestore.rules` includes the verified owner-admin allowlist for
`aqiffarooqui@gmail.com`. The application will show the admin console after that
signed-in Firebase account is verified and the rules below are deployed.

From the repository root in a trusted terminal:

```bash
npm install -g firebase-tools
firebase login
firebase deploy --only firestore:rules --project muslim-ummah-d970c
```

Do not commit Firebase service-account JSON, private keys, or passwords.

## Push notifications

The current Android code supports local prayer/reminder notifications and requests
Android 13+ notification permission. Remote push delivery still needs the Firebase
Messaging client, token registration, and a trusted server-side sender (for example,
a Firebase Cloud Function). Do not send FCM HTTP v1 credentials from the Android app.


## Automatic Firestore rules deployment

The repository includes `.github/workflows/firebase-rules.yml`. After this PR is merged, pushes to `main` that change the Firestore rules/configuration will deploy only Firestore rules (no paid Firebase products are enabled).

To enable the workflow, add a GitHub Actions repository secret named:

- `FIREBASE_SERVICE_ACCOUNT_MUSLIM_UMMAH`: the complete JSON contents of a Google service-account key authorized to deploy Firestore rules for `muslim-ummah-d970c`.

If the secret is absent, the workflow safely skips deployment and reports a warning. Never commit the service-account JSON or paste its private key into source files. You can also deploy manually with the Firebase CLI command above.
