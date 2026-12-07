package com.bankscope.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds a full local export of a user's data (accounts, balance history, transactions and
 * budgets) as JSON, so a user can get their data out independent of the transactions-only CSV
 * export. Mirrors the account-deletion boundary: nothing here is uploaded anywhere, it is written
 * to wherever the caller points the resulting string.
 */
object DataExporter {
    fun toJson(
        accounts: List<BankAccountEntity>,
        observations: List<BalanceObservationEntity>,
        transactions: List<TransactionEntity>,
        budgets: List<BudgetEntity>
    ): String {
        val root = JSONObject()
        root.put("exportedAt", System.currentTimeMillis())
        root.put("accounts", JSONArray(accounts.map(::accountJson)))
        root.put("balanceObservations", JSONArray(observations.map(::observationJson)))
        root.put("transactions", JSONArray(transactions.map(::transactionJson)))
        root.put("budgets", JSONArray(budgets.map(::budgetJson)))
        return root.toString(2)
    }

    private fun accountJson(account: BankAccountEntity) = JSONObject().apply {
        put("accountId", account.accountId)
        put("institutionName", account.institutionName)
        put("accountIdentifier", account.accountIdentifier)
        put("currencyCode", account.currencyCode)
        put("accountType", account.accountType)
        put("latestBalanceAmount", account.latestBalanceAmount)
        put("latestBalanceType", account.latestBalanceType)
        put("latestBalanceEventAt", account.latestBalanceEventAt)
        put("lastReceivedAt", account.lastReceivedAt)
        put("isIncluded", account.isIncluded)
        put("isHidden", account.isHidden)
        put("createdAt", account.createdAt)
        put("latestBalanceSource", account.latestBalanceSource)
        put("nickname", account.nickname)
        put("sortOrder", account.sortOrder)
        put("lowBalanceAlert", account.lowBalanceAlert)
    }

    private fun observationJson(observation: BalanceObservationEntity) = JSONObject().apply {
        put("observationId", observation.observationId)
        put("accountId", observation.accountId)
        put("amount", observation.amount)
        put("currencyCode", observation.currencyCode)
        put("balanceType", observation.balanceType)
        put("eventAt", observation.eventAt)
        put("receivedAt", observation.receivedAt)
        put("sourceType", observation.sourceType)
        put("confidence", observation.confidence)
        put("parserVersion", observation.parserVersion)
        put("deduplicationFingerprint", observation.deduplicationFingerprint)
    }

    private fun transactionJson(transaction: TransactionEntity) = JSONObject().apply {
        put("transactionId", transaction.transactionId)
        put("accountId", transaction.accountId)
        put("institutionName", transaction.institutionName)
        put("accountHint", transaction.accountHint)
        put("direction", transaction.direction)
        put("amount", transaction.amount)
        put("currencyCode", transaction.currencyCode)
        put("description", transaction.description)
        put("eventAt", transaction.eventAt)
        put("receivedAt", transaction.receivedAt)
        put("sourceType", transaction.sourceType)
        put("confidence", transaction.confidence)
        put("reviewStatus", transaction.reviewStatus)
        put("category", transaction.category)
        put("isInternalTransfer", transaction.isInternalTransfer)
        put("deduplicationFingerprint", transaction.deduplicationFingerprint)
    }

    private fun budgetJson(budget: BudgetEntity) = JSONObject().apply {
        put("budgetId", budget.budgetId)
        put("category", budget.category)
        put("currencyCode", budget.currencyCode)
        put("monthKey", budget.monthKey)
        put("limitAmount", budget.limitAmount)
        put("createdAt", budget.createdAt)
    }

    /** Everything read back from an export, ready to be written to the database. */
    data class Restored(
        val accounts: List<BankAccountEntity>,
        val observations: List<BalanceObservationEntity>,
        val transactions: List<TransactionEntity>,
        val budgets: List<BudgetEntity>
    )

    /** Reads a file produced by [toJson], including exports from older versions of the app. */
    fun fromJson(json: String): Restored {
        val root = JSONObject(json)
        fun JSONObject.str(key: String): String? = if (isNull(key) || !has(key)) null else getString(key)
        fun JSONObject.lng(key: String): Long? = if (isNull(key) || !has(key)) null else getLong(key)
        fun <T> JSONObject.list(key: String, map: (JSONObject) -> T): List<T> {
            val array = optJSONArray(key) ?: return emptyList()
            return (0 until array.length()).map { map(array.getJSONObject(it)) }
        }
        val accounts = root.list("accounts") { a ->
            BankAccountEntity(
                accountId = a.getString("accountId"),
                institutionName = a.getString("institutionName"),
                accountIdentifier = a.optString("accountIdentifier"),
                currencyCode = a.getString("currencyCode"),
                accountType = a.str("accountType"),
                latestBalanceAmount = a.str("latestBalanceAmount"),
                latestBalanceType = a.str("latestBalanceType") ?: "UNKNOWN",
                latestBalanceEventAt = a.lng("latestBalanceEventAt"),
                lastReceivedAt = a.lng("lastReceivedAt"),
                isIncluded = a.optBoolean("isIncluded", true),
                isHidden = a.optBoolean("isHidden", false),
                createdAt = a.lng("createdAt") ?: System.currentTimeMillis(),
                latestBalanceSource = a.str("latestBalanceSource"),
                nickname = a.str("nickname"),
                sortOrder = a.optInt("sortOrder", 0),
                lowBalanceAlert = a.str("lowBalanceAlert")
            )
        }
        val observations = root.list("balanceObservations") { o ->
            val id = o.getString("observationId")
            BalanceObservationEntity(
                observationId = id,
                accountId = o.getString("accountId"),
                amount = o.getString("amount"),
                currencyCode = o.getString("currencyCode"),
                balanceType = o.optString("balanceType", "UNKNOWN"),
                eventAt = o.lng("eventAt"),
                receivedAt = o.getLong("receivedAt"),
                sourceType = o.optString("sourceType", "RESTORED"),
                parserVersion = o.str("parserVersion"),
                confidence = o.optDouble("confidence", 1.0),
                deduplicationFingerprint = o.str("deduplicationFingerprint") ?: "restored:$id"
            )
        }
        val transactions = root.list("transactions") { t ->
            val id = t.getString("transactionId")
            TransactionEntity(
                transactionId = id,
                accountId = t.str("accountId"),
                institutionName = t.getString("institutionName"),
                accountHint = t.str("accountHint"),
                direction = t.str("direction"),
                amount = t.str("amount"),
                currencyCode = t.getString("currencyCode"),
                description = t.str("description"),
                eventAt = t.lng("eventAt"),
                receivedAt = t.getLong("receivedAt"),
                sourceType = t.optString("sourceType", "RESTORED"),
                confidence = t.optDouble("confidence", 1.0),
                deduplicationFingerprint = t.str("deduplicationFingerprint") ?: "restored:$id",
                reviewStatus = t.optString("reviewStatus", "MATCHED"),
                category = t.optString("category", TransactionCategory.OTHER.name),
                isInternalTransfer = t.optBoolean("isInternalTransfer", false)
            )
        }
        val budgets = root.list("budgets") { b ->
            BudgetEntity(
                budgetId = b.getString("budgetId"),
                category = b.getString("category"),
                currencyCode = b.getString("currencyCode"),
                monthKey = b.getString("monthKey"),
                limitAmount = b.getString("limitAmount"),
                createdAt = b.optLong("createdAt", System.currentTimeMillis())
            )
        }
        return Restored(accounts, observations, transactions, budgets)
    }
}
