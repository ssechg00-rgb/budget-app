package com.kosh.budget.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val theme: String = "system",
    val accent: String = "purple",
    val numberFormat: String = "intl",
    val showDecimals: Boolean = true,
    val showSuggestions: Boolean = true,
    val dateFormat: String = "dd/MM/yyyy",
    val fingerprintLock: Boolean = true,
    val pinLock: Boolean = false,
    val lockTimeoutSec: Int = 30,
    val blockScreenshots: Boolean = false,
    val goalPercent: Int = 50,
    val salaryNextMonth: Boolean = true,
    /** iSaveMoney's "Don't change the formula when I go over the total budgeted" for the Provisional balance. */
    val provisionalFixed: Boolean = false
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("kosh_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    private fun read(): AppSettings = AppSettings(
        theme = prefs.getString("theme", "system") ?: "system",
        accent = prefs.getString("accent", "purple") ?: "purple",
        numberFormat = prefs.getString("numberFormat", "intl") ?: "intl",
        showDecimals = prefs.getBoolean("showDecimals", true),
        showSuggestions = prefs.getBoolean("showSuggestions", true),
        dateFormat = prefs.getString("dateFormat", "dd/MM/yyyy") ?: "dd/MM/yyyy",
        fingerprintLock = prefs.getBoolean("fingerprintLock", true),
        pinLock = prefs.getBoolean("pinLock", false),
        lockTimeoutSec = prefs.getInt("lockTimeoutSec", 30),
        blockScreenshots = prefs.getBoolean("blockScreenshots", false),
        goalPercent = prefs.getInt("goalPercent", 50),
        salaryNextMonth = prefs.getBoolean("salaryNextMonth", true),
        provisionalFixed = prefs.getBoolean("provisionalFixed", false)
    )

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_state.value)
        prefs.edit()
            .putString("theme", next.theme)
            .putString("accent", next.accent)
            .putString("numberFormat", next.numberFormat)
            .putBoolean("showDecimals", next.showDecimals)
            .putBoolean("showSuggestions", next.showSuggestions)
            .putString("dateFormat", next.dateFormat)
            .putBoolean("fingerprintLock", next.fingerprintLock)
            .putBoolean("pinLock", next.pinLock)
            .putInt("lockTimeoutSec", next.lockTimeoutSec)
            .putBoolean("blockScreenshots", next.blockScreenshots)
            .putInt("goalPercent", next.goalPercent)
            .putBoolean("salaryNextMonth", next.salaryNextMonth)
            .putBoolean("provisionalFixed", next.provisionalFixed)
            .apply()
        _state.value = next
    }
}
