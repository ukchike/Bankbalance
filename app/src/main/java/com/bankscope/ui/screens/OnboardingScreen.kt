package com.bankscope.ui.screens

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import com.bankscope.ui.theme.ControlShape
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bankscope.R
import kotlinx.coroutines.launch

private class Page(val title: String, val body: String, val points: List<String>)

private val pages = listOf(
    Page(
        "All your balances, one place",
        "BankBalance shows the latest balance of every bank account you have, with the time your bank reported it.",
        listOf("Accounts are found for you", "Totals kept separate per currency", "Home-screen widgets")
    ),
    Page(
        "Reads your bank SMS",
        "Banks send a balance with every alert. BankBalance reads only those alerts and updates the right account straight away.",
        listOf("Other messages are ignored", "Optional: banking-app notifications too", "Correct any balance by hand")
    ),
    Page(
        "Private by design",
        "There is no login, no bank password and no cloud. Everything stays on this phone, encrypted.",
        listOf("Encrypted database", "Optional app lock (fingerprint or PIN)", "Screenshots blocked")
    )
)

/**
 * First-run walkthrough. The last page asks for SMS access (with the reason already explained)
 * and offers to turn on the app lock.
 */
@Composable
fun OnboardingScreen(appLockAvailable: Boolean, onAllowSms: (enableLock: Boolean) -> Unit, onSkip: () -> Unit) {
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    var enableLock by remember { mutableStateOf(appLockAvailable) }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onSkip) { Text("Skip") }
        }
        HorizontalPager(pager, Modifier.weight(1f)) { index ->
            val page = pages[index]
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(96.dp))
                Spacer(Modifier.height(28.dp))
                Text(page.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(page.body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(20.dp))
                page.points.forEach {
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (index == pages.lastIndex && appLockAvailable) {
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Turn on app lock", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(end = 12.dp))
                        Switch(checked = enableLock, onCheckedChange = { enableLock = it })
                    }
                }
            }
        }
        Row(
            Modifier.padding(vertical = 16.dp).semantics { contentDescription = "Page ${pager.currentPage + 1} of ${pages.size}" },
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            repeat(pages.size) { i ->
                Box(
                    Modifier.size(if (i == pager.currentPage) 10.dp else 8.dp).background(
                        if (i == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        CircleShape
                    )
                )
            }
        }
        val last = pager.currentPage == pages.lastIndex
        Button(
            onClick = { if (last) onAllowSms(enableLock) else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
            shape = ControlShape,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) { Text(if (last) "Allow SMS access" else "Continue") }
    }
}

@Composable
fun LockScreen(onUnlock: () -> Unit, error: String?) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(80.dp))
        Spacer(Modifier.height(20.dp))
        Text("BankBalance is locked", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("Unlock to see your balances.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = onUnlock, shape = ControlShape, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Unlock") }
    }
}
