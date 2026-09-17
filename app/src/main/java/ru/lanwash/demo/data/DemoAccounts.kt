package ru.lanwash.demo.data

import ru.lanwash.demo.domain.AppSnapshot
import ru.lanwash.demo.domain.Employee
import ru.lanwash.demo.domain.LoyaltyRules
import ru.lanwash.demo.domain.Role
import ru.lanwash.demo.domain.Service
import ru.lanwash.demo.domain.User
import ru.lanwash.demo.domain.Wash
import ru.lanwash.demo.domain.WashType

/** Repair only known built-in identities; never reseed visits, balances or an existing password. */
internal object DemoAccounts {
    val repairedIdentityIds = setOf("owner-shine", "owner-aqua", "owner-akvasim", "employee-manager", "employee-shine", "employee-aqua")
    val builtinWashes = listOf(
        Wash("akvasim", "owner-akvasim", "АкваСим · Газопровод", "Москва, ул. Газопровод, 2А", WashType.CLASSIC,
            55.59105, 37.60225, 3, 3, 4.6, 47, 12.4, hours = "Круглосуточно"),
    )
    val builtinServices = listOf(
        Service("akvasim-complex", "akvasim", "Комплекс",
            "Мойка ковриков (4 шт.), мойка кузова, сушка и протирка кузова, чистка и протирка стёкол изнутри, ополаскивание кузова, пылесос салона, влажная уборка салона",
            1800, 60),
        Service("akvasim-standard", "akvasim", "Стандарт",
            "Мойка ковриков (4 шт.), мойка кузова, сушка и протирка кузова, ополаскивание кузова",
            1200, 25),
    )
    fun complete(snapshot: AppSnapshot): AppSnapshot {
        // Built-in washes ship after install too: add the missing ones, never overwrite edited entries.
        val washes = snapshot.washes.toMutableList()
        builtinWashes.forEach { builtIn -> if (washes.none { it.id == builtIn.id }) washes += builtIn }
        val services = snapshot.services.toMutableList()
        builtinServices.forEach { builtIn ->
            if (services.none { it.id == builtIn.id } && washes.any { it.id == builtIn.washId }) services += builtIn
        }
        val rules = snapshot.rules.toMutableList()
        builtinWashes.map { it.ownerId }.distinct().forEach { ownerId ->
            if (rules.none { it.ownerId == ownerId }) rules += LoyaltyRules(ownerId)
        }
        val restored = snapshot.copy(washes = washes, services = services, rules = rules)
        val users = restored.users.toMutableList()
        val employees = restored.employees.toMutableList()
        fun unusedPhone(preferred: String): String {
            if (users.none { it.phone == preferred }) return preferred
            var number = 9_900_000_001L
            while (users.any { it.phone == "+7$number" }) number++
            return "+7$number"
        }
        listOf(
            User("owner-shine", "Иван · Блеск", "+79000000007", Role.OWNER, ownerId = "owner-shine"),
            User("owner-aqua", "Ольга · Аква", "+79000000008", Role.OWNER, ownerId = "owner-aqua"),
            User("owner-akvasim", "Марина · АкваСим", "+79000000011", Role.OWNER, ownerId = "owner-akvasim"),
        ).forEach { builtIn ->
            if (users.none { it.id == builtIn.id } && restored.washes.any { it.ownerId == builtIn.ownerId })
                users += builtIn.copy(phone = unusedPhone(builtIn.phone))
        }
        val defaults = listOf(
            Employee("employee-manager", "owner", "tverskaya", "Дмитрий Орлов", "Оператор", phone = "+79000000006"),
            Employee("employee-shine", "owner-shine", "petrovka", "Михаил · Блеск", "Кассир", phone = "+79000000009"),
            Employee("employee-aqua", "owner-aqua", "aqua", "Елена · Аква", "Кассир", phone = "+79000000010"),
        )
        defaults.forEach { builtIn ->
            if (restored.washes.none { it.id == builtIn.washId && it.ownerId == builtIn.ownerId }) return@forEach
            val employee = employees.find { it.id == builtIn.id } ?: builtIn.also { employees += it }
            if (users.none { it.id == employee.userId }) users += User(employee.userId, employee.name,
                unusedPhone(employee.phone.ifBlank { builtIn.phone }), Role.EMPLOYEE, employee.ownerId, employee.washId)
        }
        // Employee contact details mirror their login profile; role, assignment and access stay unchanged.
        val updatedEmployees = employees.map { employee ->
            users.find { it.id == employee.userId && it.role == Role.EMPLOYEE }?.let { user ->
                employee.copy(name = user.name, phone = user.phone)
            } ?: employee
        }
        return restored.copy(users = users, employees = updatedEmployees)
    }
}
