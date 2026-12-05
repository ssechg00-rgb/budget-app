package com.kosh.budget.data

import java.time.LocalDate

object Seed {
    const val RECEIVED_FROM_OTHERS = "Cash received from other sources"
    const val OLD_RECEIVED_FROM_OTHERS = "Received from others"
    const val RECEIVED_FOR_EXPENDITURE = "Received for expenditure"
    const val INCOME_GROUP = "Income"
    const val OTHER_RECEIVED_GROUP = "Other money received"
    const val SET_ASIDE_GROUP = "Financial savings"
    /** The name this group had before it was called Financial savings, as in iSaveMoney. */
    const val OLD_SET_ASIDE_GROUP = "Investments & insurance"
    val COUNTED_INCOME = setOf("salary", "arrears", "allowances & claims", "dividend", "interest", "cashback & rewards")
    const val SPENT_FROM_RECEIVED = "Spent from money received"
    /** Booked inside an investment account when its value is updated; never part of income or spending. */
    const val INVEST_RETURNS = "Investment returns"
    /** A hidden category that carries a whole group's budget (e.g. "Group budget · Daily Living"). */
    const val GROUP_BUDGET_PREFIX = "Group budget · "
    const val INVEST_LOSS = "Investment loss"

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
            Triple(CategoryKind.INCOME, INCOME_GROUP, listOf("Salary", "Arrears", "Allowances & claims", "Dividend", "Interest", "Cashback & rewards")),
            Triple(
                CategoryKind.INCOME, OTHER_RECEIVED_GROUP,
                listOf(
                    "Profit from demat", "Rental income", "Refund", "Gift received", "Borrowed",
                    RECEIVED_FROM_OTHERS, RECEIVED_FOR_EXPENDITURE, INVEST_RETURNS, "Other income"
                )
            ),
            Triple(CategoryKind.EXPENSE, "Daily Living", listOf("Groceries", "Vegetables & fruits", "Milk", "Eating out", "Personal care")),
            Triple(CategoryKind.EXPENSE, "Home", listOf("Electricity", "Cooking gas", "Maid", "Repairs & upkeep", "Household items")),
            Triple(CategoryKind.EXPENSE, "Health Care", listOf("Medicines", "Doctor & tests", "Fitness")),
            Triple(CategoryKind.EXPENSE, "Dues & Subscriptions", listOf("Mobile & internet", "OTT & DTH", "Loan repayment & EMI", "Other dues")),
            Triple(CategoryKind.EXPENSE, SET_ASIDE_GROUP, listOf("Insurance premium", INVEST_LOSS)),
            Triple(CategoryKind.EXPENSE, "Transportation", listOf("Fuel", "Auto & taxi", "Train & bus", "Vehicle service")),
            Triple(CategoryKind.EXPENSE, "Miscellaneous", listOf("Shopping", "Gifts & donations", "Entertainment", SPENT_FROM_RECEIVED, "Other expenses"))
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
