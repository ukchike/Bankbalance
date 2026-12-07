package com.bankscope.backup

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-protected backup file format, so balances, nicknames and manual corrections survive a
 * phone change (the database itself is tied to this phone's Keystore and can't be copied).
 *
 * Layout: "BBK1" | salt (16) | iv (12) | AES-256-GCM ciphertext+tag. The key is derived from the
 * password with PBKDF2-HMAC-SHA256. A wrong password or a tampered file fails the GCM tag check.
 */
object BackupCrypto {
    private val MAGIC = "BBK1".toByteArray(Charsets.US_ASCII)
    private const val ITERATIONS = 210_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    const val MIN_PASSWORD_LENGTH = 8

    class WrongPasswordException : Exception("Wrong password, or the file is damaged.")
    class NotABackupException : Exception("This isn't a BankBalance backup file.")

    fun encrypt(plain: ByteArray, password: CharArray): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        cipher.updateAAD(MAGIC)
        val body = cipher.doFinal(plain)
        return ByteBuffer.allocate(MAGIC.size + salt.size + iv.size + body.size)
            .put(MAGIC).put(salt).put(iv).put(body).array()
    }

    fun decrypt(file: ByteArray, password: CharArray): ByteArray {
        if (file.size < MAGIC.size + SALT_BYTES + IV_BYTES + 16 || !file.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            throw NotABackupException()
        }
        val salt = file.copyOfRange(MAGIC.size, MAGIC.size + SALT_BYTES)
        val iv = file.copyOfRange(MAGIC.size + SALT_BYTES, MAGIC.size + SALT_BYTES + IV_BYTES)
        val body = file.copyOfRange(MAGIC.size + SALT_BYTES + IV_BYTES, file.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        cipher.updateAAD(MAGIC)
        return try {
            cipher.doFinal(body)
        } catch (e: AEADBadTagException) {
            throw WrongPasswordException()
        }
    }

    private fun key(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, ITERATIONS, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
