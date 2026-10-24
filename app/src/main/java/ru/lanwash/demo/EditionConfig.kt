package ru.lanwash.demo

import androidx.compose.runtime.Composable
import ru.lanwash.demo.domain.AppSnapshot
import ru.lanwash.demo.domain.Role
import ru.lanwash.demo.domain.User

/** Экран сканера QR кассира: снимок, «назад» и распознанный код. */
typealias QrScanner = @Composable (snapshot: AppSnapshot, onBack: () -> Unit, onCode: (String) -> Unit) -> Unit

/**
 * Чем отличаются приложения из одного кода. Значения задаёт объект `Edition` в каждом flavor:
 * src/demo — все роли, src/client — «LanWash» для клиентов, src/business — «LanWash Бизнес».
 */
interface EditionConfig {
    /** Роли, которым можно войти в это приложение. */
    val roles: Set<Role>

    /** Регистрация клиента на экране входа. */
    val registration: Boolean

    /** Вход в анкету «Подключить мойку» на экране входа. */
    val businessApply: Boolean

    /** Ошибка, когда вошли аккаунтом роли, которой в этом приложении нет. */
    val wrongRoleMessage: String

    /** Сканер QR кассира (src/scanner); null — в приложении нет камеры. */
    val scanner: QrScanner?

    fun allows(role: Role): Boolean = role in roles

    /** Аккаунты одного номера, которые можно открыть в этом приложении. */
    fun allowed(accounts: List<User>): List<User> = accounts.filter { allows(it.role) }
}
