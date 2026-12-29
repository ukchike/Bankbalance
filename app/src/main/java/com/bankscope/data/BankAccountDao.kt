package com.bankscope.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface BankAccountDao {
    /** The user's own order first; until they reorder, largest balance first. */
    @Query("SELECT * FROM bank_accounts ORDER BY sortOrder, CAST(latestBalanceAmount AS REAL) DESC, institutionName COLLATE NOCASE")
    fun observeAllAccounts(): Flow<List<BankAccountEntity>>

    @Query("UPDATE bank_accounts SET accountIdentifier = :identifier WHERE accountId = :accountId")
    suspend fun updateAccountIdentifier(accountId: String, identifier: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAccount(account: BankAccountEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTransaction(transaction: TransactionEntity): Long

    @Query("SELECT * FROM bank_transactions WHERE deduplicationFingerprint = :fingerprint LIMIT 1")
    suspend fun findTransaction(fingerprint: String): TransactionEntity?

    /** The same balance for the same account, received within the given window (one alert read twice). */
    @Query("SELECT COUNT(*) FROM balance_observations WHERE accountId = :accountId AND amount = :amount AND receivedAt BETWEEN :from AND :to")
    suspend fun countObservations(accountId: String, amount: String, from: Long, to: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun rememberDeleted(deleted: DeletedAccountEntity)

    @Query("SELECT * FROM deleted_accounts")
    suspend fun getDeletedAccounts(): List<DeletedAccountEntity>

    @Query("SELECT * FROM bank_transactions ORDER BY COALESCE(eventAt, receivedAt) DESC")
    fun observeTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM bank_transactions WHERE reviewStatus != 'MATCHED' ORDER BY receivedAt DESC")
    fun observeTransactionsNeedingReview(): Flow<List<TransactionEntity>>

    @Query("UPDATE bank_transactions SET accountId = :accountId, reviewStatus = 'MATCHED' WHERE transactionId = :transactionId")
    suspend fun assignTransaction(transactionId: String, accountId: String)

    @Query("UPDATE bank_transactions SET category = :category, isInternalTransfer = :isInternalTransfer WHERE transactionId = :transactionId")
    suspend fun updateTransactionCategory(transactionId: String, category: String, isInternalTransfer: Boolean)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(budget: BudgetEntity)

    @Query("SELECT * FROM category_budgets WHERE monthKey = :monthKey ORDER BY category")
    fun observeBudgets(monthKey: String): Flow<List<BudgetEntity>>

    @Query("DELETE FROM category_budgets WHERE budgetId = :budgetId")
    suspend fun deleteBudget(budgetId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertObservation(observation: BalanceObservationEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(account: BankAccountEntity)

    @Query("UPDATE balance_observations SET accountId = :to WHERE accountId = :from")
    suspend fun moveObservations(from: String, to: String)

    @Query("UPDATE bank_transactions SET accountId = :to WHERE accountId = :from")
    suspend fun moveTransactions(from: String, to: String)

    @Query("UPDATE bank_accounts SET nickname = :nickname WHERE accountId = :accountId")
    suspend fun setNickname(accountId: String, nickname: String?)

    @Query("UPDATE bank_accounts SET sortOrder = :sortOrder WHERE accountId = :accountId")
    suspend fun setSortOrder(accountId: String, sortOrder: Int)

    @Query("UPDATE bank_accounts SET lowBalanceAlert = :threshold WHERE accountId = :accountId")
    suspend fun setLowBalanceAlert(accountId: String, threshold: String?)

    @Query("SELECT * FROM balance_observations ORDER BY COALESCE(eventAt, receivedAt)")
    fun observeAllObservations(): kotlinx.coroutines.flow.Flow<List<BalanceObservationEntity>>

    @Query("UPDATE bank_accounts SET isIncluded = :included WHERE accountId = :accountId")
    suspend fun setIncluded(accountId: String, included: Boolean)

    @Query("UPDATE bank_accounts SET isHidden = :hidden WHERE accountId = :accountId")
    suspend fun setHidden(accountId: String, hidden: Boolean)

    /**
     * Refreshes the dashboard balance only if [eventAt] is at least as recent as the balance
     * already shown, so an older SMS read later (e.g. during a full inbox scan) never overwrites a
     * newer one. Callers always supply a time: the bank's stated event time when it could be read,
     * otherwise the time the SMS/notification arrived. Returns the number of rows updated.
     */
    @Query("""
        UPDATE bank_accounts
        SET latestBalanceAmount = :amount,
            latestBalanceType = :balanceType,
            latestBalanceEventAt = :eventAt,
            lastReceivedAt = :receivedAt,
            latestBalanceSource = :source
        WHERE accountId = :accountId
          AND (latestBalanceEventAt IS NULL OR :eventAt >= latestBalanceEventAt)
    """)
    suspend fun updateLatestBalanceIfNewer(
        accountId: String,
        amount: String,
        balanceType: String,
        eventAt: Long,
        receivedAt: Long,
        source: String
    ): Int

    /**
     * Unconditionally applies a manually-entered balance correction, bypassing the
     * "only if newer" guard in [updateLatestBalanceIfNewer]: the user is explicitly asserting
     * this is the correct current balance, so it always takes effect immediately regardless of
     * the event time on whatever observation is currently stored.
     */
    @Query("""
        UPDATE bank_accounts
        SET latestBalanceAmount = :amount,
            latestBalanceType = 'MANUAL',
            latestBalanceEventAt = :eventAt,
            lastReceivedAt = :eventAt,
            latestBalanceSource = 'MANUAL'
        WHERE accountId = :accountId
    """)
    suspend fun setManualBalance(accountId: String, amount: String, eventAt: Long)

    @Query("DELETE FROM bank_accounts WHERE accountId = :accountId")
    suspend fun deleteAccountRow(accountId: String)

    @Query("DELETE FROM balance_observations WHERE accountId = :accountId")
    suspend fun deleteObservationsForAccount(accountId: String)

    @Query("DELETE FROM bank_transactions WHERE accountId = :accountId")
    suspend fun deleteTransactionsForAccount(accountId: String)

    /**
     * Deletes an account along with the balance observations and transactions tied to it.
     * Transactions still pending account assignment (accountId IS NULL) are left untouched
     * since they aren't this account's history.
     */
    @Transaction
    suspend fun deleteAccountAndHistory(accountId: String, deletedAt: Long = System.currentTimeMillis()) {
        getAllAccountsOnce().firstOrNull { it.accountId == accountId }?.let {
            rememberDeleted(DeletedAccountEntity(accountId, it.institutionName, it.accountIdentifier, it.currencyCode, deletedAt))
        }
        deleteObservationsForAccount(accountId)
        deleteTransactionsForAccount(accountId)
        deleteAccountRow(accountId)
    }

    @Query("SELECT * FROM bank_accounts ORDER BY institutionName COLLATE NOCASE, accountIdentifier")
    suspend fun getAllAccountsOnce(): List<BankAccountEntity>

    @Query("SELECT * FROM balance_observations ORDER BY receivedAt")
    suspend fun getAllObservationsOnce(): List<BalanceObservationEntity>

    @Query("SELECT * FROM bank_transactions ORDER BY receivedAt")
    suspend fun getAllTransactionsOnce(): List<TransactionEntity>

    @Query("SELECT * FROM category_budgets ORDER BY monthKey, category")
    suspend fun getAllBudgetsOnce(): List<BudgetEntity>
}
