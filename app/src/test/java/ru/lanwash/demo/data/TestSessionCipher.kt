package ru.lanwash.demo.data

/** Robolectric не поддерживает Android Keystore: в тестах сессия «шифруется» обратимой меткой. */
object TestSessionCipher : SessionCipher {
    override fun encrypt(value: String): String = "sealed:" + value.reversed()
    override fun decrypt(value: String): String? = value.removePrefix("sealed:").takeIf { value.startsWith("sealed:") }?.reversed()
}
