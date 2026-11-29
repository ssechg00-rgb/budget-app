package com.kosh.budget.data

import java.time.LocalDate

/** Starting accounts and categories, created once on first launch. All can be renamed or hidden. */
object Seed {
    /** Money sent to you by another person (UPI, NEFT, IMPS), a family member say. Counts in Net Disposable Income. */
    const val RECEIVED_FROM_OTHERS = "Cash received from other sources"
    /** The name this category had in v0.2.6. */
    const val OLD_RECEIVED_FROM_OTHERS = "Received from others"

    fun accounts(today: LocalDate): List<Account> {
        val start = today.withDayOfMonth(1).toEpochDay()
        val items = listOf(
            "SBI Savings" to AccountType.BANK,
            "Canara Savings" to AccountType.BANK,
            "Wallet Cash" to AccountType.CASH,
            "UPI Lite" to AccountType.WALLET,
            "Yes PoP Credit Card" to AccountType.CARD,
            "SBI Credit Card" to AccountType.CARD,
            "Roar Credit Card" to AccountType.CARD,
            "RBL Credit Card" to AccountType.CARD,
            "PPF" to AccountType.INVEST,
            "Fixed Deposits" to AccountType.INVEST,
            "Recurring Deposits" to AccountType.INVEST,
            "Demat & Mutual Funds" to AccountType.INVEST,
            "NPS" to AccountType.INVEST,
            "Bonds" to AccountType.INVEST
        )
        return items.mapIndexed { i, (name, type) ->
            Account(name = name, type = type, openingBalance = 0, openingDate = start, sortOrder = i)
        }
    }

    fun categories(): List<Category> {
        val groups = listOf(
            Triple(
                CategoryKind.INCOME, "Income",
                listOf(
                    "Salary", "Borrowed", "Dividend", "Profit from demat", "Rental income", "Interest",
                    "Arrears", "Allowances & claims", "Cashback & rewards", "Refund", "Gift received", RECEIVED_FROM_OTHERS, "Other income"
                )
            ),
            Triple(CategoryKind.EXPENSE, "Daily Living", listOf("Groceries", "Vegetables & fruits", "Milk", "Eating out", "Personal care")),
            Triple(CategoryKind.EXPENSE, "Home", listOf("Electricity", "Cooking gas", "Maid", "Repairs & upkeep", "Household items")),
            Triple(CategoryKind.EXPENSE, "Health Care", listOf("Medicines", "Doctor & tests", "Fitness")),
            Triple(CategoryKind.EXPENSE, "Dues & Subscriptions", listOf("Mobile & internet", "OTT & DTH", "Insurance premium", "Loan repayment & EMI", "Other dues")),
            Triple(CategoryKind.EXPENSE, "Transportation", listOf("Fuel", "Auto & taxi", "Train & bus", "Vehicle service")),
            Triple(CategoryKind.EXPENSE, "Miscellaneous", listOf("Shopping", "Gifts & donations", "Entertainment", "Other expenses"))
        )
        val list = ArrayList<Category>()
        var order = 0
        for ((kind, group, names) in groups) {
            for (name in names) {
                list.add(Category(name = name, kind = kind, groupName = group, sortOrder = order))
                order++
            }
        }
        return list
    }
}
