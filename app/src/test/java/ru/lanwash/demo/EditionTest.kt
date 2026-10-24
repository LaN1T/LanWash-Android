package ru.lanwash.demo

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.lanwash.demo.domain.Role
import ru.lanwash.demo.domain.User

class EditionTest {
    @Test fun allowedKeepsOnlyRolesOfThisApp() {
        val expected = when (BuildConfig.FLAVOR) {
            "client" -> listOf(Role.CLIENT)
            "business" -> listOf(Role.OWNER, Role.EMPLOYEE, Role.ADMIN)
            else -> Role.entries
        }
        val accounts = Role.entries.map { User(it.name, it.title, "+79990000000", it) }
        assertEquals(expected, Edition.allowed(accounts).map { it.role })
    }
}
