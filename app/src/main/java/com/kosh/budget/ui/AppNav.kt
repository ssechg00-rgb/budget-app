package com.kosh.budget.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kosh.budget.KoshApp
import com.kosh.budget.data.EntryType
import com.kosh.budget.domain.Stats
import com.kosh.budget.ui.balances.BalancesScreen
import com.kosh.budget.ui.budget.BudgetScreen
import com.kosh.budget.ui.components.KoshTopBar
import com.kosh.budget.ui.components.PieGlyph
import com.kosh.budget.ui.components.TopBarBack
import com.kosh.budget.ui.components.TopBarMenu
import com.kosh.budget.ui.components.TopBarTitle
import com.kosh.budget.ui.detail.DetailScreen
import com.kosh.budget.ui.entries.EntriesScreen
import com.kosh.budget.ui.entry.EntryEditScreen
import com.kosh.budget.ui.home.HomeScreen
import com.kosh.budget.ui.importer.BankBrowserScreen
import com.kosh.budget.ui.importer.ImportHubScreen
import com.kosh.budget.ui.importer.ImportReviewScreen
import com.kosh.budget.ui.importer.PasswordsScreen
import com.kosh.budget.ui.insights.InsightsScreen
import com.kosh.budget.ui.settings.CategoriesScreen
import com.kosh.budget.ui.settings.SettingsScreen
import com.kosh.budget.ui.report.ReportScreen
import com.kosh.budget.ui.theme.LocalPalette
import kotlinx.coroutines.launch
import java.time.LocalDate

private val tabRoutes = listOf("home", "insights", "balances")

