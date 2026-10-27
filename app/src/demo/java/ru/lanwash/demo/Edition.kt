package ru.lanwash.demo

import ru.lanwash.demo.domain.Role
import ru.lanwash.demo.ui.session.ScannerScreen

/** «LanWash Demo» для защиты: все четыре роли, регистрация клиента и анкета мойки. */
object Edition : EditionConfig {
    override val roles: Set<Role> = Role.entries.toSet()
    override val registration = true
    override val businessApply = true
    override val wrongRoleMessage = "Этот аккаунт недоступен в демо"
    override val scanner: QrScanner = { snapshot, onBack, onCode -> ScannerScreen(snapshot, onBack, onCode) }
}
