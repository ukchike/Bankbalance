package com.bankscope.parser

import java.util.Locale

/**
 * Single directory of Nigerian banks and wallets, shared by the SMS, notification and parser
 * layers so a bank is either recognised everywhere or nowhere. Long aliases match anywhere in
 * the normalised text; short ones (e.g. "uba", "gtb") only match a whole word, so they don't fire
 * inside unrelated words.
 */
object Institutions {
    private class Bank(val name: String, val contains: List<String>, val words: List<String> = emptyList())

    private val banks = listOf(
        Bank("Access Bank", listOf("accessbank", "accessmore", "diamondbank"), listOf("access")),
        Bank("Citibank", listOf("citibank")),
        Bank("Ecobank", listOf("ecobank")),
        Bank("Fidelity Bank", listOf("fidelity")),
        Bank("FirstBank", listOf("firstbank", "firstonline", "firstmobile"), listOf("fbn")),
        Bank("FCMB", listOf("fcmb", "firstcitymonument")),
        Bank("Globus Bank", listOf("globusbank")),
        Bank("GTBank", listOf("gtbank", "gtworld", "guarantytrust", "gtco"), listOf("gtb")),
        Bank("Heritage Bank", listOf("heritagebank")),
        Bank("Jaiz Bank", listOf("jaizbank")),
        Bank("Keystone Bank", listOf("keystone")),
        Bank("Kuda", listOf("kudabank", "kuda")),
        Bank("Lotus Bank", listOf("lotusbank")),
        Bank("Moniepoint", listOf("moniepoint")),
        Bank("OPay", listOf("opay")),
        Bank("PalmPay", listOf("palmpay")),
        Bank("Parallex Bank", listOf("parallex")),
        Bank("Polaris Bank", listOf("polarisbank", "polaris")),
        Bank("PremiumTrust Bank", listOf("premiumtrust")),
        Bank("Providus Bank", listOf("providus")),
        Bank("Stanbic IBTC", listOf("stanbic", "ibtc")),
        Bank("Standard Chartered", listOf("standardchartered", "stanchart")),
        Bank("Sterling Bank", listOf("sterlingbank", "sterling")),
        Bank("SunTrust Bank", listOf("suntrust")),
        Bank("Taj Bank", listOf("tajbank")),
        Bank("Titan Trust Bank", listOf("titantrust")),
        Bank("UBA", listOf("unitedbankforafrica", "ubagroup"), listOf("uba")),
        Bank("Union Bank", listOf("unionbank")),
        Bank("Unity Bank", listOf("unitybank")),
        Bank("VFD Bank", listOf("vfdbank", "vbank")),
        Bank("Wema Bank", listOf("wemabank", "wema", "alat")),
        Bank("Zenith Bank", listOf("zenithbank", "zenith"))
    )

    /** Returns the canonical bank name for the first candidate text that names a known bank. */
    fun resolve(vararg candidates: String?): String? {
        for (candidate in candidates) {
            if (candidate.isNullOrBlank()) continue
            val lower = candidate.lowercase(Locale.ROOT)
            val squashed = lower.replace(Regex("[^a-z0-9]"), "")
            val words = lower.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet()
            banks.firstOrNull { bank ->
                bank.contains.any { it in squashed } || bank.words.any { it in words }
            }?.let { return it.name }
        }
        return null
    }

    /** Canonical form of a bank name typed by the user, so "stanbic" and "Stanbic IBTC" compare equal. */
    fun canonical(name: String): String = resolve(name) ?: name.trim()
}