@Composable
fun KoshAppNav(app: KoshApp, vm: MainViewModel) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val onTab = route in tabRoutes
    val snack = remember { SnackbarHostState() }
    val pending by vm.pendingFile.collectAsState()
    val month by vm.month.collectAsState()
    val entries by vm.entries.collectAsState()
    var moreOpen by remember { mutableStateOf(false) }
    var monthsOpen by remember { mutableStateOf(false) }
    var confirmDeleteBudget by remember { mutableStateOf(false) }

    fun go(r: String) {
        nav.navigate(r) { launchSingleTop = true }
    }

    fun tab(r: String) {
        nav.navigate(r) {
            popUpTo("home") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun fromDrawer(action: () -> Unit) {
        scope.launch { drawer.close() }
        action()
    }

    LaunchedEffect(pending) {
        if (pending != null && nav.currentDestination?.route != "import/review") {
            nav.navigate("import/review") { launchSingleTop = true }
        }
    }
    LaunchedEffect(Unit) {
        vm.deleted.collect { e ->
            val r = snack.showSnackbar("Entry deleted", actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) vm.restoreEntry(e)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = onTab || drawer.isOpen,
        drawerContent = {
            DrawerSheet(
                month = month,
                onPlan = { fromDrawer { go("budget/$month") } },
                onMonth = { key ->
                    fromDrawer {
                        vm.setMonth(key)
                        tab("home")
                    }
                },
                onAllMonths = { scope.launch { drawer.close() }; monthsOpen = true },
                onEntries = { fromDrawer { go("entries") } },
                onCategories = { fromDrawer { go("categories") } },
                onAccounts = { fromDrawer { tab("balances") } },
                onImport = { fromDrawer { go("import") } },
                onPasswords = { fromDrawer { go("passwords") } },
                onInsight = { fromDrawer { tab("insights") } },
                onReports = { fromDrawer { go("reports") } },
                onTools = { fromDrawer { go("settings/0") } },
                onSettings = { fromDrawer { go("settings/1") } }
            )
        }
    ) {
        Box(Modifier.fillMaxSize().background(p.bg)) {
            Column(Modifier.fillMaxSize()) {
                NavHost(navController = nav, startDestination = "home", modifier = Modifier.weight(1f)) {
                    composable("home") {
                        HomeScreen(
                            vm,
                            onMenu = { scope.launch { drawer.open() } },
                            onSearch = { go("entries") },
                            onAdd = { type, cat -> go("entry?id=0&type=$type&cat=$cat") },
                            onOpenDetail = { kind, key -> go("detail/$kind/${Uri.encode(key)}") },
                            onOpenAccounts = { go("balances") }
                        )
                    }
                    composable("insights") {
                        Framed("Insight", onMenu = { scope.launch { drawer.open() } }, bottomInset = false) { InsightsScreen(vm) }
                    }
                    composable("balances") {
                        Framed("Financial Accounts", onMenu = { scope.launch { drawer.open() } }, bottomInset = false) { BalancesScreen(vm) }
                    }
                    composable("entries") {
                        Framed("My Transactions", onBack = { nav.popBackStack() }) {
                            EntriesScreen(vm, onOpen = { id -> go("entry?id=$id&type=${EntryType.EXPENSE}") })
                        }
                    }
                    composable(
                        route = "entry?id={id}&type={type}&cat={cat}",
                        arguments = listOf(
                            navArgument("id") { type = NavType.LongType; defaultValue = 0L },
                            navArgument("type") { type = NavType.StringType; defaultValue = EntryType.EXPENSE },
                            navArgument("cat") { type = NavType.LongType; defaultValue = 0L }
                        )
                    ) { entry ->
                        EntryEditScreen(
                            vm,
                            entryId = entry.arguments?.getLong("id") ?: 0L,
                            initialType = entry.arguments?.getString("type") ?: EntryType.EXPENSE,
                            initialCategory = entry.arguments?.getLong("cat") ?: 0L,
                            onDone = { nav.popBackStack() }
                        )
                    }
                    composable(
                        route = "detail/{kind}/{key}",
                        arguments = listOf(
                            navArgument("kind") { type = NavType.StringType },
                            navArgument("key") { type = NavType.StringType }
                        )
                    ) { entry ->
                        val raw = entry.arguments?.getString("key") ?: ""
                        DetailScreen(
                            vm,
                            kind = entry.arguments?.getString("kind") ?: "cat",
                            key = if (raw.contains('%')) Uri.decode(raw) else raw,
                            onBack = { nav.popBackStack() },
                            onAdd = { cat -> go("entry?id=0&type=${EntryType.EXPENSE}&cat=$cat") },
                            onOpenEntry = { id -> go("entry?id=$id&type=${EntryType.EXPENSE}") }
                        )
                    }
                    composable(
                        route = "budget/{month}",
                        arguments = listOf(navArgument("month") { type = NavType.IntType })
                    ) { entry ->
                        val m = entry.arguments?.getInt("month") ?: Stats.monthKey(LocalDate.now())
                        Framed("Budget · " + Stats.titleLabel(m), onBack = { nav.popBackStack() }) {
                            BudgetScreen(vm, monthKey = m, onDone = { nav.popBackStack() })
                        }
                    }
                    composable(
                        route = "settings/{tab}",
                        arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })
                    ) { entry ->
                        SettingsScreen(
                            app, vm,
                            onBack = { nav.popBackStack() },
                            onCategories = { go("categories") },
                            onImport = { go("import") },
                            onPasswords = { go("passwords") },
                            onReports = { go("reports") },
                            startOnSettings = (entry.arguments?.getInt("tab") ?: 0) == 1
                        )
                    }
                    composable("categories") {
                        Framed("Categories", onBack = { nav.popBackStack() }) { CategoriesScreen(vm, onBack = { nav.popBackStack() }) }
                    }
                    composable("import") {
                        ImportHubScreen(vm, onBack = { nav.popBackStack() }, onBank = { go("bank") }, onPasswords = { go("passwords") })
                    }
                    composable("import/review") {
                        val file by vm.pendingFile.collectAsState()
                        val f = file
                        if (f != null) {
                            ImportReviewScreen(app, f, onClose = {
                                vm.clearPending()
                                nav.popBackStack()
                            })
                        } else {
                            Box(Modifier.fillMaxSize().background(p.bg))
                        }
                    }
                    composable("bank") {
                        BankBrowserScreen(onBack = { nav.popBackStack() }, onFile = { vm.offerFile(it) })
                    }
                    composable("passwords") {
                        PasswordsScreen(app, vm, onBack = { nav.popBackStack() })
                    }
                    composable("reports") {
                        ReportScreen(vm, onBack = { nav.popBackStack() })
                    }
                }
                if (onTab) {
                    BottomBar(
                        route = route,
                        onHome = { tab("home") },
                        onInsight = { tab("insights") },
                        onAccounts = { tab("balances") },
                        onMore = { moreOpen = true }
                    )
                }
            }
            if (onTab) {
                Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 32.dp)) {
                    Box(
                        Modifier.size(58.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(p.fab)
                            .clickable { go("entry?id=0&type=${EntryType.EXPENSE}&cat=0") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Add entry", tint = Color(0xFF3B2A00), modifier = Modifier.size(34.dp))
                    }
                }
            }
            SnackbarHost(
                snack,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (onTab) 100.dp else 16.dp)
            )
        }
    }

    if (moreOpen) {
        MoreDialog(
            onDismiss = { moreOpen = false },
            onClone = {
                moreOpen = false
                vm.cloneBudget(month) { n ->
                    Toast.makeText(
                        context,
                        if (n == 0) "There is no budget for ${Stats.titleLabel(month)} to copy."
                        else "Budget copied to ${Stats.titleLabel(Stats.shift(month, 1))}.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            onBudget = { moreOpen = false; go("budget/$month") },
            onExport = { moreOpen = false; go("settings/0") },
            onImport = { moreOpen = false; go("import") },
            onDayBook = { moreOpen = false; go("entries") },
            onDelete = { moreOpen = false; confirmDeleteBudget = true }
        )
    }
    if (confirmDeleteBudget) {
        AlertDialog(
            onDismissRequest = { confirmDeleteBudget = false },
            containerColor = p.surface,
            title = { Text("Delete budget?", color = p.text) },
            text = { Text("The planned amounts for ${Stats.titleLabel(month)} will be removed. Your entries stay.", color = p.muted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteBudget = false
                    vm.deleteBudget(month)
                }) { Text("Delete", color = p.danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteBudget = false }) { Text("Cancel", color = p.muted) } }
        )
    }
    if (monthsOpen) {
        val now = Stats.monthKey(LocalDate.now())
        val oldest = entries.minOfOrNull { it.monthKey } ?: Stats.shift(now, -11)
        val keys = generateSequence(Stats.shift(now, 2)) { k -> if (k > oldest) Stats.shift(k, -1) else null }.toList()
        AlertDialog(
            onDismissRequest = { monthsOpen = false },
            containerColor = p.surface,
            title = { Text("All my months", color = p.text) },
            text = {
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(keys) { key ->
                        Text(
                            Stats.titleLabel(key), fontSize = 16.sp,
                            color = if (key == month) p.accent else p.text,
                            fontWeight = if (key == month) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.fillMaxWidth().clickable {
                                vm.setMonth(key)
                                monthsOpen = false
                                tab("home")
                            }.padding(vertical = 12.dp)
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { monthsOpen = false }) { Text("Close", color = p.accent) } }
        )
    }
}

@Composable
private fun Framed(
    title: String,
    onMenu: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    bottomInset: Boolean = true,
    content: @Composable () -> Unit
) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().background(p.bg)) {
        KoshTopBar(
            navigation = {
                if (onMenu != null) TopBarMenu(onMenu) else if (onBack != null) TopBarBack(onBack)
            },
            title = { TopBarTitle(title) }
        )
        Box(Modifier.weight(1f).let { if (bottomInset) it.navigationBarsPadding() else it }) { content() }
    }
}

