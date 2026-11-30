package ru.lanwash.domain

import kotlinx.serialization.Serializable

@Serializable
enum class AvailabilityStatus { AVAILABLE, UNAVAILABLE }

@Serializable
data class EmployeeAvailability(
    val employeeId: String,
    val day: Long,
    val status: AvailabilityStatus,
    val startMinute: Int? = null,
    val endMinute: Int? = null,
    val note: String = "",
    val updatedAt: Long = 0,
    val updatedBy: String = "",
)

@Serializable
data class ScheduleResponse(
    val wash: Wash,
    val appointments: List<Appointment> = emptyList(),
    val employees: List<Employee> = emptyList(),
    val availability: List<EmployeeAvailability> = emptyList(),
    val users: List<User> = emptyList(),
    val cars: List<Car> = emptyList(),
    val services: List<Service> = emptyList(),
)

@Serializable
data class ScheduleClientResponse(val user: User?, val cars: List<Car> = emptyList())
