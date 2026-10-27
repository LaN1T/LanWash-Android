package ru.lanwash.demo.domain

import org.junit.Assert.*
import org.junit.Test

class BonusEngineTest {
    private val now = 1_800_000_000_000L
    private val rules = LoyaltyRules("network", cashbackPercent = 10, maxSpendPercent = 30, validityDays = 90)
    private fun seed() = AppSnapshot(
        bonusLots = listOf(
            BonusLot("later", "customer", "network", 800, 800, now + 60 * BonusEngine.DAY_MILLIS, now - 20 * BonusEngine.DAY_MILLIS),
            BonusLot("earlier", "customer", "network", 200, 200, now + 5 * BonusEngine.DAY_MILLIS, now - 85 * BonusEngine.DAY_MILLIS),
            BonusLot("other-owner", "customer", "other-network", 500, 500, now + BonusEngine.DAY_MILLIS, now),
            BonusLot("other-user", "other-customer", "network", 600, 600, now + BonusEngine.DAY_MILLIS, now),
        ), rules = listOf(rules),
    )
    private fun settle(data: AppSnapshot = seed(), spend: Int = 300, source: String = "booking-1") = BonusEngine.settle(
        data, "customer", "network", "wash", source, 1000, spend, now, "Мойка",
    )

    @Test fun cashbackOnlyUsesMoneyPortion() {
        val result = settle()
        assertEquals(70, result.operations.single { it.type == OperationType.CASHBACK }.amount)
        assertEquals(700, result.operations.single { it.type == OperationType.PAYMENT }.amount)
        assertEquals(300, result.operations.single { it.type == OperationType.SPEND }.amount)
        assertEquals(770, result.walletBalance("customer", "network", now))
    }

    @Test fun lotsAreConsumedByEarliestExpiry() {
        val result = settle()
        assertEquals(0, result.bonusLots.single { it.id == "earlier" }.remaining)
        assertEquals(700, result.bonusLots.single { it.id == "later" }.remaining)
    }

    @Test fun ownerAndUserWalletsStayIsolated() {
        val result = settle()
        assertEquals(500, result.walletBalance("customer", "other-network", now))
        assertEquals(600, result.walletBalance("other-customer", "network", now))
    }

    @Test fun activeBookingsReserveBonusesWithinTheirOwnerWallet() {
        val wash = Wash("wash", "network", "Мойка", "Москва", 55.7, 37.6, 2, 2, 4.8, 20, 0.5)
        val reservation = Appointment("booking", "customer", "wash", "car", listOf("service"), now + BonusEngine.DAY_MILLIS, 40, 1000, bonusSpend = 300)
        val data = seed().copy(washes = listOf(wash), appointments = listOf(reservation))
        assertEquals(1000, data.walletBalance("customer", "network", now))
        assertEquals(700, data.availableBonusBalance("customer", "network", now))
        assertEquals(500, data.availableBonusBalance("customer", "other-network", now))
        assertEquals(1000, data.copy(appointments = listOf(reservation.copy(status = AppointmentStatus.CANCELLED))).availableBonusBalance("customer", "network", now))
    }

    @Test fun repeatedSettlementCannotAwardTwice() {
        val first = settle()
        val second = settle(first)
        assertEquals(first, second)
        assertEquals(1, second.bonusLots.count { it.id == "cashback:booking-1" })
    }

    @Test fun separateTransactionsHaveSeparateLedgerEntries() {
        val first = settle()
        val second = settle(first, spend = 100, source = "session-1")
        assertEquals(2, second.operations.count { it.type == OperationType.PAYMENT })
        assertEquals(760, second.walletBalance("customer", "network", now))
    }

    @Test(expected = IllegalArgumentException::class) fun cannotSpendBeyondPercentageCap() { settle(spend = 301) }
    @Test(expected = IllegalArgumentException::class) fun cannotSpendNegativeAmount() { settle(spend = -1) }

    @Test(expected = IllegalArgumentException::class) fun cannotSpendOtherOwnersBonuses() {
        val data = seed().copy(bonusLots = seed().bonusLots.filter { it.ownerId != "network" })
        settle(data, spend = 1)
    }

    @Test fun expiredLotsAreNotSpendable() {
        val expired = seed().copy(bonusLots = listOf(BonusLot("expired", "customer", "network", 500, 500, now, now - BonusEngine.DAY_MILLIS)))
        assertEquals(0, expired.walletBalance("customer", "network", now))
        val result = settle(expired, spend = 0)
        assertEquals(100, result.walletBalance("customer", "network", now))
        assertEquals(500, result.operations.single { it.type == OperationType.EXPIRED }.amount)
    }

    @Test fun expiryIsIdempotentAndLoggedOnce() {
        val data = seed().copy(bonusLots = listOf(BonusLot("expired", "customer", "network", 500, 250, now - 1, now - BonusEngine.DAY_MILLIS)))
        val first = BonusEngine.expire(data, now)
        assertEquals(250, first.operations.single().amount)
        assertEquals(first, BonusEngine.expire(first, now + BonusEngine.DAY_MILLIS))
    }

    @Test fun newlyEarnedLotUsesConfiguredExpiry() {
        val lot = settle().bonusLots.single { it.id == "cashback:booking-1" }
        assertEquals(now + 90L * BonusEngine.DAY_MILLIS, lot.expiresAt)
    }

