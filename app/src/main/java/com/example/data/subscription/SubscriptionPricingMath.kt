package com.example.data.subscription

import kotlin.math.roundToInt

/**
 * Pure pricing configuration and calculations, deliberately independent of Firebase
 * so plan validation can run in local JVM unit tests.
 */
object SubscriptionPricingMath {
    val defaultConfigs = listOf(
        SubscriptionPlanConfig("plan_7_days", "7 Days", 7, 49, googlePlayProductId = "muslim_ummah_sub_7d"),
        SubscriptionPlanConfig("plan_1_month", "1 Month", 30, 129, googlePlayProductId = "muslim_ummah_sub_1m"),
        SubscriptionPlanConfig("plan_3_months", "3 Months", 90, 299, badge = "POPULAR", googlePlayProductId = "muslim_ummah_sub_3m"),
        SubscriptionPlanConfig("plan_9_months", "9 Months", 270, 649, googlePlayProductId = "muslim_ummah_sub_9m")
    )

    fun calculateSuggestedPrices(
        plans: List<SubscriptionPlanConfig>,
        basePlanId: String,
        basePrice: Int
    ): Map<String, Int> {
        val basePlan = plans.find { it.id == basePlanId } ?: plans.firstOrNull() ?: return emptyMap()
        if (basePrice <= 0 || basePlan.priceInr <= 0) return emptyMap()
        val ratio = basePrice.toDouble() / basePlan.priceInr
        return plans.associate { plan ->
            plan.id to if (plan.id == basePlanId) basePrice else roundToPricePoint(plan.priceInr * ratio)
        }
    }

    private fun roundToPricePoint(cost: Double): Int {
        val roundedTen = (cost / 10.0).roundToInt() * 10
        val candidate = roundedTen - 1
        return if (candidate < 9) 9 else candidate
    }
}
