package ru.lanwash.demo.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

// Each collection has its own table. Payloads keep this local demo's schema compact;
// the repository applies aggregate business rules before replacing rows atomically.
@Entity(tableName = "users") data class UserRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "washes") data class WashRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "services") data class ServiceRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "cars") data class CarRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "appointments") data class AppointmentRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "bonus_lots") data class BonusLotRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "operations") data class OperationRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "wash_applications") data class WashApplicationRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "loyalty_rules") data class RulesRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "complaints") data class ComplaintRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "employees") data class EmployeeRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "receipt_claims") data class ReceiptRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "subscriptions") data class SubscriptionRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "wash_networks") data class WashNetworkRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "subscription_plans") data class SubscriptionPlanRow(@PrimaryKey val id: String, val payload: String)
/** Только отзывы клиентов: отзывы-примеры demo собираются из SeedData при каждом запуске. */
@Entity(tableName = "reviews") data class ReviewRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "credentials") data class CredentialRow(@PrimaryKey val userId: String, val salt: String, val hash: String)

@Dao
abstract class DemoDao {
    @Query("SELECT * FROM users") abstract suspend fun users(): List<UserRow>
    @Query("SELECT * FROM washes") abstract suspend fun washes(): List<WashRow>
    @Query("SELECT * FROM services") abstract suspend fun services(): List<ServiceRow>
    @Query("SELECT * FROM cars") abstract suspend fun cars(): List<CarRow>
    @Query("SELECT * FROM appointments") abstract suspend fun appointments(): List<AppointmentRow>
    @Query("SELECT * FROM appointments WHERE id = :id LIMIT 1") abstract suspend fun appointment(id: String): AppointmentRow?
    @Query("SELECT * FROM bonus_lots") abstract suspend fun bonusLots(): List<BonusLotRow>
    @Query("SELECT * FROM operations") abstract suspend fun operations(): List<OperationRow>
    @Query("SELECT * FROM wash_applications") abstract suspend fun washApplications(): List<WashApplicationRow>
    @Query("SELECT * FROM loyalty_rules") abstract suspend fun rules(): List<RulesRow>
    @Query("SELECT * FROM complaints") abstract suspend fun complaints(): List<ComplaintRow>
    @Query("SELECT * FROM employees") abstract suspend fun employees(): List<EmployeeRow>
    @Query("SELECT * FROM receipt_claims") abstract suspend fun receipts(): List<ReceiptRow>
    @Query("SELECT * FROM subscriptions") abstract suspend fun subscriptions(): List<SubscriptionRow>
    @Query("SELECT * FROM wash_networks") abstract suspend fun washNetworks(): List<WashNetworkRow>
    @Query("SELECT * FROM subscription_plans") abstract suspend fun subscriptionPlans(): List<SubscriptionPlanRow>
    @Query("SELECT * FROM reviews") abstract suspend fun reviews(): List<ReviewRow>
    @Query("SELECT * FROM credentials") abstract suspend fun credentials(): List<CredentialRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertUsers(rows: List<UserRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertWashes(rows: List<WashRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertServices(rows: List<ServiceRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertCars(rows: List<CarRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertAppointments(rows: List<AppointmentRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertBonusLots(rows: List<BonusLotRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertOperations(rows: List<OperationRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertWashApplications(rows: List<WashApplicationRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertRules(rows: List<RulesRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertComplaints(rows: List<ComplaintRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertEmployees(rows: List<EmployeeRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertReceipts(rows: List<ReceiptRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertSubscriptions(rows: List<SubscriptionRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertWashNetworks(rows: List<WashNetworkRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertSubscriptionPlans(rows: List<SubscriptionPlanRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertReviews(rows: List<ReviewRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertCredentials(rows: List<CredentialRow>)

    @Query("DELETE FROM users") abstract suspend fun clearUsers()
    @Query("DELETE FROM washes") abstract suspend fun clearWashes()
    @Query("DELETE FROM services") abstract suspend fun clearServices()
    @Query("DELETE FROM cars") abstract suspend fun clearCars()
    @Query("DELETE FROM appointments") abstract suspend fun clearAppointments()
    @Query("DELETE FROM bonus_lots") abstract suspend fun clearBonusLots()
    @Query("DELETE FROM operations") abstract suspend fun clearOperations()
    @Query("DELETE FROM wash_applications") abstract suspend fun clearWashApplications()
    @Query("DELETE FROM loyalty_rules") abstract suspend fun clearRules()
    @Query("DELETE FROM complaints") abstract suspend fun clearComplaints()
    @Query("DELETE FROM employees") abstract suspend fun clearEmployees()
    @Query("DELETE FROM receipt_claims") abstract suspend fun clearReceipts()
    @Query("DELETE FROM subscriptions") abstract suspend fun clearSubscriptions()
    @Query("DELETE FROM wash_networks") abstract suspend fun clearWashNetworks()
    @Query("DELETE FROM subscription_plans") abstract suspend fun clearSubscriptionPlans()
    @Query("DELETE FROM reviews") abstract suspend fun clearReviews()
    @Query("DELETE FROM credentials") abstract suspend fun clearCredentials()
}

@Database(
    entities = [UserRow::class, WashRow::class, ServiceRow::class, CarRow::class,
        AppointmentRow::class, BonusLotRow::class, OperationRow::class, WashApplicationRow::class,
        RulesRow::class, ComplaintRow::class, EmployeeRow::class,
        ReceiptRow::class, SubscriptionRow::class, WashNetworkRow::class, SubscriptionPlanRow::class, ReviewRow::class, CredentialRow::class],
    version = 5,
    exportSchema = true,
)
abstract class DemoDatabase : RoomDatabase() {
    abstract fun dao(): DemoDao
}
