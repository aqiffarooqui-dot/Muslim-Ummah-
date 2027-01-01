package com.example.ui.components

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.subscription.BillingConnectionState
import com.example.data.subscription.PlayBillingManager
import com.example.data.subscription.PlayPurchaseVerifier
import com.example.data.subscription.SubscriptionPlanConfig
import com.example.data.subscription.SubscriptionPricingManager
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaywallModal(
    featureTrigger: String,
    onDismiss: () -> Unit,
    onSubscribe: (Activity, String) -> Unit,
    onRestorePurchases: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? Activity

    val livePlans by SubscriptionPricingManager.plansState.collectAsState()
    val availablePlans = remember(livePlans) { livePlans.filter { it.isEnabled } }

    val billingState by PlayBillingManager.connectionState.collectAsState()
    val playProducts by PlayBillingManager.availableProducts.collectAsState()
    val billingStatusMsg by PlayBillingManager.billingStatusMessage.collectAsState()
    val isPurchasing by PlayBillingManager.isPurchasing.collectAsState()
    var purchaseVerificationReady by remember { mutableStateOf(false) }
    var verificationCheckComplete by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        purchaseVerificationReady = runCatching { PlayPurchaseVerifier.isConfigured() }.getOrDefault(false)
        verificationCheckComplete = true
    }

    var selectedPlanId by remember(availablePlans) {
        mutableStateOf(availablePlans.find { it.id == "plan_1_year" }?.id ?: availablePlans.firstOrNull()?.id ?: "plan_1_month")
    }

    val selectedPlan = availablePlans.find { it.id == selectedPlanId } ?: availablePlans.firstOrNull()
    val selectedPlayProduct = selectedPlan?.googlePlayProductId?.let { playProducts[it] }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 36.dp)
                .verticalScroll(rememberScrollState())
                .testTag("paywall_modal"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header Badge
            Surface(
                shape = CircleShape,
                color = GoldSecondary.copy(alpha = 0.2f),
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.WorkspacePremium,
                        contentDescription = "Premium",
                        tint = GoldSecondary,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Muslim Ummah Premium",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Unlock additional worship tools, supported cloud sync, premium themes and an ad-free experience.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (featureTrigger.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "Feature: $featureTrigger",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Premium capabilities currently available in the app.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BenefitItem("1. Ad-free experience")
                BenefitItem("2. Source-aware AI assistant with cautious, limited guidance")
                BenefitItem("3. Advanced fasting and Qada tracking tools")
                BenefitItem("4. Premium themes and visual customization")
                BenefitItem("5. Supported cloud sync for notes and bookmarks")
                BenefitItem("6. Advanced Tasbih presets and Dhikr history")
                BenefitItem("7. Additional Ruqyah and Dua tools where available")
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "Select a Subscription Plan",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Start)
            )

            Spacer(modifier = Modifier.height(8.dp))

            // The 4 configured Google Play subscription plans
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(availablePlans, key = { it.id }) { plan ->
                    val isSelected = selectedPlanId == plan.id
                    val playProduct = plan.googlePlayProductId?.let { playProducts[it] }
                    PlanSelectionCard(
                        plan = plan,
                        playPrice = playProduct?.formattedPrice,
                        isSelected = isSelected,
                        onClick = { selectedPlanId = plan.id }
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Subscribe Button
            Button(
                onClick = {
                    if (selectedPlan != null && activity != null) {
                        onSubscribe(activity, selectedPlan.id)
                    }
                },
                enabled = !isPurchasing && selectedPlan != null &&
                    selectedPlayProduct != null && billingState is BillingConnectionState.Connected &&
                    verificationCheckComplete && purchaseVerificationReady,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("subscribe_cta_btn"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
            ) {
                if (isPurchasing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                } else {
                    val displayPrice = selectedPlayProduct?.formattedPrice ?: "Price unavailable"

                    Text(
                        text = "Subscribe via Google Play • $displayPrice",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            if (verificationCheckComplete && !purchaseVerificationReady) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Secure Google Play verification is not configured yet. Checkout is temporarily unavailable.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            } else if (!verificationCheckComplete) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Checking secure purchase verification…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Restore Purchases & Billing Info
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onRestorePurchases,
                    enabled = verificationCheckComplete && purchaseVerificationReady,
                    modifier = Modifier.testTag("restore_purchases_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Restore,
                        contentDescription = "Restore",
                        modifier = Modifier.size(16.dp),
                        tint = EmeraldPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Restore Purchases",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Text(
                    text = when (billingState) {
                        is BillingConnectionState.Connected -> "Play Billing: Ready"
                        is BillingConnectionState.Connecting -> "Connecting to Play..."
                        is BillingConnectionState.Unavailable -> "Play Store: Offline"
                        is BillingConnectionState.Disconnected -> "Play Billing: Standby"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!billingStatusMsg.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = billingStatusMsg ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Subscription automatically renews unless canceled in Google Play Store at least 24 hours before the end of the current period. Manage or cancel subscriptions in your Google Play account settings. No commitment, cancel anytime.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                lineHeight = 14.sp
            )
        }
    }
}

@Composable
private fun BenefitItem(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = "Included",
            tint = EmeraldPrimary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun PlanSelectionCard(
    plan: SubscriptionPlanConfig,
    playPrice: String?,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .width(134.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .border(
                width = if (isSelected) 2.5.dp else 1.dp,
                color = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                shape = RoundedCornerShape(16.dp)
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (plan.badge != null) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = GoldSecondary
                ) {
                    Text(
                        text = plan.badge,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(18.dp))
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = plan.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = playPrice ?: "Price unavailable",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = EmeraldPrimary
            )

            Text(
                text = plan.periodDescription,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
