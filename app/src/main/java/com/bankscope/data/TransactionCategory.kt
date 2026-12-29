package com.bankscope.data

/** The enum names are what is stored; [label] is what people see. */
enum class TransactionCategory(val label: String) {
    TRANSFER("Transfer"), AIRTIME_DATA("Airtime & data"), UTILITIES("Utilities"), FOOD_DINING("Food & dining"),
    TRANSPORT("Transport"), SHOPPING("Shopping"), SUBSCRIPTIONS("Subscriptions"), CASH_WITHDRAWAL("Cash withdrawal"),
    BANK_CHARGES("Bank charges"), INCOME("Income"), OTHER("Other");

    companion object {
        fun from(stored: String): TransactionCategory = entries.firstOrNull { it.name == stored } ?: OTHER
    }
}

object TransactionCategoriser {
    /** Whole words only: "pos" must not match "deposit", nor "disco" "discount". */
    private fun words(vararg words: String) = Regex("""(?i)\b(?:${words.joinToString("|")})\b""")

    private val rules = listOf(
        TransactionCategory.TRANSFER to words("own account", "self transfer", "between accounts", "intra account"),
        TransactionCategory.AIRTIME_DATA to words("airtime", "data bundle", "recharge", "top ?up", "vtu"),
        TransactionCategory.UTILITIES to words("electricity", "disco", "[a-z]+edc", "utility", "water bill", "waste bill"),
        TransactionCategory.FOOD_DINING to words("restaurants?", "foods?", "grocery", "groceries", "supermarket", "cafe", "eatery", "kitchen"),
        TransactionCategory.TRANSPORT to words("uber", "bolt", "indrive", "transport", "fuel", "petrol", "parking"),
        TransactionCategory.SUBSCRIPTIONS to words("netflix", "spotify", "subscriptions?", "icloud", "google one", "dstv", "gotv"),
        TransactionCategory.CASH_WITHDRAWAL to words("atm", "cash withdrawal"),
        TransactionCategory.BANK_CHARGES to words("commission", "stamp duty", "sms alert", "sms charges?", "maintenance fee", "bank charges?", "vat", "emtl")
    )
    private val shopping = words("pos", "prch", "purchase", "shop", "store", "mart")

    fun suggest(description: String?, direction: String?): TransactionCategory {
        val text = description.orEmpty()
        rules.firstOrNull { (_, regex) -> regex.containsMatchIn(text) }?.let { return it.first }
        if (direction == "CREDIT") return TransactionCategory.INCOME
        return if (shopping.containsMatchIn(text)) TransactionCategory.SHOPPING else TransactionCategory.OTHER
    }
}
