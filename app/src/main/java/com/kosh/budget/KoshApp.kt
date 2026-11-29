package com.kosh.budget

import android.app.Application
import com.kosh.budget.data.AppDatabase
import com.kosh.budget.data.Repository
import com.kosh.budget.data.RulesStore
import com.kosh.budget.data.SecretStore
import com.kosh.budget.data.SettingsStore

class KoshApp : Application() {
    lateinit var repository: Repository
        private set
    lateinit var settings: SettingsStore
        private set
    lateinit var rules: RulesStore
        private set
    val secrets: SecretStore by lazy { SecretStore(this) }

    override fun onCreate() {
        super.onCreate()
        repository = Repository(AppDatabase.build(this))
        settings = SettingsStore(this)
        rules = RulesStore(this)
    }
}
