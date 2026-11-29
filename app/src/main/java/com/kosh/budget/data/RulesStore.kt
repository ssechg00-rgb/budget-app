package com.kosh.budget.data

import android.content.Context
import org.json.JSONObject

/**
 * What Kosh has learned from the user's corrections during statement import:
 * a word from the description -> "c:<categoryId>", "x:<accountId>" (transfer) or "s" (skip).
 */
class RulesStore(context: Context) {
    private val prefs = context.getSharedPreferences("kosh_rules", Context.MODE_PRIVATE)

    fun all(): Map<String, String> {
        val text = prefs.getString("rules", null) ?: return emptyMap()
        return try {
            val o = JSONObject(text)
            val out = LinkedHashMap<String, String>()
            for (k in o.keys()) out[k] = o.getString(k)
            out
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun putAll(newRules: Map<String, String>) {
        if (newRules.isEmpty()) return
        val merged = LinkedHashMap(all())
        merged.putAll(newRules)
        val o = JSONObject()
        for ((k, v) in merged) o.put(k, v)
        prefs.edit().putString("rules", o.toString()).apply()
    }

    fun clear() {
        prefs.edit().remove("rules").apply()
    }
}
