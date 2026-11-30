package ru.lanwash.domain

import kotlinx.serialization.Serializable

enum class NetworkPeriod { TRIAL, MONTH, YEAR, ONE_TIME }

fun networkMonthlyPrice(washCount: Int) = 1490 + 790 * maxOf(0, washCount - 1)

fun networkInvoicePrice(washCount: Int, period: NetworkPeriod) = when (period) {
    NetworkPeriod.MONTH -> networkMonthlyPrice(washCount)
    NetworkPeriod.YEAR -> networkMonthlyPrice(washCount) * 10
    else -> throw IllegalArgumentException("Выберите месячный или годовой период")
}

fun WashNetwork.isActiveAt(now: Long) = active && (validUntil == 0L || validUntil > now)

@Serializable
data class NetworkInvoice(
    val id: String,
    val networkId: String,
    val ownerId: String,
    val period: NetworkPeriod,
    val amount: Int,
    val washCount: Int,
    val status: String,
    val createdAt: Long,
    val paidAt: Long? = null,
)
