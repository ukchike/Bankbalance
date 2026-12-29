package com.bankscope.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Remembers that the user deleted an account, so re-reading old SMS doesn't bring it back. Only
 * alerts that arrived after [deletedAt] can create the account again.
 */
@Entity(tableName = "deleted_accounts")
data class DeletedAccountEntity(
    @PrimaryKey val accountId: String,
    val institutionName: String,
    val accountIdentifier: String,
    val currencyCode: String,
    val deletedAt: Long
)
