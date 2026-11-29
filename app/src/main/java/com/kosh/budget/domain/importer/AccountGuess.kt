package com.kosh.budget.domain.importer

import com.kosh.budget.data.Account
import com.kosh.budget.data.AccountType

/** Guesses which account a statement belongs to from the words at the top of it. */
object AccountGuess {
    private val generic = setOf(
        "savings", "credit", "card", "account", "bank", "fixed", "deposits", "recurring", "demat",
        "mutual", "funds", "wallet", "cash", "upi", "lite", "pop", "and", "the"
    )
    private val cardWords = Regex("""(?i)credit\s*card|card\s*(no|number|statement)|total amount due|minimum amount due""")

    fun guess(text: String, accounts: List<Account>): Account? {
        val head = text.take(3000).lowercase()
        val isCard = cardWords.containsMatchIn(head)
        var best: Account? = null
        var bestScore = 0
        var tie = false
        for (a in accounts) {
            if (a.archived) continue
            val tokens = a.name.lowercase().split(Regex("""[^a-z]+""")).filter { it.length >= 3 && it !in generic }
            val matched = tokens.count { Regex("""\b${Regex.escape(it)}\b""").containsMatchIn(head) }
            if (matched == 0) continue
            val aligned = if (isCard) a.type == AccountType.CARD else (a.type == AccountType.BANK || a.type == AccountType.INVEST)
            val score = matched * 2 + if (aligned) 1 else 0
            if (score > bestScore) {
                bestScore = score
                best = a
                tie = false
            } else if (score == bestScore) {
                tie = true
            }
        }
        return if (tie) null else best
    }
}
