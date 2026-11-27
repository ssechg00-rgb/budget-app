package com.kosh.budget.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    /** system, light, dark or black */
    val theme: String = "system",
    val accent: String = "periwinkle",
    /** indian (₹1,23,456) or intl (₹123,456) */
    val numberFormat: String = "indian",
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
        accent = prefs.getString("accent", "periwinkle") ?: "periwinkle",
        numberFormat = prefs.getString("numberFormat", "indian") ?: "indian",
        goalPercent = prefs.getInt("goalPercent", 50),
        salaryNextMonth = prefs.getBoolean("salaryNextMonth", true)
    )

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_state.value)
        prefs.edit()
            .putString("theme", next.theme)
            .putString("accent", next.accent)
            .putString("numberFormat", next.numberFormat)
            .putInt("goalPercent", next.goalPercent)
            .putBoolean("salaryNextMonth", next.salaryNextMonth)
            .apply()
        _state.value = next
    }
}
