package ru.lanwash.demo.data

import androidx.room.withTransaction
import javax.inject.Inject
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.lanwash.demo.domain.*

internal data class PersistentState(val snapshot: AppSnapshot, val credentials: List<CredentialRow>)

open class DemoStorage @Inject constructor(private val database: DemoDatabase) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    internal suspend fun load(): PersistentState = database.withTransaction {
        val dao = database.dao()
        PersistentState(AppSnapshot(
            users = dao.users().map { json.decodeFromString<User>(it.payload) },
            washes = dao.washes().map { json.decodeFromString<Wash>(it.payload) },
            services = dao.services().map { json.decodeFromString<Service>(it.payload) },
            cars = dao.cars().map { json.decodeFromString<Car>(it.payload) },
            appointments = dao.appointments().map { json.decodeFromString<Appointment>(it.payload) },
            bonusLots = dao.bonusLots().map { json.decodeFromString<BonusLot>(it.payload) },
            operations = dao.operations().map { json.decodeFromString<WalletOperation>(it.payload) },
            rules = dao.rules().map { json.decodeFromString<LoyaltyRules>(it.payload) },
            washApplications = dao.washApplications().map { json.decodeFromString<WashApplication>(it.payload) },
            complaints = dao.complaints().map { json.decodeFromString<Complaint>(it.payload) },
            employees = dao.employees().map { json.decodeFromString<Employee>(it.payload) },
            receiptClaims = dao.receipts().map { json.decodeFromString<ReceiptClaim>(it.payload) },
            subscriptions = dao.subscriptions().map { json.decodeFromString<Subscription>(it.payload) },
            networks = dao.washNetworks().map { json.decodeFromString<WashNetwork>(it.payload) },
            subscriptionPlans = dao.subscriptionPlans().map { json.decodeFromString<SubscriptionPlan>(it.payload) },
            reviews = dao.reviews().map { json.decodeFromString<Review>(it.payload) },
            ready = true,
        ), dao.credentials())
    }

    internal open suspend fun save(state: PersistentState) = database.withTransaction {
        val dao = database.dao()
        val snapshot = state.snapshot
        dao.clearUsers(); dao.insertUsers(snapshot.users.map { UserRow(it.id, json.encodeToString(it)) })
        dao.clearWashes(); dao.insertWashes(snapshot.washes.map { WashRow(it.id, json.encodeToString(it)) })
        dao.clearServices(); dao.insertServices(snapshot.services.map { ServiceRow(it.id, json.encodeToString(it)) })
        dao.clearCars(); dao.insertCars(snapshot.cars.map { CarRow(it.id, json.encodeToString(it)) })
        dao.clearAppointments(); dao.insertAppointments(snapshot.appointments.map { AppointmentRow(it.id, json.encodeToString(it)) })
        dao.clearBonusLots(); dao.insertBonusLots(snapshot.bonusLots.map { BonusLotRow(it.id, json.encodeToString(it)) })
        dao.clearOperations(); dao.insertOperations(snapshot.operations.map { OperationRow(it.id, json.encodeToString(it)) })
        dao.clearWashApplications(); dao.insertWashApplications(snapshot.washApplications.map { WashApplicationRow(it.id, json.encodeToString(it)) })
        dao.clearRules(); dao.insertRules(snapshot.rules.map { RulesRow(it.ownerId, json.encodeToString(it)) })
        dao.clearComplaints(); dao.insertComplaints(snapshot.complaints.map { ComplaintRow(it.id, json.encodeToString(it)) })
        dao.clearEmployees(); dao.insertEmployees(snapshot.employees.map { EmployeeRow(it.id, json.encodeToString(it)) })
        dao.clearReceipts(); dao.insertReceipts(snapshot.receiptClaims.map { ReceiptRow(it.id, json.encodeToString(it)) })
        dao.clearSubscriptions(); dao.insertSubscriptions(snapshot.subscriptions.map { SubscriptionRow(it.id, json.encodeToString(it)) })
        dao.clearWashNetworks(); dao.insertWashNetworks(snapshot.networks.map { WashNetworkRow(it.id, json.encodeToString(it)) })
        dao.clearSubscriptionPlans(); dao.insertSubscriptionPlans(snapshot.subscriptionPlans.map { SubscriptionPlanRow(it.id, json.encodeToString(it)) })
        dao.clearReviews(); dao.insertReviews(snapshot.reviews.filter { it.userId != null }.map { ReviewRow(it.id, json.encodeToString(it)) })
        dao.clearCredentials(); dao.insertCredentials(state.credentials)
    }
}
