package com.kosh.budget.domain.importer

import com.kosh.budget.data.Account
import com.kosh.budget.data.AccountType
import com.kosh.budget.data.Category
import com.kosh.budget.data.CategoryKind
import com.kosh.budget.data.EntryType

/** Files the lines of an iSaveMoney report into Kosh: the account named on each line and a category in the same group. */
object ReportMapper {
    const val BALANCE = "BALANCE"

    private val generic = setOf("account", "savings", "bank", "a", "c", "ac", "the", "my")

    private fun words(s: String): List<String> =
        s.lowercase().replace("&", " ").split(Regex("""[^a-z0-9]+""")).filter { it.isNotEmpty() }

    /** "CANARA Savings account" -> Canara Savings; "Wallet Cash" -> Wallet Cash. Null when nothing fits. */
    fun account(hint: String?, description: String, accounts: List<Account>): Account? {
        val usable = accounts.filter { !it.archived }
        val text = hint ?: ""
        if (text.isNotBlank()) {
            val hw = words(text).toSet()
            var best: Account? = null
            var bestScore = 0
            for (a in usable) {
                val aw = words(a.name)
                val strong = aw.count { it !in generic && it in hw }
                if (strong == 0) continue
                val score = strong * 10 + aw.count { it in hw } - if (a.type == AccountType.CARD && "card" !in hw) 5 else 0
                if (score > bestScore) { bestScore = score; best = a }
            }
            if (best != null) return best
        }
        val d = description.lowercase()
        return when {
            d.contains("upi lite") || d.contains("lite balance") -> usable.firstOrNull { it.name.contains("lite", true) } ?: usable.firstOrNull { it.type == AccountType.WALLET }
            d.contains("wallet") || d.contains("cash in hand") -> usable.firstOrNull { it.type == AccountType.CASH }
            Regex("""\bcan(ara)?\b""").containsMatchIn(d) -> usable.firstOrNull { it.type == AccountType.BANK && it.name.contains("canara", true) }
            Regex("""\bsbi\b""").containsMatchIn(d) -> usable.firstOrNull { it.type == AccountType.BANK && it.name.contains("sbi", true) }
            else -> null
        }
    }

    private fun norm(s: String): String = words(s.replace("and", " ")).joinToString(" ")

    private val investWords = listOf(
        Regex("""(?i)\brd\b|recurring""") to "recurring",
        Regex("""(?i)\bfd\b|fixed deposit""") to "fixed",
        Regex("""(?i)\bppf\b""") to "ppf",
        Regex("""(?i)\bnps\b|\bapy\b|pension""") to "nps",
        Regex("""(?i)\bsip\b|mutual|demat|zerodha|groww|stock|share""") to "demat",
        Regex("""(?i)\bbond|sgb|ncd""") to "bond"
    )

    private val hints = listOf(
        Regex("""(?i)\b(tea|chai|coffee|snacks?|canteen|samosa|lunch|dinner|breakfast|restaurant|hotel|swiggy|zomato)\b""") to "eating out",
        Regex("""(?i)\b(eggs?|paneer|bread|biscuits?|atta|rice|dal|oil|grocery|groceries|ration)\b""") to "groceries",
        Regex("""(?i)\b(sabji|sabzi|vegetables?|fruits?|banana|apple|onion|potato|tomato)\b""") to "vegetables",
        Regex("""(?i)\b(milk|curd|dahi)\b""") to "milk",
        Regex("""(?i)\b(toto|auto|rickshaw|cab|taxi|ola|uber|rapido)\b""") to "auto",
        Regex("""(?i)\b(train|bus|irctc|railway)\b""") to "train",
        Regex("""(?i)\b(petrol|diesel|fuel)\b""") to "fuel",
        Regex("""(?i)\b(gym|yoga)\b""") to "fitness",
        Regex("""(?i)\b(medicines?|pharmacy|tablets?)\b""") to "medicines",
        Regex("""(?i)\b(doctor|clinic|tests?|lab)\b""") to "doctor",
        Regex("""(?i)\b(electric|electricity|bijli)\b""") to "electricity",
        Regex("""(?i)\b(lpg|cylinder|indane|cooking gas)\b""") to "gas",
        Regex("""(?i)\b(recharge|mobile|internet|jio|airtel|broadband|wifi)\b""") to "mobile",
        Regex("""(?i)\b(netflix|hotstar|prime|ott|dth)\b""") to "ott",
        Regex("""(?i)\b(emi|loan)\b""") to "loan",
        Regex("""(?i)\b(maid|cook)\b""") to "maid",
        Regex("""(?i)\b(repairs?|plumber|electrician|carpenter|paint)\b""") to "repairs"
    )

