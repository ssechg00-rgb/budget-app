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

/** The account holder's name from the top of a statement ("Name  PADMA PARAG  Product Code ..."). */
object HolderName {
    private val re = Regex("""(?im)(?:^|\s)((?:customer\s+|account\s+holder\s+)?name)\s*[:\-]?\s+([A-Za-z][A-Za-z.]*(?:\s[A-Za-z.]+){0,3}?)(?=\s{2,}|\s+(?:product|branch|ifsc|phone|mobile|address|customer|cust|account|a/c|pan|cif|email|joint|nominee|date|statement|code|id)\b|\s*$)""")
    private val notPerson = Regex("""(?i)(branch|product|bank|scheme|nominee|joint|company|merchant|payee|beneficiary)\s*$""")

    /** A bare line such as "Mr. PADMA PARAG" near the top of a statement (SBI prints the name this way). */
    private val titled = Regex("""(?m)^[ \t]*(?:Mr|Mrs|Ms|Miss|Shri|Smt)\.?[ \t]+([A-Z][A-Za-z.]*(?:[ \t]+[A-Z][A-Za-z.]*){0,3})[ \t]*$""")

    fun find(text: String): String? {
        val head = text.take(2500)
        for (m in re.findAll(head)) {
            val before = head.substring(maxOf(0, m.range.first - 14), m.range.first + 1)
            if (notPerson.containsMatchIn(before.trimEnd())) continue
            val name = m.groupValues[2].trim()
            if (name.count { it.isLetter() } >= 4) return name
        }
        val lead = head.lineSequence().take(14).joinToString("\n")
        titled.find(lead)?.let { m ->
            val name = m.groupValues[1].trim().replace(Regex("""\s+"""), " ")
            if (name.count { it.isLetter() } >= 4) return name
        }
        return null
    }
}
