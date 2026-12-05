package com.kosh.budget.ui.report

import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.kosh.budget.domain.Money
import com.kosh.budget.domain.Reports
import com.kosh.budget.domain.Stats
import com.kosh.budget.ui.MainViewModel
import com.kosh.budget.ui.components.KoshTopBar
import com.kosh.budget.ui.components.MonthSwitcher
import com.kosh.budget.ui.components.TopBarBack
import com.kosh.budget.ui.components.TopBarTitle
import com.kosh.budget.ui.theme.LocalPalette
import java.time.LocalDate

/**
 * Reports: the month laid out like iSaveMoney's Monthly Budget PDF (incomes, expenses by group with budgets,
 * net saving, bank and investment balances), and the yearly view of investments, returns and net worth.
 * PDF saves or shares the page through Android's print screen ("Save as PDF").
 */
@Composable
fun ReportScreen(vm: MainViewModel, onBack: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val appSettings by vm.settings.collectAsState()
    val month by vm.month.collectAsState()
    val entries by vm.entries.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val categories by vm.categories.collectAsState()
    val budgets by vm.budgets.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val indian = appSettings.numberFormat == "indian"
    val today = LocalDate.now()

    val html = remember(tab, month, entries, accounts, categories, budgets, indian, appSettings.provisionalFixed) {
        val fmt: (Long) -> String = { Money.format(it, indian) }
        if (tab == 0) {
            Reports.monthlyHtml(Reports.monthly(month, entries, accounts, categories, budgets, today, appSettings.provisionalFixed), fmt)
        } else {
            Reports.yearlyHtml(Reports.yearly(entries, accounts, today), Reports.netWorth(entries, accounts, today), fmt)
        }
    }
    val web = remember { arrayOfNulls<WebView>(1) }
    val jobName = if (tab == 0) "Kosh " + Stats.label(month) else "Kosh yearly report"

    Column(Modifier.fillMaxSize().background(p.bg)) {
        KoshTopBar(
            navigation = { TopBarBack(onBack) },
            title = { TopBarTitle("Reports") },
            actions = {
                TextButton(onClick = {
                    val w = web[0]
                    if (w != null) savePdf(context, w, jobName)
                }) { Text("SAVE PDF", color = p.onAccent, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
            }
        )
        Row(Modifier.fillMaxWidth().background(p.header)) {
            listOf("MONTHLY", "YEARLY").forEachIndexed { i, label ->
                Column(
                    Modifier.weight(1f).clickable { tab = i }.padding(top = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        label, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = if (tab == i) p.onAccent else p.onAccent.copy(alpha = 0.6f)
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(3.dp).background(if (tab == i) p.onAccent else Color.Transparent))
                }
            }
        }
        if (tab == 0) {
            Box(Modifier.padding(horizontal = 8.dp)) {
                MonthSwitcher(month, onPrev = { vm.shiftMonth(-1) }, onNext = { vm.shiftMonth(1) })
            }
        }
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth().navigationBarsPadding(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    web[0] = this
                }
            },
            update = { w ->
                if (w.tag != html) {
                    w.tag = html
                    w.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                }
            }
        )
    }
}

private fun savePdf(context: Context, web: WebView, name: String) {
    try {
        val pm = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
        val attrs = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()
        pm.print(name, web.createPrintDocumentAdapter(name), attrs)
    } catch (e: Exception) {
        Toast.makeText(context, "Could not open the PDF screen: ${e.message}", Toast.LENGTH_LONG).show()
    }
}
