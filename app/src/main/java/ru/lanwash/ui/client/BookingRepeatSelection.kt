package ru.lanwash.ui.client

import ru.lanwash.domain.Service

data class BookingRepeatSelection(
    val carId: String,
    val serviceId: String,
    val extraIds: List<String>,
)

fun bookingRepeatSelection(carId: String, serviceIds: List<String>, services: List<Service>): BookingRepeatSelection {
    val selected = services.filter { it.id in serviceIds }
    return BookingRepeatSelection(
        carId = carId,
        serviceId = selected.firstOrNull { !it.extra }?.id.orEmpty(),
        extraIds = selected.filter { it.extra }.map { it.id },
    )
}
