package ru.lanwash.demo

import ru.lanwash.demo.domain.Role

/** «LanWash» для клиентов: регистрация есть, кабинетов мойки и камеры нет. */
object Edition : EditionConfig {
    override val roles: Set<Role> = setOf(Role.CLIENT)
    override val registration = true
    override val businessApply = false
    override val wrongRoleMessage = "Это аккаунт мойки. Войдите в приложение «LanWash Бизнес»"
    override val scanner: QrScanner? = null
}
