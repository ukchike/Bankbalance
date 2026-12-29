package com.bankscope.data

import android.content.Context
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.SecureRandom

/**
 * Generates and stores the local database's encryption passphrase. The passphrase itself is
 * random bytes with no meaning on its own; what protects it is that it's kept only in
 * [EncryptedSharedPreferences], which wraps its values with a key that never leaves the Android
 * Keystore (hardware-backed where the device supports it). Losing the Keystore entry (e.g. app
 * data wipe) makes the encrypted database file permanently unreadable, same as losing any other
 * at-rest encryption key — there is no recovery path, by design.
 */
class SecureKeyProvider(context: Context) {
    private val appContext = context.applicationContext

    private val masterKey by lazy {
        MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
    }

    private val prefs by lazy {
        EncryptedSharedPreferences.create(
            appContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    /** Returns the database passphrase, generating and persisting a new random one on first run. */
    fun getOrCreateDatabasePassphrase(): ByteArray {
        val existing = prefs.getString(KEY_DB_PASSPHRASE, null)
        if (existing != null) return existing.toByteArray(Charsets.UTF_8)

        val randomBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val generated = Base64.encodeToString(randomBytes, Base64.NO_WRAP)
        // Written synchronously: a database created with a key that never reached disk (process
        // killed straight after first launch) could not be opened again.
        check(prefs.edit().putString(KEY_DB_PASSPHRASE, generated).commit()) { "Couldn't save the database key" }
        return generated.toByteArray(Charsets.UTF_8)
    }

    /**
     * Password for automatic backups. The background job needs it to encrypt without asking, so it
     * is kept here, wrapped by the Keystore like the database key. It never leaves the phone; the
     * backup files themselves can only be opened with it.
     */
    var autoBackupPassword: String?
        get() = prefs.getString(KEY_BACKUP_PASSWORD, null)
        set(value) {
            prefs.edit().apply { if (value == null) remove(KEY_BACKUP_PASSWORD) else putString(KEY_BACKUP_PASSWORD, value) }.apply()
        }

    private companion object {
        const val PREFS_NAME = "bankbalance_secure_prefs"
        const val KEY_DB_PASSPHRASE = "db_passphrase"
        const val KEY_BACKUP_PASSWORD = "auto_backup_password"
    }
}