@Composable
private fun BottomBar(route: String?, onHome: () -> Unit, onInsight: () -> Unit, onAccounts: () -> Unit, onMore: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().background(p.surface).navigationBarsPadding().height(60.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BarItem("Home", route == "home", onHome, Modifier.weight(1f)) { c -> Icon(Icons.Filled.Home, null, tint = c) }
        BarItem("Insight", route == "insights", onInsight, Modifier.weight(1f)) { c ->
            CompositionLocalProvider(LocalContentColor provides c) { PieGlyph() }
        }
        Spacer(Modifier.weight(1f))
        BarItem("Accounts", route == "balances", onAccounts, Modifier.weight(1f)) { c -> Icon(Icons.Filled.AccountBox, null, tint = c) }
        BarItem("More", false, onMore, Modifier.weight(1f)) { c -> DotsGlyph(c) }
    }
}

@Composable
private fun BarItem(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier, icon: @Composable (Color) -> Unit) {
    val p = LocalPalette.current
    val color = if (selected) p.accent else p.muted
    Column(
        modifier.fillMaxHeight().clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        icon(color)
        Text(label, fontSize = 11.sp, color = color, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun DotsGlyph(color: Color) {
    Canvas(Modifier.size(24.dp)) {
        val r = 2.2.dp.toPx()
        for (i in 0..2) drawCircle(color, r, Offset(size.width / 2f, size.height * (0.2f + 0.3f * i)))
    }
}

@Composable
private fun MoreDialog(
    onDismiss: () -> Unit,
    onClone: () -> Unit,
    onBudget: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onDayBook: () -> Unit,
    onDelete: () -> Unit
) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = null,
        text = {
            Column {
                MoreRow("Clone budget to next month", onClone)
                MoreRow("Budget settings", onBudget)
                MoreRow("Export", onExport)
                MoreRow("Import statement", onImport)
                MoreRow("View day book", onDayBook)
                MoreRow("Delete this month's budget", onDelete, p.danger)
            }
        },
        confirmButton = {}
    )
}

@Composable
private fun MoreRow(label: String, onClick: () -> Unit, color: Color = Color.Unspecified) {
    val p = LocalPalette.current
    Text(
        label, fontSize = 17.sp, color = if (color == Color.Unspecified) p.text else color,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp)
    )
}

