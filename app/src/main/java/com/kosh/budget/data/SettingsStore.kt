package com.kosh.budget.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    /** system, light, dark or black */
    val theme: String = "system",
    val accent: String = "purple",
    /** indian (₹1,23,456) or intl (₹123,456) */
    val numberFormat: String = "intl",
    /** Always show two decimals, like ₹1,205.00. */
    val showDecimals: Boolean = true,
    /** Offer earlier descriptions while typing a new entry. */
    val showSuggestions: Boolean = true,
    /** dd/MM/yyyy, MM/dd/yyyy, yyyy-MM-dd or d MMM yyyy */
    val dateFormat: String = "dd/MM/yyyy",
    /** Ask for a fingerprint (or the phone's own lock) when Kosh opens. */
    val fingerprintLock: Boolean = true,
    /** Ask for Kosh's own PIN when it opens. The PIN itself is kept encrypted, not here. */
    val pinLock: Boolean = false,
    /** Seconds in the background before Kosh locks again. 0 = every time. */
    val lockTimeoutSec: Int = 30,
    /** Hide Kosh from screenshots and the recent-apps screen. */
    val blockScreenshots: Boolean = false,
    /** Share of income to keep (invested + saved in bank), in percent. */
    val goalPercent: Int = 50,
    /** Salary received in the last days of a month counts for the next month. */
    val salaryNextMonth: Boolean = true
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
        salaryNextMonth = prefs.getBoolean("salaryNextMonth", true)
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
            .apply()
        _state.value = next
    }
}
