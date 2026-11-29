package com.kosh.budget.domain.importer

import com.kosh.budget.data.Account
import com.kosh.budget.data.AccountType
import com.kosh.budget.data.Category
import com.kosh.budget.data.CategoryKind
import com.kosh.budget.data.EntryType

/** What Kosh proposes for one statement row. The user can change any of it before importing. */
data class Suggestion(
    val kind: String,
    val categoryId: Long?,
    /** For a transfer: the other account (to-account for money out, from-account for money in). */
    val counterAccountId: Long?,
    val include: Boolean,
    val reason: String,
    val uncertain: Boolean = false
)

/**
 * Turns a statement description into a category (or a transfer between own accounts).
 * [rules] are the user's own corrections: key text -> "c:<categoryId>", "x:<accountId>" or "s" (skip).
 */
object Categoriser {
    private class Kw(val words: List<String>, val category: String)

    private val expenseKw = listOf(
        Kw(listOf("instamart", "bigbasket", "blinkit", "zepto", "dmart", "d-mart", "reliance fresh", "more retail", "kirana", "grocer", "jiomart", "supermarket", "provision"), "Groceries"),
        Kw(listOf("vegetable", "sabzi", "fruit", "mandi"), "Vegetables & fruits"),
        Kw(listOf("milk", "dairy", "amul", "mother dairy", "nandini", "dudh"), "Milk"),
        Kw(listOf("swiggy", "zomato", "restaurant", "cafe", "pizza", "domino", "mcdonald", "kfc", "burger", "dhaba", "bakery", "starbucks", "biryani", "eatery", "hotel", "sweets", "chai", "food"), "Eating out"),
        Kw(listOf("salon", "parlour", "parlor", "barber", "urban company", "spa"), "Personal care"),
        Kw(listOf("electricity", "bses", "tneb", "kseb", "msedcl", "discom", "nbpdcl", "sbpdcl", "bijli", "power corp", "tpddl", "bescom"), "Electricity"),
        Kw(listOf("lpg", "indane", "bharatgas", "bharat gas", "hp gas", "hpgas", "cooking gas", "png"), "Cooking gas"),
        Kw(listOf("maid", "househelp", "house help", "cook salary"), "Maid"),
        Kw(listOf("ikea", "hardware", "furniture", "pepperfry", "home centre", "utensil"), "Household items"),
        Kw(listOf("pharmacy", "medical", "medplus", "apollo pharmacy", "1mg", "netmeds", "pharmeasy", "chemist", "medicine", "drug"), "Medicines"),
        Kw(listOf("hospital", "clinic", "diagnostic", "pathlab", "path lab", "doctor", "dental", "thyrocare", "lal path", "labs"), "Doctor & tests"),
        Kw(listOf("gym", "cult.fit", "cultfit", "fitness", "yoga"), "Fitness"),
        Kw(listOf("airtel", "jio", "vodafone", "bsnl", "recharge", "broadband", "fibernet", "prepaid", "postpaid"), "Mobile & internet"),
        Kw(listOf("netflix", "hotstar", "prime video", "spotify", "youtube premium", "sonyliv", "sony liv", "zee5", "tata play", "tataplay", "dish tv", "d2h", "jiocinema", "disney"), "OTT & DTH"),
        Kw(listOf("insurance", "lic", "hdfc life", "sbi life", "icici pru", "star health", "premium"), "Insurance premium"),
        Kw(listOf("emi", "loan", "bajaj fin", "home loan", "nach debit"), "Loan repayment & EMI"),
        Kw(listOf("petrol", "fuel", "indian oil", "iocl", "bharat petroleum", "bpcl", "hpcl", "hp pay", "shell", "reliance petro", "pump", "fastag"), "Fuel"),
        Kw(listOf("uber", "ola", "rapido", "cab", "taxi", "auto"), "Auto & taxi"),
        Kw(listOf("irctc", "redbus", "railway", "metro", "abhibus", "bus", "train", "ticket"), "Train & bus"),
        Kw(listOf("service centre", "service center", "garage", "tyre", "car wash", "puncture"), "Vehicle service"),
        Kw(listOf("bookmyshow", "pvr", "inox", "cinema", "movie", "steam", "dream11"), "Entertainment"),
        Kw(listOf("donation", "temple", "charity", "ngo", "relief fund", "mandir"), "Gifts & donations"),
        Kw(listOf("amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "shopping", "lifestyle", "pantaloons", "decathlon", "croma", "reliance digital", "mall"), "Shopping")
    )

    private val incomeKw = listOf(
        Kw(listOf("salary", "payroll", "sal", "pay slip"), "Salary"),
        Kw(listOf("dividend", "div"), "Dividend"),
        Kw(listOf("interest", "int.pd", "int pd", "intpd", "int cr"), "Interest"),
        Kw(listOf("refund", "reversal", "reversed"), "Refund"),
        Kw(listOf("cashback", "cash back", "reward"), "Cashback & rewards"),
        Kw(listOf("rent", "rental"), "Rental income"),
        Kw(listOf("arrear"), "Arrears"),
        Kw(listOf("allowance", "reimburse", "claim", "tada", "ltc", "ta bill"), "Allowances & claims"),
        Kw(listOf("gift"), "Gift received")
    )

    private val atmWords = listOf("atm", "nwd", "cash wdl", "cash withdrawal", "cash wd", "wdl")
    private val cardBillWords = listOf("credit card", "cc pay", "card payment", "sbicard", "sbi card", "cred club", "cred.club", "cred", "creditcard", "card bill")
    private val cardPaymentCredit = listOf("payment", "thank you", "received", "bbps", "neft", "imps", "upi", "cred", "autopay", "bill pay")
    private val investRoutes = listOf(
        listOf("ppf", "public provident") to "ppf",
        listOf("nps", "pran", "national pension") to "nps",
        listOf("recurring", "rd instal", "rd inst", "rd no", "rd a/c", "rd") to "recurring",
        listOf("fixed deposit", "term deposit", "tdr", "fd", "fdr") to "fixed",
        listOf("bond", "sgb", "gold bond") to "bond",
        listOf("sip", "mutual fund", "zerodha", "groww", "bse star", "iccl", "nse", "coin", "mf", "cdsl", "nsdl", "kfintech", "cams") to "demat"
    )
    private val investMaturity = listOf("maturity", "matured", "redemption", "premature", "closure", "closed")

    private val noise = setOf(
        "upi", "dr", "cr", "neft", "imps", "rtgs", "transfer", "payment", "paid", "from", "info", "ref", "via", "ach", "nach",
        "pos", "atm", "debit", "credit", "txn", "trf", "bank", "ltd", "limited", "pvt", "private", "india", "cash", "withdrawal",
        "bill", "online", "mobile", "ibkl", "yesb", "sbin", "icic", "hdfc", "utib", "canara", "cnrb", "ubin", "barb", "kkbk",
        "oksbi", "okaxis", "okhdfcbank", "okicici", "ybl", "paytm", "axl", "apl", "mob", "sms", "with", "with", "your", "this"
    )

    private fun tokens(norm: String): Set<String> = norm.split(Regex("""[^a-z0-9]+""")).filter { it.isNotEmpty() }.toSet()

    private fun has(norm: String, toks: Set<String>, word: String): Boolean =
        if (word.contains(' ') || word.contains('.') || word.contains('-') || word.length >= 6) norm.contains(word) else word in toks

    private fun anyHas(norm: String, toks: Set<String>, words: List<String>): Boolean = words.any { has(norm, toks, it) }

    private fun catByName(categories: List<Category>, name: String, kind: String): Category? =
        categories.firstOrNull { !it.archived && it.kind == kind && it.name.equals(name, ignoreCase = true) }

    private fun accountByName(accounts: List<Account>, type: String, part: String): Account? =
        accounts.firstOrNull { !it.archived && it.type == type && it.name.lowercase().contains(part) }

    /** A word from the description that identifies a merchant, used to remember the user's choice. */
    fun merchantKey(description: String): String {
        val toks = description.lowercase().split(Regex("""[^a-z]+""")).filter { it.length >= 4 && it !in noise }
        return toks.firstOrNull() ?: ""
    }

    private fun titleCase(s: String): String =
        s.lowercase().split(' ').filter { it.isNotEmpty() }.joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

    /** A short readable name for a statement description, e.g. "UPI/DR/412/SWIGGY LTD/YESB" -> "Swiggy Ltd". */
    fun title(description: String): String {
        val d = description.trim()
        if (d.isEmpty()) return ""
        val segs = d.split('/', '|').map { it.trim() }
        if (segs.size >= 3) {
            for (s in segs) {
                val letters = s.count { it.isLetter() }
                val up = s.lowercase()
                if (letters >= 3 && letters * 2 >= s.length && up !in noise && !Regex("""^[a-z]{4}0\d{6}$""").matches(up)) {
                    return titleCase(s.replace(Regex("""[\-_.@]+"""), " ").replace(Regex("""\d{5,}"""), "")).trim().take(40)
                }
            }
        }
        val words = d.replace(Regex("""\d{5,}"""), " ").replace(Regex("""[/\-_|]+"""), " ").split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val lead = setOf("upi", "neft", "imps", "rtgs", "transfer", "to", "from", "by", "pos", "atm", "dr", "cr", "ach", "nach", "sms")
        val kept = words.dropWhile { it.lowercase() in lead }.take(5)
        val out = titleCase(kept.joinToString(" ")).trim()
        return (if (out.isEmpty()) d else out).take(40)
    }

    fun suggest(
        t: ParsedTxn,
        target: Account,
        accounts: List<Account>,
        categories: List<Category>,
        rules: Map<String, String>
    ): Suggestion {
        val norm = t.description.lowercase()
        val toks = tokens(norm)
        val debit = t.isDebit
        val kind = if (debit) CategoryKind.EXPENSE else CategoryKind.INCOME
        val entryKind = if (debit) EntryType.EXPENSE else EntryType.INCOME

        // 1. The user's own rules win (the longest matching key is the most specific).
        val rule = rules.entries.filter { it.key.length >= 4 && norm.contains(it.key) }.maxByOrNull { it.key.length }
        if (rule != null) {
            val v = rule.value
            if (v == "s") return Suggestion(entryKind, null, null, false, "Skipped — your rule")
            if (v.startsWith("c:")) {
                val id = v.substring(2).toLongOrNull()
                val c = categories.firstOrNull { it.id == id && it.kind == kind }
                if (c != null) return Suggestion(entryKind, c.id, null, true, "Your rule: ${rule.key}")
            }
            if (v.startsWith("x:")) {
                val id = v.substring(2).toLongOrNull()
                val a = accounts.firstOrNull { it.id == id && it.id != target.id }
                if (a != null) return Suggestion(EntryType.TRANSFER, null, a.id, true, "Your rule: ${rule.key}")
            }
        }

        // 2. Credits.
        if (!debit) {
            val refundish = anyHas(norm, toks, listOf("refund", "reversal", "reversed", "cashback", "cash back"))
            if (target.type == AccountType.CARD && !refundish && anyHas(norm, toks, cardPaymentCredit)) {
                val bank = accounts.firstOrNull { !it.archived && it.type == AccountType.BANK }
                return Suggestion(
                    EntryType.TRANSFER, null, bank?.id, false,
                    "Card bill payment — counted from your bank statement"
                )
            }
            if (anyHas(norm, toks, investMaturity) && target.type != AccountType.INVEST) {
                val part = investRoutes.firstOrNull { (words, _) -> anyHas(norm, toks, words) }?.second
                val acc = (part?.let { accountByName(accounts, AccountType.INVEST, it) })
                    ?: accounts.firstOrNull { !it.archived && it.type == AccountType.INVEST }
                if (acc != null) return Suggestion(EntryType.TRANSFER, null, acc.id, true, "Investment maturity or redemption", acc.name.isEmpty())
            }
            for (k in incomeKw) {
                if (anyHas(norm, toks, k.words)) {
                    val c = catByName(categories, k.category, kind)
                    if (c != null) return Suggestion(EntryType.INCOME, c.id, null, true, "Looks like ${k.category.lowercase()}")
                }
            }
            val other = catByName(categories, "Other income", kind)
            return Suggestion(EntryType.INCOME, other?.id, null, true, "Money received — please check the source", uncertain = true)
        }

        // 3. Debits that are not spending.
        if (target.type != AccountType.CASH && anyHas(norm, toks, atmWords)) {
            val cash = accounts.firstOrNull { !it.archived && it.type == AccountType.CASH }
            if (cash != null) return Suggestion(EntryType.TRANSFER, null, cash.id, true, "Cash withdrawal — moved to ${cash.name}")
        }
        if (target.type == AccountType.BANK && anyHas(norm, toks, cardBillWords)) {
            val cards = accounts.filter { !it.archived && it.type == AccountType.CARD }
            val named = cards.firstOrNull { c ->
                c.name.lowercase().split(Regex("""[^a-z]+""")).any { w -> w.length >= 3 && w !in setOf("credit", "card", "pop") && norm.contains(w) }
            }
            val card = named ?: cards.firstOrNull()
            if (card != null) {
                return Suggestion(
                    EntryType.TRANSFER, null, card.id, true,
                    if (named != null) "Credit card bill payment" else "Credit card bill — please check which card",
                    uncertain = named == null
                )
            }
        }
        if (target.type != AccountType.INVEST) {
            for ((words, part) in investRoutes) {
                if (anyHas(norm, toks, words)) {
                    val acc = accountByName(accounts, AccountType.INVEST, part)
                    if (acc != null) return Suggestion(EntryType.TRANSFER, null, acc.id, true, "Investment — moved to ${acc.name}")
                }
            }
        }

        // 4. Ordinary spending.
        for (k in expenseKw) {
            if (anyHas(norm, toks, k.words)) {
                val c = catByName(categories, k.category, kind)
                if (c != null) return Suggestion(EntryType.EXPENSE, c.id, null, true, "Looks like ${k.category.lowercase()}")
            }
        }
        val other = catByName(categories, "Other expenses", kind)
        return Suggestion(EntryType.EXPENSE, other?.id, null, true, "No category found — please check", uncertain = t.uncertain)
    }
}