    /** Marks a suggestion whose category must be created first: "NEW:<group>|<name>". */
    const val NEW = "NEW:"

    /** The suggestion for one report line, and the account it belongs to (null = the account chosen on screen). */
    fun suggest(
        t: ParsedTxn,
        fallback: Account,
        accounts: List<Account>,
        categories: List<Category>,
        rules: Map<String, String>,
        holder: String?
    ): Pair<Account?, Suggestion> {
        val acc = account(t.accountHint, t.description, accounts)
        if (t.isBalance) {
            return acc to Suggestion(BALANCE, null, null, acc != null, "Balance at the start of the month", acc == null)
        }
        val own = acc ?: fallback
        val active = categories.filter { !it.archived }
        val base = Categoriser.suggest(t, own, accounts, categories, rules, holder)
        val group = t.groupHint?.let { norm(it) }
        val kind = if (t.isDebit) CategoryKind.EXPENSE else CategoryKind.INCOME

        // Money moved to an investment or a card stays a transfer.
        if (base.kind == EntryType.TRANSFER && base.counterAccountId != null) {
            val to = accounts.firstOrNull { it.id == base.counterAccountId }
            val named = to != null && words(to.name).any { it !in setOf("credit", "card") && it in words(t.description) }
            if (to != null && (to.type == AccountType.INVEST || (to.type == AccountType.CARD && named))) return acc to base
        }
        if (t.isDebit && group != null && (group.contains("saving") || group.contains("invest"))) {
            val key = investWords.firstOrNull { it.first.containsMatchIn(t.description) }?.second
            val target = if (key == null) null else accounts.firstOrNull { it.type == AccountType.INVEST && !it.archived && it.name.contains(key, true) }
            if (target != null) {
                return acc to Suggestion(EntryType.TRANSFER, null, target.id, true, "Saved into ${target.name}")
            }
            val ins = active.firstOrNull { it.kind == kind && it.name.contains("insurance", true) }
            if (ins != null && Regex("""(?i)insurance|premium|\blic\b""").containsMatchIn(t.description)) {
                return acc to Suggestion(EntryType.EXPENSE, ins.id, null, true, "Insurance")
            }
        }
        if (group != null) {
            // Same name as a Kosh category (e.g. "Cash received from other sources").
            active.firstOrNull { it.kind == kind && norm(it.name) == group }?.let {
                return acc to Suggestion(if (t.isDebit) EntryType.EXPENSE else EntryType.INCOME, it.id, null, true, "As filed in iSaveMoney")
            }
            val type = if (t.isDebit) EntryType.EXPENSE else EntryType.INCOME
            val inGroup = active.filter { it.kind == kind && norm(it.groupName) == group }
            val hint = hints.firstOrNull { it.first.containsMatchIn(t.description) }?.second
            val pick = inGroup.firstOrNull { it.id == base.categoryId }
                ?: hint?.let { h -> inGroup.firstOrNull { it.name.contains(h, true) } }
                ?: inGroup.firstOrNull { c -> words(c.name).any { w -> w.length >= 3 && w in words(t.description) } }
                ?: inGroup.firstOrNull { it.name.startsWith("Other", true) }
            if (pick != null) return acc to Suggestion(type, pick.id, null, true, "In ${pick.groupName}")
            // Keep iSaveMoney's grouping: a catch-all in the same group, made on import.
            val groupName = inGroup.firstOrNull()?.groupName ?: t.groupHint!!.replace("/", " & ")
                .split(' ').filter { it.isNotEmpty() }.joinToString(" ") { w -> if (w == "&") w else w.replaceFirstChar { it.uppercase() } }
            val name = "Other " + groupName.lowercase()
            active.firstOrNull { it.kind == kind && it.name.equals(name, true) }?.let {
                return acc to Suggestion(type, it.id, null, true, "In ${it.groupName}")
            }
            return acc to Suggestion(type, null, null, true, NEW + groupName + "|" + name)
        }
        return acc to base
    }
}
