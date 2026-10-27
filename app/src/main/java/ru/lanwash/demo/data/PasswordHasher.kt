package ru.lanwash.demo.data

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

internal object PasswordHasher {
    private const val ITERATIONS = 60_000
    fun create(userId: String, password: String): CredentialRow {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return CredentialRow(userId, Base64.getEncoder().encodeToString(salt), hash(password, salt))
    }
    fun matches(password: String, credential: CredentialRow): Boolean {
        val candidate = hash(password, Base64.getDecoder().decode(credential.salt))
        return MessageDigest.isEqual(candidate.toByteArray(), credential.hash.toByteArray())
    }
    private fun hash(password: String, salt: ByteArray): String {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
        return try {
            Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded)
        } finally { spec.clearPassword() }
    }
}
