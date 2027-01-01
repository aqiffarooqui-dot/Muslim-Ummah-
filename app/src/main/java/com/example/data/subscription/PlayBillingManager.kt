package com.example.data.subscription

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.*
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.security.MessageDigest

sealed class BillingConnectionState {
    data object Disconnected : BillingConnectionState()
    data object Connecting : BillingConnectionState()
    data object Connected : BillingConnectionState()
    data class Unavailable(val message: String) : BillingConnectionState()
}

data class PlayProductInfo(
    val productId: String,
    val title: String,
    val description: String,
    val formattedPrice: String,
    val offerToken: String?,
    val productDetails: ProductDetails
)

/**
 * Production Google Play Billing Architecture for Muslim Ummah.
 * Strictly adheres to Play Billing v7:
 * - Real BillingClient lifecycle
 * - Product loading for the 4 approved subscription tiers
 * - Verified purchase acknowledgment & token handling
 * - Purchase restoration
 * - Secure entitlement synchronization via SubscriptionManager
 * - Graceful handling of unavailable billing states
 * - Never fakes purchases; genuine entitlement comes only from verified transactions or admin grants.
 */
object PlayBillingManager : PurchasesUpdatedListener {
    private const val TAG = "PlayBillingManager"

    private val scope = CoroutineScope(Dispatchers.IO)
    private var billingClient: BillingClient? = null
    private var appContext: Context? = null

    private val _connectionState = MutableStateFlow<BillingConnectionState>(BillingConnectionState.Disconnected)
    val connectionState: StateFlow<BillingConnectionState> = _connectionState.asStateFlow()

    private val _availableProducts = MutableStateFlow<Map<String, PlayProductInfo>>(emptyMap())
    val availableProducts: StateFlow<Map<String, PlayProductInfo>> = _availableProducts.asStateFlow()

    private val _billingStatusMessage = MutableStateFlow<String?>(null)
    val billingStatusMessage: StateFlow<String?> = _billingStatusMessage.asStateFlow()

    private val _isPurchasing = MutableStateFlow(false)
    val isPurchasing: StateFlow<Boolean> = _isPurchasing.asStateFlow()

    // Only the four approved Muslim Ummah Premium subscription products
    val OFFICIAL_SUBSCRIPTION_PRODUCT_IDS = listOf(
        "muslim_ummah_sub_7d",
        "muslim_ummah_sub_1m",
        "muslim_ummah_sub_3m",
        "muslim_ummah_sub_9m"
    )

    fun initialize(context: Context) {
        if (billingClient != null && _connectionState.value == BillingConnectionState.Connected) {
            return
        }
        appContext = context.applicationContext

        val pendingPurchasesParams = PendingPurchasesParams.newBuilder()
            .enableOneTimeProducts()
            .build()

        billingClient = BillingClient.newBuilder(context.applicationContext)
            .setListener(this)
            .enablePendingPurchases(pendingPurchasesParams)
            .build()

        startConnection()
    }

