package com.bankscope.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BackupCryptoTest {
    private val data = """{"accounts":[{"accountId":"1","latestBalanceAmount":"131555.00"}]}""".toByteArray()

    @Test fun `round trip with the right password`() {
        val file = BackupCrypto.encrypt(data, "correct horse".toCharArray())
        assertArrayEquals(data, BackupCrypto.decrypt(file, "correct horse".toCharArray()))
    }

    @Test fun `file does not contain the plain data`() {
        val file = String(BackupCrypto.encrypt(data, "correct horse".toCharArray()), Charsets.ISO_8859_1)
        assertFalse(file.contains("131555"))
    }

    @Test(expected = BackupCrypto.WrongPasswordException::class)
    fun `wrong password is rejected`() {
        val file = BackupCrypto.encrypt(data, "correct horse".toCharArray())
        BackupCrypto.decrypt(file, "wrong horse".toCharArray())
    }

    @Test(expected = BackupCrypto.WrongPasswordException::class)
    fun `tampered file is rejected`() {
        val file = BackupCrypto.encrypt(data, "correct horse".toCharArray())
        file[file.size - 20] = (file[file.size - 20].toInt() xor 1).toByte()
        BackupCrypto.decrypt(file, "correct horse".toCharArray())
    }

    @Test(expected = BackupCrypto.NotABackupException::class)
    fun `other files are rejected`() {
        BackupCrypto.decrypt("hello world, not a backup at all".toByteArray(), "x".toCharArray())
    }
}
