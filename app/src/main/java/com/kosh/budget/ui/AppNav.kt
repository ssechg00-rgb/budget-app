package com.kosh.budget.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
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
import com.kosh.budget.ui.components.PieGlyph
import com.kosh.budget.ui.entries.EntriesScreen
import com.kosh.budget.ui.entry.EntryEditScreen
import com.kosh.budget.ui.home.HomeScreen
import com.kosh.budget.ui.insights.InsightsScreen
import com.kosh.budget.ui.settings.CategoriesScreen
import com.kosh.budget.ui.settings.SettingsScreen
import com.kosh.budget.ui.theme.LocalPalette
import java.time.LocalDate

private class Tab(val route: String, val label: String, val icon: @Composable () -> Unit)

@Composable
fun KoshAppNav(app: KoshApp) {
    val vm: MainViewModel = viewModel(factory = MainViewModel.factory(app))
    val nav = rememberNavController()
    val p = LocalPalette.current
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route

    val tabs = listOf(
        Tab("home", "Home") { Icon(Icons.Filled.Home, contentDescription = null) },
        Tab("entries", "Entries") { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
        Tab("balances", "Balances") { Icon(Icons.Filled.AccountBox, contentDescription = null) },
        Tab("insights", "Insights") { PieGlyph() }
    )
    val onTab = tabs.any { it.route == route }

    Scaffold(
        containerColor = p.bg,
        bottomBar = {
            if (onTab) {
                NavigationBar(containerColor = p.surface, contentColor = p.text) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = tab.icon,
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = p.onAccent,
                                selectedTextColor = p.text,
                                indicatorColor = p.accent,
                                unselectedIconColor = p.muted,
                                unselectedTextColor = p.muted
                            )
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (route == "home" || route == "entries") {
                FloatingActionButton(
                    onClick = { nav.navigate("entry?id=0&type=${EntryType.EXPENSE}") },
                    containerColor = p.accent,
                    contentColor = p.onAccent
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add entry")
                }
            }
        }
    ) { padding ->
        NavHost(navController = nav, startDestination = "home", modifier = Modifier.padding(padding)) {
            composable("home") {
                HomeScreen(
                    vm,
                    onSettings = { nav.navigate("settings") },
                    onPlan = { m -> nav.navigate("budget/$m") }
                )
            }
            composable("entries") {
                EntriesScreen(vm, onOpen = { id -> nav.navigate("entry?id=$id&type=${EntryType.EXPENSE}") })
            }
            composable("balances") { BalancesScreen(vm) }
            composable("insights") { InsightsScreen(vm) }
            composable(
                route = "entry?id={id}&type={type}",
                arguments = listOf(
                    navArgument("id") {
                        type = NavType.LongType
                        defaultValue = 0L
                    },
                    navArgument("type") {
                        type = NavType.StringType
                        defaultValue = EntryType.EXPENSE
                    }
                )
            ) { entry ->
                EntryEditScreen(
                    vm,
                    entryId = entry.arguments?.getLong("id") ?: 0L,
                    initialType = entry.arguments?.getString("type") ?: EntryType.EXPENSE,
                    onDone = { nav.popBackStack() }
                )
            }
            composable(
                route = "budget/{month}",
                arguments = listOf(navArgument("month") { type = NavType.IntType })
            ) { entry ->
                BudgetScreen(
                    vm,
                    monthKey = entry.arguments?.getInt("month") ?: Stats.monthKey(LocalDate.now()),
                    onDone = { nav.popBackStack() }
                )
            }
            composable("settings") {
                SettingsScreen(vm, onBack = { nav.popBackStack() }, onCategories = { nav.navigate("categories") })
            }
            composable("categories") {
                CategoriesScreen(vm, onBack = { nav.popBackStack() })
            }
        }
    }
}