    private fun startConnection() {
        val client = billingClient ?: return
        _connectionState.value = BillingConnectionState.Connecting

        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingResponseCode.OK) {
                    Log.i(TAG, "Google Play Billing Client successfully connected.")
                    _connectionState.value = BillingConnectionState.Connected
                    _billingStatusMessage.value = null
                    querySubscriptionProducts()
                    restorePurchases { _, _ -> }
                } else {
                    val errorMsg = "Billing unavailable: ${billingResult.debugMessage} (code: ${billingResult.responseCode})"
                    Log.w(TAG, errorMsg)
                    _connectionState.value = BillingConnectionState.Unavailable(errorMsg)
                    _billingStatusMessage.value = "Google Play Store unavailable on this device or session"
                }
            }

            override fun onBillingServiceDisconnected() {
                Log.w(TAG, "Billing service disconnected. Will retry connection on demand.")
                _connectionState.value = BillingConnectionState.Disconnected
            }
        })
    }

    /**
     * Query Play Console subscription products for the 4 approved tiers
     */
    fun querySubscriptionProducts() {
        val client = billingClient
        if (client == null || !client.isReady) {
            Log.w(TAG, "Cannot query products: BillingClient is not ready.")
            return
        }

        val productList = OFFICIAL_SUBSCRIPTION_PRODUCT_IDS.map { productId ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(productId)
                .setProductType(ProductType.SUBS)
                .build()
        }

        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        client.queryProductDetailsAsync(params) { billingResult, queryProductDetailsList ->
            if (billingResult.responseCode == BillingResponseCode.OK && queryProductDetailsList != null) {
                val detailsMap = mutableMapOf<String, PlayProductInfo>()
                for (details in queryProductDetailsList) {
                    val offer = details.subscriptionOfferDetails?.firstOrNull()
                    val pricingPhase = offer?.pricingPhases?.pricingPhaseList?.firstOrNull()
                    val priceFormatted = pricingPhase?.formattedPrice ?: details.name

                    detailsMap[details.productId] = PlayProductInfo(
                        productId = details.productId,
                        title = details.title,
                        description = details.description,
                        formattedPrice = priceFormatted,
                        offerToken = offer?.offerToken,
                        productDetails = details
                    )
                }
                _availableProducts.value = detailsMap
                Log.i(TAG, "Loaded ${detailsMap.size} subscription products from Google Play.")
            } else {
                Log.w(TAG, "Failed to query products from Google Play: ${billingResult.debugMessage}")
            }
        }
    }

    /**
     * Initiate genuine Google Play subscription purchase flow.
     * Does NOT fake purchases or grant entitlement before confirmation.
     */
    fun launchPurchaseFlow(
        activity: Activity,
        googlePlayProductId: String,
        onResult: (Boolean, String?) -> Unit
    ) {
        scope.launch {
            val verificationConfigured = runCatching { PlayPurchaseVerifier.isConfigured() }.getOrDefault(false)
            if (!verificationConfigured) {
                withContext(Dispatchers.Main) {
                    onResult(false, "Secure purchase verification is not configured yet. Checkout is temporarily unavailable.")
                }
                return@launch
            }

            val client = billingClient
            if (client == null || !client.isReady) {
                withContext(Dispatchers.Main) {
                    onResult(false, "Google Play Billing is currently not connected or unavailable.")
                }
                return@launch
            }

            val productInfo = _availableProducts.value[googlePlayProductId]
            if (productInfo == null) {
                val note = "Product '$googlePlayProductId' is not yet configured in Google Play Console. External setup in Play Console is required."
                Log.w(TAG, note)
                withContext(Dispatchers.Main) { onResult(false, note) }
                return@launch
            }

            val productDetailsParams = BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(productInfo.productDetails)
                .apply {
                    productInfo.offerToken?.let { setOfferToken(it) }
                }
                .build()

            val firebaseUid = FirebaseAuth.getInstance().currentUser?.uid
            if (firebaseUid.isNullOrBlank()) {
                withContext(Dispatchers.Main) {
                    onResult(false, "Sign in to your Muslim Ummah account before purchasing Premium.")
                }
                return@launch
            }
            val obfuscatedAccountId = MessageDigest.getInstance("SHA-256")
                .digest(firebaseUid.toByteArray(Charsets.UTF_8))
                .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }

            val billingFlowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(productDetailsParams))
                .setObfuscatedAccountId(obfuscatedAccountId)
                .build()

            withContext(Dispatchers.Main) {
                _isPurchasing.value = true
                val billingResult = client.launchBillingFlow(activity, billingFlowParams)
                if (billingResult.responseCode != BillingResponseCode.OK) {
                    _isPurchasing.value = false
                    onResult(false, "Unable to launch checkout: ${billingResult.debugMessage}")
                }
            }
        }
    }

    /**
     * Handles purchases returned by Google Play.
     */
    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: List<Purchase>?) {
        _isPurchasing.value = false
        if (billingResult.responseCode == BillingResponseCode.OK && purchases != null) {
            for (purchase in purchases) {
                handleVerifiedPurchase(purchase)
            }
        } else if (billingResult.responseCode == BillingResponseCode.USER_CANCELED) {
            Log.d(TAG, "User canceled Google Play purchase.")
            _billingStatusMessage.value = "Purchase canceled."
        } else {
            Log.w(TAG, "Purchase error: ${billingResult.debugMessage} (code ${billingResult.responseCode})")
            _billingStatusMessage.value = "Purchase error: ${billingResult.debugMessage}"
        }
    }

    /**
     * Acknowledge and securely sync genuine purchase with SubscriptionManager
     */
    private fun handleVerifiedPurchase(purchase: Purchase) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) {
            Log.d(TAG, "Purchase not completed yet. State: ${purchase.purchaseState}")
            return
        }

        val productId = purchase.products.firstOrNull()
        if (productId.isNullOrBlank()) {
            _billingStatusMessage.value = "Google Play returned a purchase without a product ID."
            return
        }
        val client = billingClient ?: return

        scope.launch {
            val verification = PlayPurchaseVerifier.verifyPurchase(purchase.purchaseToken, productId)
            verification.onSuccess { verified ->
                val userEmail = FirebaseAuth.getInstance().currentUser?.email
                if (userEmail.isNullOrBlank()) {
                    _billingStatusMessage.value = "Purchase verified, but the Muslim Ummah account is signed out."
                    return@onSuccess
                }

                // The relay has already verified the purchase with Google Play and
                // persisted the entitlement to Firestore. Only now update local UI.
                SubscriptionManager.updateEntitlementForUser(
                    email = userEmail,
                    isPremium = true,
                    planType = verified.planName,
                    expiresAt = verified.expiryTimeMillis,
                    source = EntitlementSource.GOOGLE_PLAY
                )
                _billingStatusMessage.value = "Purchase verified: ${verified.planName}."
                Log.i(TAG, "Server-verified Play purchase: ${verified.planName}, expires at ${verified.expiryTimeMillis}")

                if (!purchase.isAcknowledged) {
                    val acknowledgeParams = AcknowledgePurchaseParams.newBuilder()
                        .setPurchaseToken(purchase.purchaseToken)
                        .build()
                    withContext(Dispatchers.Main) {
                        client.acknowledgePurchase(acknowledgeParams) { billingResult ->
                            if (billingResult.responseCode == BillingResponseCode.OK) {
                                Log.i(TAG, "Verified purchase acknowledged: ${purchase.orderId}")
                            } else {
                                Log.e(TAG, "Could not acknowledge verified purchase: ${billingResult.debugMessage}")
                                _billingStatusMessage.value = "Purchase verified; Google Play acknowledgement will be retried."
                            }
                        }
                    }
                }
            }.onFailure { error ->
                Log.e(TAG, "Server-side Google Play purchase verification failed.", error)
                _billingStatusMessage.value =
                    "Purchase is not activated because secure verification failed: ${error.localizedMessage ?: "try again later"}"
            }
        }
    }

    /**
     * Restore existing active purchases from Google Play
     */
    fun restorePurchases(onComplete: (Int, String) -> Unit) {
        val client = billingClient
        if (client == null) {
            onComplete(0, "Google Play Billing is not initialized.")
            return
        }
        if (!client.isReady) {
            scope.launch {
                repeat(20) {
                    if (client.isReady) {
                        queryPurchases(client, onComplete)
                        return@launch
                    }
                    delay(500)
                }
                onComplete(0, "Google Play Billing connection timed out. Try Restore Purchases again.")
            }
            return
        }
        queryPurchases(client, onComplete)
    }

    private fun queryPurchases(
        client: BillingClient,
        onComplete: (Int, String) -> Unit
    ) {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(ProductType.SUBS)
            .build()

        client.queryPurchasesAsync(params) { billingResult, purchasesList ->
            if (billingResult.responseCode == BillingResponseCode.OK) {
                var restoredCount = 0
                for (purchase in purchasesList) {
                    if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                        handleVerifiedPurchase(purchase)
                        restoredCount++
                    }
                }
                onComplete(
                    restoredCount,
                    if (restoredCount > 0) "Found $restoredCount purchase(s); verifying entitlement with Google Play." else "No active Google Play subscriptions found."
                )
            } else {
                onComplete(0, "Could not check purchases: ${billingResult.debugMessage}")
            }
        }
    }

    fun clearStatusMessage() {
        _billingStatusMessage.value = null
    }
}
