/**
 * Free Google Apps Script relay for Muslim Ummah FCM HTTP v1.
 *
 * Deploy as a Web App (execute as the script owner; access: Anyone).
 * Keep FIREBASE_SERVICE_ACCOUNT_JSON and FIREBASE_WEB_API_KEY in Script Properties.
 * The caller must supply a valid Firebase ID token for the verified admin account.
 * No service-account credential is shipped in the Android application.
 */

const PROJECT_ID = "muslim-ummah-d970c";
const IDENTITY_LOOKUP_URL = "https://identitytoolkit.googleapis.com/v1/accounts:lookup";

function doGet() {
  return json_({ success: true, service: "Muslim Ummah FCM relay", status: "ready" });
}

function doPost(e) {
  try {
    const input = JSON.parse((e && e.postData && e.postData.contents) || "{}");
    const idToken = String(input.idToken || "");
    const title = String(input.title || "").trim();
    const body = String(input.body || "").trim();
    const announcementId = String(input.announcementId || "").trim();

    if (!idToken || !title || !body) {
      throw new Error("Missing authentication token, title, or message.");
    }
    if (title.length > 120 || body.length > 2000) {
      throw new Error("Announcement title or message exceeds the allowed length.");
    }

    const identity = verifyAdmin_(idToken);
    const accessToken = getServiceAccessToken_();
    const docs = listDeviceTokenDocuments_(accessToken, input.targetUid || "");
    const tokenDocs = docs.map(function(doc) {
      return {
        doc: doc,
        token: doc.fields && doc.fields.token && doc.fields.token.stringValue
      };
    }).filter(function(item) { return !!item.token; });
    const messages = tokenDocs.map(function(item) {
      return {
        url: "https://fcm.googleapis.com/v1/projects/" + PROJECT_ID + "/messages:send",
        method: "post",
        contentType: "application/json",
        headers: { Authorization: "Bearer " + accessToken },
        muteHttpExceptions: true,
        payload: JSON.stringify({
          message: {
            token: item.token,
            notification: { title: title, body: body },
            data: {
              title: title,
              body: body,
              announcementId: announcementId
            },
            android: { priority: "HIGH" }
          }
        })
      };
    });

    let sent = 0;
    let failed = 0;
    const requestsPerBatch = 50;
    for (let i = 0; i < messages.length; i += requestsPerBatch) {
      const batch = messages.slice(i, i + requestsPerBatch);
      const responses = UrlFetchApp.fetchAll(batch);
      responses.forEach(function(response, index) {
        const code = response.getResponseCode();
        if (code >= 200 && code < 300) {
          sent++;
        } else {
          failed++;
          const text = response.getContentText() || "";
          if (code === 404 || /UNREGISTERED|INVALID_ARGUMENT/.test(text)) {
            deleteTokenDocument_(accessToken, tokenDocs[i + index].doc.name);
          }
          console.warn("FCM send failed (" + code + "): " + text.slice(0, 500));
        }
      });
    }

    return json_({
      success: true,
      admin: identity.email,
      devices: tokenDocs.length,
      sent: sent,
      failed: failed
    });
  } catch (error) {
    console.error(error && error.stack ? error.stack : error);
    return json_({ success: false, error: String(error && error.message ? error.message : error) });
  }
}

function verifyAdmin_(idToken) {
  const props = PropertiesService.getScriptProperties();
  const apiKey = props.getProperty("FIREBASE_WEB_API_KEY");
  if (!apiKey) throw new Error("FIREBASE_WEB_API_KEY is not configured in Script Properties.");

  const response = UrlFetchApp.fetch(
    IDENTITY_LOOKUP_URL + "?key=" + encodeURIComponent(apiKey),
    {
      method: "post",
      contentType: "application/json",
      payload: JSON.stringify({ idToken: idToken }),
      muteHttpExceptions: true
    }
  );
  const code = response.getResponseCode();
  if (code < 200 || code >= 300) throw new Error("Firebase ID token verification failed.");
  const result = JSON.parse(response.getContentText());
  const user = result.users && result.users[0];
  if (!user || String(user.email || "").toLowerCase() !== "aqiffarooqui@gmail.com" || user.emailVerified !== true) {
    throw new Error("Only the verified Muslim Ummah administrator may send announcements.");
  }
  return { uid: user.localId, email: user.email };
}

