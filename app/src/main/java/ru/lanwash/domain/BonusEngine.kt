package ru.lanwash.domain

/** Чистые расчёты бонусного счёта: снимок на входе, снимок на выходе, без побочных эффектов. */
object BonusEngine {
    const val DAY_MILLIS: Long = 86_400_000L

    fun expire(snapshot: AppSnapshot, now: Long): AppSnapshot {
        val expired = snapshot.bonusLots.filter { it.remaining > 0 && it.expiresAt <= now }
        if (expired.isEmpty()) return snapshot
        val operations = expired.map { lot ->
            WalletOperation("expire:${lot.id}", lot.userId, lot.ownerId, OperationType.EXPIRED,
                lot.remaining, now, "Истёк срок действия бонусов", lot.id, paymentChannel = PaymentChannel.SYSTEM)
        }.filterNot { operation -> snapshot.operations.any { it.id == operation.id } }
        val ids = expired.map { it.id }.toSet()
        return snapshot.copy(
            bonusLots = snapshot.bonusLots.map { if (it.id in ids) it.copy(remaining = 0) else it },
            operations = snapshot.operations + operations,
        )
    }

    fun maxSpend(total: Int, balance: Int, rules: LoyaltyRules): Int {
        validateRules(rules)
        require(total >= 0 && balance >= 0) { "Сумма не может быть отрицательной" }
        return minOf((total.toLong() * rules.maxSpendPercent / 100).toInt(), balance)
    }

    fun cashback(total: Int, bonusSpend: Int, rules: LoyaltyRules): Int {
        validateRules(rules)
        require(total >= 0 && bonusSpend in 0..total) { "Некорректная сумма оплаты" }
        return ((total.toLong() - bonusSpend) * rules.cashbackPercent / 100).toInt()
    }

    fun settle(
        snapshot: AppSnapshot,
        userId: String,
        ownerId: String,
        washId: String,
        sourceId: String,
        total: Int,
        bonusSpend: Int,
        now: Long,
        description: String,
        rulesOverride: LoyaltyRules? = null,
        actorUserId: String? = null,
        paymentChannel: PaymentChannel = PaymentChannel.UNKNOWN,
    ): AppSnapshot {
        if (snapshot.operations.any { it.id == "payment:$sourceId" }) return snapshot
        val fresh = expire(snapshot, now)
        val rules = rulesOverride ?: fresh.rulesFor(ownerId)
        require(rules.ownerId == ownerId) { "Правила лояльности относятся к другой сети" }
        require(total > 0) { "Сумма оплаты должна быть больше нуля" }
        val balance = fresh.walletBalance(userId, ownerId, now)
        require(bonusSpend in 0..maxSpend(total, balance, rules)) { "Недостаточно бонусов или превышен лимит списания" }
        var remainingSpend = bonusSpend
        val updatedById = fresh.bonusLots
            .filter { it.userId == userId && it.ownerId == ownerId && it.expiresAt > now && it.remaining > 0 }
            .sortedWith(compareBy<BonusLot> { it.expiresAt }.thenBy { it.createdAt }.thenBy { it.id })
            .associate { lot ->
                val consumed = minOf(remainingSpend, lot.remaining)
                remainingSpend -= consumed
                lot.id to lot.copy(remaining = lot.remaining - consumed)
            }
        val earned = cashback(total, bonusSpend, rules)
        val newLot = if (earned > 0) listOf(
            BonusLot("cashback:$sourceId", userId, ownerId, earned, earned,
                now + rules.validityDays * DAY_MILLIS, now)
        ) else emptyList()
        val entries = mutableListOf(
            WalletOperation("payment:$sourceId", userId, ownerId, OperationType.PAYMENT,
                total - bonusSpend, now, description, sourceId, washId, actorUserId, paymentChannel)
        )
        if (bonusSpend > 0) entries += WalletOperation("spend:$sourceId", userId, ownerId,
            OperationType.SPEND, bonusSpend, now, description, sourceId, washId, actorUserId, paymentChannel)
        if (earned > 0) entries += WalletOperation("cashback:$sourceId", userId, ownerId,
            OperationType.CASHBACK, earned, now, description, sourceId, washId, actorUserId, paymentChannel)
        return fresh.copy(
            bonusLots = fresh.bonusLots.map { updatedById[it.id] ?: it } + newLot,
            operations = fresh.operations + entries,
        )
    }

    fun validateRules(rules: LoyaltyRules) {
        require(rules.cashbackPercent in 0..50) { "Кешбэк должен быть от 0 до 50%" }
        require(rules.maxSpendPercent in 0..100) { "Лимит списания должен быть от 0 до 100%" }
        require(rules.validityDays in 1..365) { "Срок действия должен быть от 1 до 365 дней" }
        require(rules.subscriptionPrice == 0 || rules.subscriptionPrice in 100..100_000) { "Цена абонемента должна быть 0 или от 100 до 100 000 ₽" }
    }
}