@Composable
private fun DrawerSheet(
    month: Int,
    onPlan: () -> Unit,
    onMonth: (Int) -> Unit,
    onAllMonths: () -> Unit,
    onEntries: () -> Unit,
    onCategories: () -> Unit,
    onAccounts: () -> Unit,
    onImport: () -> Unit,
    onPasswords: () -> Unit,
    onInsight: () -> Unit,
    onReports: () -> Unit,
    onTools: () -> Unit,
    onSettings: () -> Unit
) {
    val p = LocalPalette.current
    val now = Stats.monthKey(LocalDate.now())
    ModalDrawerSheet(drawerContainerColor = p.bg, drawerContentColor = p.text) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Column(Modifier.fillMaxWidth().background(p.headerStatus).statusBarsPadding()) {
                Column(Modifier.fillMaxWidth().background(p.header).padding(horizontal = 20.dp, vertical = 18.dp)) {
                    Text("Kosh", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = p.onAccent)
                    Text("Your personal budget", fontSize = 13.sp, color = p.onAccent.copy(alpha = 0.8f))
                }
            }
            Box(Modifier.padding(16.dp)) {
                Button(
                    onClick = onPlan,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.income, contentColor = Color(0xFF0F2A0C))
                ) { Text("Plan budget for ${Stats.titleLabel(month)}", fontWeight = FontWeight.Bold) }
            }
            DrawerLabel("Recent months")
            for (i in 0..2) {
                val key = Stats.shift(now, -i)
                DrawerItem(Stats.titleLabel(key), selected = key == month) { onMonth(key) }
            }
            DrawerItem("All my months", onClick = onAllMonths)
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = p.line)
            DrawerItem("My Transactions", onClick = onEntries)
            DrawerItem("Categories", onClick = onCategories)
            DrawerItem("Financial Accounts", onClick = onAccounts)
            DrawerItem("Analytics", onClick = onInsight)
            DrawerItem("Reports (monthly, yearly, PDF)", onClick = onReports)
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = p.line)
            DrawerItem("Import statement", onClick = onImport)
            DrawerItem("Statement passwords", onClick = onPasswords)
            DrawerItem("Tools & Preferences", onClick = onTools)
            DrawerItem("Settings", onClick = onSettings)
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun DrawerLabel(text: String) {
    Text(
        text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = LocalPalette.current.faint,
        modifier = Modifier.padding(start = 20.dp, top = 6.dp, bottom = 2.dp)
    )
}

@Composable
private fun DrawerItem(label: String, selected: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Text(
        label, fontSize = 16.sp,
        color = if (selected) p.accent else p.text,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp)
    )
}