function getServiceAccessToken_() {
  const raw = PropertiesService.getScriptProperties().getProperty("FIREBASE_SERVICE_ACCOUNT_JSON");
  if (!raw) throw new Error("FIREBASE_SERVICE_ACCOUNT_JSON is not configured in Script Properties.");
  const serviceAccount = JSON.parse(raw);
  if (!serviceAccount.client_email || !serviceAccount.private_key) {
    throw new Error("Service-account JSON is missing client_email or private_key.");
  }

  const now = Math.floor(Date.now() / 1000);
  const header = base64Url_(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = base64Url_(JSON.stringify({
    iss: serviceAccount.client_email,
    scope: "https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token",
    iat: now,
    exp: now + 3600
  }));
  const unsignedJwt = header + "." + claim;
  const signature = Utilities.computeRsaSha256Signature(unsignedJwt, serviceAccount.private_key);
  const assertion = unsignedJwt + "." + Utilities.base64EncodeWebSafe(signature).replace(/=+$/g, "");

  const response = UrlFetchApp.fetch("https://oauth2.googleapis.com/token", {
    method: "post",
    payload: {
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: assertion
    },
    muteHttpExceptions: true
  });
  if (response.getResponseCode() < 200 || response.getResponseCode() >= 300) {
    throw new Error("Could not obtain Google service-account access token.");
  }
  return JSON.parse(response.getContentText()).access_token;
}

function listDeviceTokenDocuments_(accessToken, targetUid) {
  const base = "https://firestore.googleapis.com/v1/projects/" + PROJECT_ID +
    "/databases/(default)/documents";
  let response;
  if (targetUid) {
    response = UrlFetchApp.fetch(
      base + "/users/" + encodeURIComponent(targetUid) + "/deviceTokens?pageSize=1000",
      { headers: { Authorization: "Bearer " + accessToken }, muteHttpExceptions: true }
    );
    if (response.getResponseCode() === 404) return [];
    if (response.getResponseCode() < 200 || response.getResponseCode() >= 300) {
      throw new Error("Could not read target user's device tokens from Firestore.");
    }
    return JSON.parse(response.getContentText()).documents || [];
  }

  const queryUrl = base + ":runQuery";
  response = UrlFetchApp.fetch(queryUrl, {
    method: "post",
    contentType: "application/json",
    headers: { Authorization: "Bearer " + accessToken },
    payload: JSON.stringify({
      structuredQuery: {
        from: [{ collectionId: "deviceTokens", allDescendants: true }],
        limit: 1000
      }
    }),
    muteHttpExceptions: true
  });
  if (response.getResponseCode() < 200 || response.getResponseCode() >= 300) {
    throw new Error("Could not list device tokens from Firestore.");
  }
  return JSON.parse(response.getContentText())
    .map(function(row) { return row.document; })
    .filter(function(doc) { return !!doc; });
}

function deleteTokenDocument_(accessToken, documentName) {
  if (!documentName) return;
  const url = "https://firestore.googleapis.com/v1/" + documentName;
  UrlFetchApp.fetch(url, {
    method: "delete",
    headers: { Authorization: "Bearer " + accessToken },
    muteHttpExceptions: true
  });
}

function base64Url_(value) {
  return Utilities.base64EncodeWebSafe(value).replace(/=+$/g, "");
}

function json_(value) {
  return ContentService.createTextOutput(JSON.stringify(value))
    .setMimeType(ContentService.MimeType.JSON);
}
