package com.bankscope.notifications

data class NotificationSource(
    val packageName: String,
    val displayName: String
)

object NotificationSources {
    val supported = listOf(
        NotificationSource("com.opay.wallet", "OPay"),
        NotificationSource("com.palmpay.ng", "PalmPay"),
        NotificationSource("com.moniepoint.personal", "Moniepoint"),
        NotificationSource("com.gtbank.gtworld", "GTBank"),
        NotificationSource("com.accessbank.accessmore", "Access Bank"),
        NotificationSource("com.zenithbank.eazybanking", "Zenith Bank")
    )

    fun displayName(packageName: String): String? =
        supported.firstOrNull { it.packageName == packageName }?.displayName

    /**
     * Resolve known institutions using the package identifier first, then notification
     * title and installed app label. This avoids silently dropping bank apps whose
     * Android package identifier differs from the small initial allow-list. The message text is
     * deliberately not used: anyone can write a bank's name in a message.
     */
    fun resolve(packageName: String, notificationTitle: String, appLabel: String): String? =
        if (packageName in CHAT_APPS) null
        else displayName(packageName)
            ?: com.bankscope.parser.Institutions.resolve(appLabel, packageName, notificationTitle)

    /** In chat apps the title is a contact name and the text is written by people, not banks. */
    private val CHAT_APPS = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web", "com.facebook.orca",
        "com.facebook.katana", "com.instagram.android", "com.twitter.android", "com.snapchat.android", "com.slack",
        "com.google.android.apps.dynamite", "com.microsoft.teams", "org.thoughtcrime.securesms"
    )
}
