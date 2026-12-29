package com.bankscope.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.util.concurrent.atomic.AtomicBoolean

@Database(
    entities = [BankAccountEntity::class, BalanceObservationEntity::class, TransactionEntity::class, BudgetEntity::class, DeletedAccountEntity::class],
    version = 6,
    exportSchema = false
)
abstract class BankBalanceDatabase : RoomDatabase() {
    abstract fun bankAccountDao(): BankAccountDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS bank_transactions (
                        transactionId TEXT NOT NULL PRIMARY KEY,
                        accountId TEXT,
                        institutionName TEXT NOT NULL,
                        accountHint TEXT,
                        direction TEXT,
                        amount TEXT,
                        currencyCode TEXT NOT NULL,
                        description TEXT,
                        eventAt INTEGER,
                        receivedAt INTEGER NOT NULL,
                        sourceType TEXT NOT NULL,
                        confidence REAL NOT NULL,
                        deduplicationFingerprint TEXT NOT NULL,
                        reviewStatus TEXT NOT NULL
                    )
                """.trimIndent())
                database.execSQL("CREATE INDEX IF NOT EXISTS index_bank_transactions_accountId ON bank_transactions(accountId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_bank_transactions_eventAt ON bank_transactions(eventAt)")
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_bank_transactions_deduplicationFingerprint ON bank_transactions(deduplicationFingerprint)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE bank_transactions ADD COLUMN category TEXT NOT NULL DEFAULT 'OTHER'")
                database.execSQL("ALTER TABLE bank_transactions ADD COLUMN isInternalTransfer INTEGER NOT NULL DEFAULT 0")
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS category_budgets (
                        budgetId TEXT NOT NULL PRIMARY KEY,
                        category TEXT NOT NULL,
                        currencyCode TEXT NOT NULL,
                        monthKey TEXT NOT NULL,
                        limitAmount TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                """.trimIndent())
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_category_budgets_category_currencyCode_monthKey ON category_budgets(category, currencyCode, monthKey)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE bank_accounts ADD COLUMN latestBalanceSource TEXT")
                database.execSQL("UPDATE bank_accounts SET latestBalanceSource = 'MANUAL' WHERE latestBalanceType = 'MANUAL'")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE bank_accounts ADD COLUMN nickname TEXT")
                database.execSQL("ALTER TABLE bank_accounts ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE bank_accounts ADD COLUMN lowBalanceAlert TEXT")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("""
                    CREATE TABLE IF NOT EXISTS deleted_accounts (
                        accountId TEXT NOT NULL PRIMARY KEY,
                        institutionName TEXT NOT NULL,
                        accountIdentifier TEXT NOT NULL,
                        currencyCode TEXT NOT NULL,
                        deletedAt INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }

        @Volatile private var INSTANCE: BankBalanceDatabase? = null

        /**
         * The database is encrypted at rest with SQLCipher. The passphrase is random bytes held
         * only in Keystore-backed [EncryptedSharedPreferences] (see [SecureKeyProvider]) — it is
         * never hardcoded and never leaves the device. A plaintext database from a build that
         * predates this change will not open against the encrypted factory; there is no
         * automatic migration path for that one-time transition, since SQLCipher cannot read an
         * unencrypted file as encrypted. A fresh install, or clearing app data once, is required
         * when upgrading from such a build.
         */
        // Unlike the older net.sqlcipher.database API, this library has no loadLibs() helper and
        // never calls System.loadLibrary itself anywhere in its Java code — the embedding app is
        // responsible for loading its native library before the first database is opened.
        private val nativeLibraryLoaded = AtomicBoolean(false)

        fun getInstance(context: Context): BankBalanceDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: run {
                    val appContext = context.applicationContext
                    if (nativeLibraryLoaded.compareAndSet(false, true)) {
                        System.loadLibrary("sqlcipher")
                    }
                    val passphrase = SecureKeyProvider(appContext).getOrCreateDatabasePassphrase()
                    val factory = SupportOpenHelperFactory(passphrase)
                    Room.databaseBuilder(appContext, BankBalanceDatabase::class.java, "bankbalance.db")
                        .openHelperFactory(factory)
                        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                        .build()
                        .also { INSTANCE = it }
                }
            }
    }
}
