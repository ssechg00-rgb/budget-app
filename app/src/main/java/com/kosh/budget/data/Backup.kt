package com.kosh.budget.data

import org.json.JSONArray
import org.json.JSONObject

/** Whole-app backup as a JSON file the user saves to the phone or Google Drive. */
object Backup {
    data class Data(
        val accounts: List<Account>,
        val categories: List<Category>,
        val entries: List<Entry>,
        val budgets: List<Budget>,
        val settings: AppSettings?
    )

    fun toJson(
        accounts: List<Account>,
        categories: List<Category>,
        entries: List<Entry>,
        budgets: List<Budget>,
        settings: AppSettings
    ): String {
        val root = JSONObject()
        root.put("app", "Kosh")
        root.put("format", 1)
        root.put("exportedAt", System.currentTimeMillis())

        val a = JSONArray()
        for (x in accounts) {
            val o = JSONObject()
            o.put("id", x.id)
            o.put("name", x.name)
            o.put("type", x.type)
            o.put("openingBalance", x.openingBalance)
            o.put("openingDate", x.openingDate)
            o.put("archived", x.archived)
            o.put("sortOrder", x.sortOrder)
            a.put(o)
        }
        root.put("accounts", a)

        val c = JSONArray()
        for (x in categories) {
            val o = JSONObject()
            o.put("id", x.id)
            o.put("name", x.name)
            o.put("kind", x.kind)
            o.put("groupName", x.groupName)
            o.put("archived", x.archived)
            o.put("sortOrder", x.sortOrder)
            c.put(o)
        }
        root.put("categories", c)

        val e = JSONArray()
        for (x in entries) {
            val o = JSONObject()
            o.put("id", x.id)
            o.put("type", x.type)
            o.put("amount", x.amount)
            o.put("date", x.date)
            o.put("monthKey", x.monthKey)
            o.put("accountId", x.accountId)
            o.put("toAccountId", x.toAccountId ?: JSONObject.NULL)
            o.put("categoryId", x.categoryId ?: JSONObject.NULL)
            o.put("note", x.note)
            o.put("createdAt", x.createdAt)
            e.put(o)
        }
        root.put("entries", e)

        val b = JSONArray()
        for (x in budgets) {
            val o = JSONObject()
            o.put("monthKey", x.monthKey)
            o.put("categoryId", x.categoryId)
            o.put("amount", x.amount)
            b.put(o)
        }
        root.put("budgets", b)

        val s = JSONObject()
        s.put("theme", settings.theme)
        s.put("accent", settings.accent)
        s.put("numberFormat", settings.numberFormat)
        s.put("showDecimals", settings.showDecimals)
        s.put("showSuggestions", settings.showSuggestions)
        s.put("dateFormat", settings.dateFormat)
        s.put("goalPercent", settings.goalPercent)
        s.put("salaryNextMonth", settings.salaryNextMonth)
        root.put("settings", s)

        return root.toString(2)
    }

    fun fromJson(text: String): Data {
        val root = JSONObject(text)
        require(root.optString("app") == "Kosh") { "This file is not a Kosh backup." }

        val accounts = root.getJSONArray("accounts").objects().map { o ->
            Account(
                id = o.getLong("id"),
                name = o.getString("name"),
                type = o.getString("type"),
                openingBalance = o.optLong("openingBalance", 0L),
                openingDate = o.getLong("openingDate"),
                archived = o.optBoolean("archived", false),
                sortOrder = o.optInt("sortOrder", 0)
            )
        }
        val categories = root.getJSONArray("categories").objects().map { o ->
            Category(
                id = o.getLong("id"),
                name = o.getString("name"),
                kind = o.getString("kind"),
                groupName = o.optString("groupName", "Other"),
                archived = o.optBoolean("archived", false),
                sortOrder = o.optInt("sortOrder", 0)
            )
        }
        val entries = root.getJSONArray("entries").objects().map { o ->
            Entry(
                id = o.getLong("id"),
                type = o.getString("type"),
                amount = o.getLong("amount"),
                date = o.getLong("date"),
                monthKey = o.getInt("monthKey"),
                accountId = o.getLong("accountId"),
                toAccountId = o.longOrNull("toAccountId"),
                categoryId = o.longOrNull("categoryId"),
                note = o.optString("note", ""),
                createdAt = o.optLong("createdAt", 0L)
            )
        }
        val budgets = root.optJSONArray("budgets")?.objects()?.map { o ->
            Budget(monthKey = o.getInt("monthKey"), categoryId = o.getLong("categoryId"), amount = o.getLong("amount"))
        } ?: emptyList()
        val settings = root.optJSONObject("settings")?.let { s ->
            AppSettings(
                theme = s.optString("theme", "system"),
                accent = s.optString("accent", "purple"),
                numberFormat = s.optString("numberFormat", "intl"),
                showDecimals = s.optBoolean("showDecimals", true),
                showSuggestions = s.optBoolean("showSuggestions", true),
                dateFormat = s.optString("dateFormat", "dd/MM/yyyy"),
                goalPercent = s.optInt("goalPercent", 50),
                salaryNextMonth = s.optBoolean("salaryNextMonth", true)
            )
        }
        return Data(accounts, categories, entries, budgets, settings)
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

    private fun JSONObject.longOrNull(name: String): Long? =
        if (has(name) && !isNull(name)) getLong(name) else null
}
