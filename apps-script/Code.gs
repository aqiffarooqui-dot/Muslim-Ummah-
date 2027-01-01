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
  const props = PropertiesService.getScriptProperties();
  return json_({
    success: true,
    service: "Muslim Ummah FCM relay",
    status: "ready",
    purchaseVerificationEnabled: props.getProperty("PLAY_PURCHASE_VERIFICATION_ENABLED") === "true"
  });
}

function doPost(e) {
  try {
    const input = JSON.parse((e && e.postData && e.postData.contents) || "{}");
    if (input.action === "verify_purchase") {
      return json_(verifyPurchase_(input));
    }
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
            android: {
              priority: "HIGH",
              notification: { channel_id: "muslim_ummah_updates" }
            }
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
          if (/UNREGISTERED/.test(text)) {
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

function verifyFirebaseUser_(idToken) {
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
  if (!user || !user.localId || user.emailVerified !== true) {
    throw new Error("A valid, verified Firebase account is required.");
  }
  return { uid: user.localId, email: user.email || "" };
}

function verifyAdmin_(idToken) {
  const user = verifyFirebaseUser_(idToken);
  if (String(user.email).toLowerCase() !== "aqiffarooqui@gmail.com") {
    throw new Error("Only the verified Muslim Ummah administrator may send announcements.");
  }
  return user;
}

function verifyPurchase_(input) {
  const idToken = String(input.idToken || "");
  const purchaseToken = String(input.purchaseToken || "");
  const productId = String(input.productId || "");
  if (!idToken || !purchaseToken || !productId) {
    throw new Error("Missing Firebase ID token, purchase token, or product ID.");
  }
  if (purchaseToken.length > 4096) throw new Error("Invalid purchase token length.");

  const plans = {
    muslim_ummah_sub_7d: "7 Days",
    muslim_ummah_sub_1m: "1 Month",
    muslim_ummah_sub_3m: "3 Months",
    muslim_ummah_sub_9m: "9 Months"
  };
  const planName = plans[productId];
  if (!planName) throw new Error("Unrecognized Muslim Ummah subscription product.");

  const user = verifyFirebaseUser_(idToken);
  const accessToken = getServiceAccessToken_();
  const url = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/" +
    "com.aistudio.muslimpro.mupv/purchases/subscriptionsv2/tokens/" + encodeURIComponent(purchaseToken);
  const response = UrlFetchApp.fetch(url, {
    headers: { Authorization: "Bearer " + accessToken },
    muteHttpExceptions: true
  });
  if (response.getResponseCode() < 200 || response.getResponseCode() >= 300) {
    throw new Error("Google Play could not verify this subscription purchase.");
  }

  const purchase = JSON.parse(response.getContentText());
  const externalAccountId = purchase.externalAccountIdentifiers &&
    purchase.externalAccountIdentifiers.obfuscatedExternalAccountId;
  if (externalAccountId !== sha256Hex_(user.uid)) {
    throw new Error("This Google Play purchase is not linked to the signed-in Muslim Ummah account.");
  }
  const lineItems = purchase.lineItems || [];
  const lineItem = lineItems.find(function(item) { return item.productId === productId; });
  const state = String(purchase.subscriptionState || "");
  const allowedStates = [
    "SUBSCRIPTION_STATE_ACTIVE",
    "SUBSCRIPTION_STATE_IN_GRACE_PERIOD",
    "SUBSCRIPTION_STATE_CANCELED"
  ];
  if (!lineItem || allowedStates.indexOf(state) < 0) {
    throw new Error("Google Play reports this subscription is not currently entitled.");
  }
  const expiryMillis = Date.parse(lineItem.expiryTime || "");
  if (!Number.isFinite(expiryMillis) || expiryMillis <= Date.now()) {
    throw new Error("Google Play reports this subscription has expired.");
  }

  // Serialize token ownership checks and entitlement writes so the same
  // purchase token cannot be claimed concurrently by two Firebase accounts.
  const lock = LockService.getScriptLock();
  if (!lock.tryLock(10000)) throw new Error("Purchase verification is busy; please retry.");
  try {
    const claimedBy = findPurchaseTokenOwner_(accessToken, purchaseToken);
    const expectedPath = "projects/" + PROJECT_ID + "/databases/(default)/documents/users/" + user.uid;
    if (claimedBy && claimedBy !== expectedPath) {
      throw new Error("This Google Play purchase token is already linked to another Muslim Ummah account.");
    }

  const userFields = {
    isPremium: { booleanValue: true },
    planType: { stringValue: planName },
    expiresAt: { integerValue: String(expiryMillis) },
    entitlementSource: { stringValue: "GOOGLE_PLAY" },
    purchaseProductId: { stringValue: productId },
    purchaseToken: { stringValue: purchaseToken },
    subscriptionState: { stringValue: state },
    updatedAt: { timestampValue: new Date().toISOString() }
  };
  patchFirestoreDocument_(accessToken, "users/" + user.uid, userFields);

  const tier = {
    "7 Days": "SEVEN_DAY",
    "1 Month": "MONTHLY",
    "3 Months": "QUARTERLY",
    "9 Months": "NINE_MONTH"
  }[planName];
  patchFirestoreDocument_(accessToken, "entitlements/" + user.uid, {
    userId: { stringValue: user.uid },
    email: { stringValue: user.email },
    tier: { stringValue: tier },
    isActive: { booleanValue: true },
    source: { stringValue: "GOOGLE_PLAY" },
    planName: { stringValue: planName },
    expiresAtMillis: { integerValue: String(expiryMillis) },
    purchaseProductId: { stringValue: productId },
    updatedAt: { timestampValue: new Date().toISOString() }
  });
  } finally {
    lock.releaseLock();
  }

  return {
    success: true,
    productId: productId,
    planName: planName,
    expiryTimeMillis: expiryMillis,
    subscriptionState: state
  };
}

/**
 * Run setupSubscriptionSyncTrigger once from the Apps Script editor after
 * Play Console API access is configured. It refreshes active Play entitlements
 * every six hours so renewals, cancellations, refunds, and expiries are reflected.
 */
function setupSubscriptionSyncTrigger() {
  ScriptApp.getProjectTriggers().forEach(function(trigger) {
    if (trigger.getHandlerFunction() === "syncAllSubscriptions") {
      ScriptApp.deleteTrigger(trigger);
    }
  });
  ScriptApp.newTrigger("syncAllSubscriptions").timeBased().everyHours(6).create();
}

function syncAllSubscriptions() {
  if (PropertiesService.getScriptProperties().getProperty("PLAY_PURCHASE_VERIFICATION_ENABLED") !== "true") {
    console.log("Subscription sync skipped: Play purchase verification is not enabled.");
    return { checked: 0, updated: 0, errors: 0, skipped: true };
  }
  const accessToken = getServiceAccessToken_();
  const docs = listPremiumUserDocuments_(accessToken);
  let updated = 0;
  let errors = 0;

  docs.forEach(function(doc) {
    try {
      const uid = doc.name.split("/").pop();
      const fields = doc.fields || {};
      const purchaseToken = fields.purchaseToken && fields.purchaseToken.stringValue;
      const productId = fields.purchaseProductId && fields.purchaseProductId.stringValue;
      const source = fields.entitlementSource && fields.entitlementSource.stringValue;
      const email = fields.email && fields.email.stringValue || "";
      if (!uid || !purchaseToken || !productId || source !== "GOOGLE_PLAY") return;

      const url = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/" +
        "com.aistudio.muslimpro.mupv/purchases/subscriptionsv2/tokens/" + encodeURIComponent(purchaseToken);
      const response = UrlFetchApp.fetch(url, {
        headers: { Authorization: "Bearer " + accessToken },
        muteHttpExceptions: true
      });

      let active = false;
      let state = "NOT_ENTITLED";
      let expiryMillis = 0;
      if (response.getResponseCode() >= 200 && response.getResponseCode() < 300) {
        const purchase = JSON.parse(response.getContentText());
        state = String(purchase.subscriptionState || "NOT_ENTITLED");
        const externalAccountId = purchase.externalAccountIdentifiers &&
          purchase.externalAccountIdentifiers.obfuscatedExternalAccountId;
        const lineItem = (purchase.lineItems || []).find(function(item) {
          return item.productId === productId;
        });
        expiryMillis = lineItem ? Date.parse(lineItem.expiryTime || "") : 0;
        active = externalAccountId === sha256Hex_(uid) &&
          ["SUBSCRIPTION_STATE_ACTIVE", "SUBSCRIPTION_STATE_IN_GRACE_PERIOD", "SUBSCRIPTION_STATE_CANCELED"].indexOf(state) >= 0 &&
          Number.isFinite(expiryMillis) && expiryMillis > Date.now();
      } else if (response.getResponseCode() !== 404 && response.getResponseCode() !== 410) {
        // Transient/API permission failures must not revoke a user's entitlement.
        errors++;
        console.warn("Subscription refresh failed for " + uid + " (HTTP " + response.getResponseCode() + ").");
        return;
      }

      const plans = {
        muslim_ummah_sub_7d: "7 Days",
        muslim_ummah_sub_1m: "1 Month",
        muslim_ummah_sub_3m: "3 Months",
        muslim_ummah_sub_9m: "9 Months"
      };
      const planName = plans[productId];
      if (!planName) {
        errors++;
        console.warn("Unknown subscription product on user " + uid + ".");
        return;
      }

      patchFirestoreDocument_(accessToken, "users/" + uid, {
        isPremium: { booleanValue: active },
        planType: { stringValue: active ? planName : "Free" },
        expiresAt: active ? { integerValue: String(expiryMillis) } : { nullValue: null },
        subscriptionState: { stringValue: state },
        updatedAt: { timestampValue: new Date().toISOString() }
      });
      const tier = {
        "7 Days": "SEVEN_DAY",
        "1 Month": "MONTHLY",
        "3 Months": "QUARTERLY",
        "9 Months": "NINE_MONTH"
      }[planName];
      patchFirestoreDocument_(accessToken, "entitlements/" + uid, {
        userId: { stringValue: uid },
        email: { stringValue: email },
        tier: { stringValue: tier },
        isActive: { booleanValue: active },
        source: { stringValue: "GOOGLE_PLAY" },
        planName: { stringValue: active ? planName : "Free" },
        expiresAtMillis: active ? { integerValue: String(expiryMillis) } : { nullValue: null },
        purchaseProductId: { stringValue: productId },
        updatedAt: { timestampValue: new Date().toISOString() }
      });
      updated++;
    } catch (error) {
      errors++;
      console.error("Subscription refresh error: " + (error && error.message ? error.message : error));
    }
  });

  const result = { checked: docs.length, updated: updated, errors: errors };
  console.log(JSON.stringify(result));
  return result;
}

function listPremiumUserDocuments_(accessToken) {
  const url = "https://firestore.googleapis.com/v1/projects/" + PROJECT_ID +
    "/databases/(default)/documents:runQuery";
  const response = UrlFetchApp.fetch(url, {
    method: "post",
    contentType: "application/json",
    headers: { Authorization: "Bearer " + accessToken },
    payload: JSON.stringify({
      structuredQuery: {
        from: [{ collectionId: "users" }],
        where: {
          fieldFilter: {
            field: { fieldPath: "isPremium" },
            op: "EQUAL",
            value: { booleanValue: true }
          }
        },
        limit: 500
      }
    }),
    muteHttpExceptions: true
  });
  if (response.getResponseCode() < 200 || response.getResponseCode() >= 300) {
    throw new Error("Could not list active Premium users for subscription refresh.");
  }
  return JSON.parse(response.getContentText())
    .map(function(row) { return row.document; })
    .filter(function(doc) { return !!doc; });
}

function sha256Hex_(value) {
  const bytes = Utilities.computeDigest(
    Utilities.DigestAlgorithm.SHA_256,
    value,
    Utilities.Charset.UTF_8
  );
  return bytes.map(function(byte) {
    return ("0" + (byte & 0xff).toString(16)).slice(-2);
  }).join("");
}

function findPurchaseTokenOwner_(accessToken, purchaseToken) {
  const url = "https://firestore.googleapis.com/v1/projects/" + PROJECT_ID +
    "/databases/(default)/documents:runQuery";
  const response = UrlFetchApp.fetch(url, {
    method: "post",
    contentType: "application/json",
    headers: { Authorization: "Bearer " + accessToken },
    payload: JSON.stringify({
      structuredQuery: {
        from: [{ collectionId: "users" }],
        where: {
          fieldFilter: {
            field: { fieldPath: "purchaseToken" },
            op: "EQUAL",
            value: { stringValue: purchaseToken }
          }
        },
        limit: 2
      }
    }),
    muteHttpExceptions: true
  });
  if (response.getResponseCode() < 200 || response.getResponseCode() >= 300) {
    throw new Error("Could not check whether this purchase token is already linked.");
  }
  const rows = JSON.parse(response.getContentText());
  const docs = rows.map(function(row) { return row.document; }).filter(Boolean);
  if (docs.length > 1) throw new Error("Purchase token is linked to multiple accounts; contact support.");
  return docs.length ? docs[0].name : "";
}

function patchFirestoreDocument_(accessToken, relativePath, fields) {
  const base = "https://firestore.googleapis.com/v1/projects/" + PROJECT_ID +
    "/databases/(default)/documents/" + relativePath;
  const fieldPaths = Object.keys(fields).map(function(field) {
    return "updateMask.fieldPaths=" + encodeURIComponent(field);
  }).join("&");
  const response = UrlFetchApp.fetch(base + "?" + fieldPaths, {
    method: "patch",
    contentType: "application/json",
    headers: { Authorization: "Bearer " + accessToken },
    payload: JSON.stringify({ fields: fields }),
    muteHttpExceptions: true
  });
  if (response.getResponseCode() < 200 || response.getResponseCode() >= 300) {
    throw new Error("Could not save the verified subscription entitlement to Firestore.");
  }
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
    scope: "https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/firebase.messaging https://www.googleapis.com/auth/androidpublisher",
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
