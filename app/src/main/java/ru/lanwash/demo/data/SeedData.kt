package ru.lanwash.demo.data

import ru.lanwash.demo.domain.AppSnapshot

/**
 * Начальные данные сборки.
 * demo: демо-мойки, встроенные аккаунты и история визитов (src/demo).
 * client и business: пустая база без встроенных аккаунтов (src/remote), пока данные не приходят с сервера.
 */
interface SeedData {
    /** Снимок для самого первого запуска. */
    fun create(now: Long): AppSnapshot

    /** Дополняет сохранённые данные при каждом запуске: встроенные мойки, отзывы, восстановленные встроенные аккаунты. */
    fun complete(snapshot: AppSnapshot, now: Long): AppSnapshot

    /** Пароль встроенных аккаунтов; null — у сборки их нет. */
    val builtInPassword: String?

    /** Встроенные аккаунты, которым пароль создаётся заново, если его нет в базе. */
    val repairedIdentityIds: Set<String>
}