    @Test fun zeroCashbackCreatesNoEmptyLot() {
        val result = settle(seed().copy(rules = listOf(rules.copy(cashbackPercent = 0))))
        assertFalse(result.bonusLots.any { it.id == "cashback:booking-1" })
        assertFalse(result.operations.any { it.type == OperationType.CASHBACK })
    }

    @Test fun moneyArithmeticRoundsDownWithoutFloatErrors() {
        assertEquals(179, BonusEngine.maxSpend(599, 10_000, rules))
        assertEquals(42, BonusEngine.cashback(599, 179, rules))
    }

    @Test fun highAmountPercentageDoesNotOverflowIntMultiplication() {
        assertEquals(600_000_000, BonusEngine.maxSpend(2_000_000_000, 2_000_000_000, rules))
    }

    @Test(expected = IllegalArgumentException::class) fun rejectsInvalidRules() {
        BonusEngine.validateRules(rules.copy(maxSpendPercent = 101))
    }

    @Test fun subscriptionPriceIsZeroOrFrom100To100000() {
        listOf(0, 100, 6_000, 100_000).forEach { BonusEngine.validateRules(rules.copy(subscriptionPrice = it)) }
        listOf(-1, 1, 99, 100_001).forEach { price ->
            assertTrue(price.toString(), runCatching { BonusEngine.validateRules(rules.copy(subscriptionPrice = price)) }.exceptionOrNull() is IllegalArgumentException)
        }
    }

    @Test fun paymentQuotePreservesOtherReservationsAfterSomeLotsExpire() {
        val wash = Wash("wash", "network", "Мойка", "Москва", 55.7, 37.6, 2, 2, 4.8, 20, 0.5)
        val first = Appointment("first", "customer", "wash", "car", listOf("service"), now + BonusEngine.DAY_MILLIS, 40, 800, bonusSpend = 240)
        val second = first.copy(id = "second", startAt = first.startAt + 3_600_000)
        val data = seed().copy(washes = listOf(wash), appointments = listOf(first, second), bonusLots = listOf(
            BonusLot("expired", "customer", "network", 200, 200, now, now - 1000),
            BonusLot("valid", "customer", "network", 300, 300, now + 3 * BonusEngine.DAY_MILLIS, now),
        ))
        val quote = data.paymentQuote(first, now)
        assertEquals(60, quote.bonusSpend)
        assertEquals(740, quote.moneyPaid)
        assertEquals(74, quote.cashback)
        val settled = BonusEngine.settle(data, "customer", "network", "wash", first.id,
            first.total, quote.bonusSpend, now, "Мойка", rules)
        assertTrue(settled.walletBalance("customer", "network", now) >= second.bonusSpend)
    }

    @Test fun pastDayReservationsDoNotHoldBonusesAfterTheirMoscowDayEnds() {
        val wash = Wash("wash", "network", "Мойка", "Москва", 55.7, 37.6, 2, 2, 4.8, 20, 0.5)
        val past = Appointment("missed", "customer", "wash", "car", listOf("service"), now - 2 * BonusEngine.DAY_MILLIS, 40, 800, bonusSpend = 240)
        val data = seed().copy(washes = listOf(wash), appointments = listOf(past))
        assertEquals(data.walletBalance("customer", "network", now), data.availableBonusBalance("customer", "network", now))
        val refreshed = SnapshotMaintenance.refresh(data, now)
        assertEquals(AppointmentStatus.CANCELLED, refreshed.appointments.single().status)
        assertEquals(refreshed, SnapshotMaintenance.refresh(refreshed, now))
    }

    @Test fun allFinancialEntriesCarryTheCashierAndChosenChannel() {
        val settled = BonusEngine.settle(seed(), "customer", "network", "wash", "paid", 1000, 300,
            now, "Мойка", actorUserId = "cashier", paymentChannel = PaymentChannel.CASH)
        val entries = settled.operations.filter { it.sourceId == "paid" }
        assertEquals(3, entries.size)
        assertTrue(entries.all { it.actorUserId == "cashier" && it.paymentChannel == PaymentChannel.CASH })
    }

    @Test fun legacyApprovedReceiptUsesThePaymentDateAndCashbackInVisitAccounting() {
        val wash = Wash("wash", "network", "Мойка", "Москва", 55.7, 37.6, 2, 2, 4.8, 20, 0.5)
        val claim = ReceiptClaim("old", "customer", "wash", 100, now - BonusEngine.DAY_MILLIS, approved = true)
        val data = seed().copy(washes = listOf(wash), receiptClaims = listOf(claim), operations = listOf(
            WalletOperation("payment:receipt:old", "customer", "network", OperationType.PAYMENT, 100, now, "Чек", "receipt:old", "wash"),
            WalletOperation("cashback:receipt:old", "customer", "network", OperationType.CASHBACK, 10, now, "Чек", "receipt:old", "wash"),
        ))
        val visit = data.completedVisits().single()
        assertEquals(VisitKind.RECEIPT, visit.kind)
        assertEquals(now, visit.completedAt)
        assertEquals(100, visit.moneyPaid)
        assertEquals(10, visit.cashback)
    }
}
