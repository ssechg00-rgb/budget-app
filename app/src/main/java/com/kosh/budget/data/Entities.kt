package com.kosh.budget.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object AccountType {
    const val BANK = "BANK"
    const val CASH = "CASH"
    const val WALLET = "WALLET"
    const val CARD = "CARD"
    const val INVEST = "INVEST"

    val all = listOf(BANK, CASH, WALLET, CARD, INVEST)

    fun label(type: String): String = when (type) {
        BANK -> "Bank account"
        CASH -> "Cash"
        WALLET -> "Wallet / UPI Lite"
        CARD -> "Credit card"
        INVEST -> "Investment"
        else -> type
    }
}

object EntryType {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
    const val TRANSFER = "TRANSFER"
}

object CategoryKind {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
}

@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    /** Balance on the opening date, in paise. For credit cards a negative value is the amount owed. */
    val openingBalance: Long = 0,
    /** LocalDate.toEpochDay() */
    val openingDate: Long,
    val archived: Boolean = false,
    val sortOrder: Int = 0
)

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: String,
    val groupName: String,
    val archived: Boolean = false,
    val sortOrder: Int = 0
)

@Entity(
    tableName = "entries",
    indices = [Index("date"), Index("monthKey"), Index("accountId"), Index("toAccountId"), Index("categoryId")]
)
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    /** Always positive, in paise. */
    val amount: Long,
    /** LocalDate.toEpochDay() */
    val date: Long,
    /** yyyymm of the month this entry counts towards. */
    val monthKey: Int,
    val accountId: Long,
    val toAccountId: Long? = null,
    val categoryId: Long? = null,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "budgets", primaryKeys = ["monthKey", "categoryId"])
data class Budget(
    val monthKey: Int,
    val categoryId: Long,
    val amount: Long
)
