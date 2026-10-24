package ru.lanwash.demo

import ru.lanwash.demo.domain.Role
import ru.lanwash.demo.ui.session.ScannerScreen

/** «LanWash Бизнес» для владельцев, сотрудников и администратора платформы: только вход и анкета мойки, без регистрации. */
object Edition : EditionConfig {
    override val roles: Set<Role> = setOf(Role.OWNER, Role.EMPLOYEE, Role.ADMIN)
    override val registration = false
    override val businessApply = true
    override val wrongRoleMessage = "Это аккаунт клиента. Войдите в приложение «LanWash»"
    override val scanner: QrScanner = { snapshot, onBack, onCode -> ScannerScreen(snapshot, onBack, onCode) }
}
