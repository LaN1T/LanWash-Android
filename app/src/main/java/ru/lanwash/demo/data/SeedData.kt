package ru.lanwash.demo.data

import ru.lanwash.demo.domain.AppSnapshot

/**
 * Начальные данные сборки — единственное, чем отличаются demo и prod.
 * demo: демо-мойки, встроенные аккаунты и история визитов (src/demo).
 * prod: каталог моек из assets/washes.json, без встроенных аккаунтов (src/prod).
 */
interface SeedData {
    /** Снимок для самого первого запуска. */
    fun create(now: Long): AppSnapshot

    /** Дополняет сохранённые данные при каждом запуске: новые мойки каталога, отзывы, восстановленные встроенные аккаунты. */
    fun complete(snapshot: AppSnapshot, now: Long): AppSnapshot

    /** Пароль встроенных аккаунтов; null — у сборки их нет. */
    val builtInPassword: String?

    /** Встроенные аккаунты, которым пароль создаётся заново, если его нет в базе. */
    val repairedIdentityIds: Set<String>
}
