package com.kosh.budget.domain.importer

import com.kosh.budget.data.Account
import com.kosh.budget.data.AccountType
import com.kosh.budget.data.Category
import com.kosh.budget.data.CategoryKind
import com.kosh.budget.data.EntryType
import com.kosh.budget.data.Seed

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
        Kw(listOf("instamart", "bigbasket", "blinkit", "zepto", "dmart", "d-mart", "reliance fresh", "more retail", "kirana", "grocer", "jiomart", "supermarket", "provision", "nutrikorner", "tatanutrik"), "Groceries"),
        Kw(listOf("vegetable", "sabzi", "fruit", "mandi", "veg"), "Vegetables & fruits"),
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
        Kw(listOf("airtel", "jio", "vodafone", "bsnl", "recharge", "broadband", "fibernet", "prepaid", "postpaid", "rechar"), "Mobile & internet"),
        Kw(listOf("netflix", "hotstar", "prime video", "spotify", "youtube premium", "sonyliv", "sony liv", "zee5", "tata play", "tataplay", "dish tv", "d2h", "jiocinema", "disney"), "OTT & DTH"),
        Kw(listOf("playstore", "google play"), "Other dues"),
        Kw(listOf("insurance", "pmjjby", "pmsby", "lic", "hdfc life", "sbi life", "icici pru", "star health", "premium"), "Insurance premium"),
        Kw(listOf("emi", "loan", "bajaj fin", "home loan", "nach debit"), "Loan repayment & EMI"),
        Kw(listOf("petrol", "fuel", "indian oil", "iocl", "bharat petroleum", "bpcl", "hpcl", "hp pay", "shell", "reliance petro", "pump", "fastag"), "Fuel"),
        Kw(listOf("uber", "ola", "rapido", "cab", "taxi", "auto"), "Auto & taxi"),
        Kw(listOf("irctc", "indian ra", ".ir@s", "redbus", "railway", "metro", "abhibus", "bus", "train", "ticket"), "Train & bus"),
        Kw(listOf("service centre", "service center", "garage", "tyre", "car wash", "puncture"), "Vehicle service"),
        Kw(listOf("bookmyshow", "bigtree", "pvr", "inox", "cinema", "movie", "steam", "dream11"), "Entertainment"),
        Kw(listOf("donation", "temple", "charity", "ngo", "relief fund", "mandir"), "Gifts & donations"),
        Kw(listOf("amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "shopping", "lifestyle", "pantaloons", "decathlon", "croma", "reliance digital", "mall", "uniqlo"), "Shopping")
    )

    private val incomeKw = listOf(
        Kw(listOf("salary", "payroll", "sal", "pay slip"), "Salary"),
        Kw(listOf("bonus", "nfrbonus"), "Salary"),
        Kw(listOf("daarr", "nfrdaarr", "da arr", "arrear"), "Arrears"),
        Kw(listOf("subsidy"), "Other income"),
        Kw(listOf("dividend", "fnldiv", "intdiv", "findiv", "final div", "interim div", "div", "indigrid", "nexus select", "nexus sleect", "mindspace", "reit", "invit"), "Dividend"),
        Kw(listOf("interest", "sbint", "int.pd", "int pd", "intpd", "int cr", "muthoot"), "Interest"),
        Kw(listOf("refund", "upi/ref", "reversal", "reversed"), "Refund"),
        Kw(listOf("cashback", "cash back", "cashba", "hback", "reward", "canaracash"), "Cashback & rewards"),
        Kw(listOf("rent", "rental"), "Rental income"),
        Kw(listOf("allowance", "reimburse", "claim", "tada", "ltc", "ta bill"), "Allowances & claims"),
        Kw(listOf("gift"), "Gift received")
    )

    private val chargeWords = listOf(
        "sms charges", "charges on actual", "annual charges", "debit card annual", "atm charges", "service charge",
        "amc charges", "atmcard amc", "card amc", "min bal", "minimum balance", "gst on", "folio charges", "cheque book"
    )
    private val atmWords = listOf("atm", "nwd", "cash wdl", "cash withdrawal", "cash wd", "wdl")
    private val cardBillWords = listOf("credit card", "cc pay", "card payment", "sbicard", "sbi card", "cred club", "cred.club", "cred", "creditcard", "card bill")
    private val cardPaymentCredit = listOf("payment", "thank you", "received", "bbps", "neft", "imps", "upi", "cred", "autopay", "bill pay")
    private val investRoutes = listOf(
        listOf("ppf", "eppf", "public provident") to "ppf",
        listOf("nps", "pran", "national pension", "apy", "atal pension") to "nps",
        listOf("recurring", "rd instal", "rd inst", "rd no", "rd a/c", "rd") to "recurring",
        listOf("fixed deposit", "term deposit", "td payin", "sweepin", "sweep in", "tdr", "fd", "fdr") to "fixed",
        listOf("bond", "sgb", "gold bond") to "bond",
        listOf("sip", "indian clearing", "tp ach indian", "mutual fund", "zerodha", "groww", "bse star", "iccl", "nse", "coin", "mf", "cdsl", "nsdl", "kfintech", "cams") to "demat"
    )
    private val investMaturity = listOf("maturity", "matured", "redemption", "premature", "closure", "closed")

    private val noise = setOf(
        "upi", "dr", "cr", "neft", "imps", "rtgs", "transfer", "payment", "paid", "from", "info", "ref", "via", "ach", "nach",
        "pos", "atm", "debit", "credit", "txn", "trf", "bank", "ltd", "limited", "pvt", "private", "india", "cash", "withdrawal",
        "bill", "online", "mobile", "ibkl", "yesb", "sbin", "icic", "hdfc", "utib", "canara", "cnrb", "ubin", "barb", "kkbk",
        "oksbi", "okaxis", "okhdfcbank", "okicici", "ybl", "paytm", "axl", "apl", "mob", "sms", "with", "with", "your", "this"
    )

    private fun tokens(norm: String): Set<String> = norm.split(Regex("""[^a-z0-9]+""")).filter { it.isNotEmpty() }.toSet()

    private fun has(norm: String, toks: Set<String>, word: String): Boolean = when {
        word.contains(' ') || word.length >= 6 ->
            // Statements wrap text at odd places ("TP ACH IND IANE"), so phrases and long words also match with the spaces taken out.
            norm.contains(word) || norm.replace(" ", "").contains(word.replace(" ", ""))
        word.contains('.') || word.contains('-') -> norm.contains(word)
        else -> word in toks
    }

    private fun anyHas(norm: String, toks: Set<String>, words: List<String>): Boolean = words.any { has(norm, toks, it) }

    private fun catByName(categories: List<Category>, name: String, kind: String): Category? =
        categories.firstOrNull { !it.archived && it.kind == kind && it.name.equals(name, ignoreCase = true) }

    private fun accountByName(accounts: List<Account>, type: String, part: String): Account? =
        accounts.firstOrNull { !it.archived && it.type == type && it.name.lowercase().contains(part) }

    // ---- Reading the usual statement description layouts ----

    private val upiRe = Regex("""(?i)(?:^|[\s\-])(?:UPI|PI|I)\s*/\s*(DR|CR)\s*/\s*[\d ]*/\s*([^/]*)/\s*([^/]*)/\s*([^/]*)""")
    private val mbRe = Regex("""(?i)^\s*MB\s*/\s*\d+\s*/\s*([^/]*)/\s*([^/]*)/\s*([^/]*)/\s*([^/]*)""")
    private val neftStarRe = Regex("""(?i)(?:NEF\s?T|IMPS|RTGS)\s*\*\s*[A-Z]{4}[0O]\w{6}\s*\*[^*]*\*\s*([^*/]+?)\s*(?:--|\*|/|$)""")
    private val neftRe = Regex("""(?i)^\s*(?:NEFT|IMPS|RTGS)[^-]*-[^-]*-\s*[A-Z]{4}0\w{6}\s*-\s*(.+?)\s*(?:--|/|$)""")

    /** Fixed, friendlier names for descriptions banks print in the same way every time. */
    private val pretty = listOf(
        Regex("""(?i)apy\s*contri""") to "APY pension contribution",
        Regex("""(?i)rd\s*drawdown|ib\s*instl\s*pay\s*to\s*rd""") to "RD instalment",
        Regex("""(?i)matured\s*rd""") to "RD maturity",
        Regex("""(?i)sbint|int\.?\s*pd|interest\s*credit""") to "Savings interest",
        Regex("""(?i)eppf|\bppf\b""") to "PPF deposit",
        Regex("""(?i)pmjjby""") to "PMJJBY insurance premium",
        Regex("""(?i)pmsby""") to "PMSBY insurance premium",
        Regex("""(?i)sms\s*charges""") to "SMS charges",
        Regex("""(?i)debit\s*card\s*annual""") to "Debit card annual charges",
        Regex("""(?i)td\s*payin""") to "Term deposit (FD)",
        Regex("""(?i)sweep\s*-?in""") to "Sweep-in to FD",
        Regex("""(?i)iocl\s*lpg\s*subsidy|lpg\s*subsidy""") to "LPG subsidy",
        Regex("""(?i)life\s*insurance\s*corp|\blic\s*of\s*india""") to "LIC premium",
        Regex("""(?i)nfr\s*bonus""") to "Bonus",
        Regex("""(?i)nfr\s*daarr|\bda\s*arr""") to "DA arrears",
        Regex("""(?i)tp\s*ach\s*indian""") to "Mutual fund SIP (auto-debit)",
        Regex("""(?i)cc\s*payment""") to "Credit card payment",
        Regex("""(?i)cred\s*club|cred\.club""") to "CRED card bill payment"
    )

    private val bankByCode = mapOf(
        "sbin" to "sbi", "cnrb" to "canara", "utib" to "axis", "yesb" to "yes", "hdfc" to "hdfc", "icic" to "icici",
        "ratn" to "rbl", "idfb" to "idfc", "kkbk" to "kotak", "punb" to "punjab", "barb" to "baroda", "ubin" to "union"
    )

    private fun squash(s: String): String = s.lowercase().filter { it.isLetter() }

    /** SBI's own entry label ("WDL TFR", "DEP TFR") and the "AT 06550 DRM OFFICE(KATIHAR)" tail say nothing about what the money was for. */
    private val bankLabelRe = Regex("""(?i)\b(?:wdl|dep)\s+tfr\b""")
    private val branchTailRe = Regex("""(?i)\s+at\s+\d{4,}\b.*$""")

    private fun clean(desc: String): String =
        desc.replace(bankLabelRe, " ").replace(branchTailRe, " ").replace(Regex("""\s+"""), " ").trim()

    /** SBI's "Transfer to Family or Friends" credit, which names the sender after "OF": "... 0030229030385 OF Ms. RENU KUMARI". */
    private val familyRe = Regex("""(?i)transfer\s+to\s+family.*?\bOF\s+(?:(?:Mr|Mrs|Ms|Miss|Shri|Smt|Dr)\.?\s+)?([A-Za-z][A-Za-z .]{2,40}?)\s*$""")

    private fun familySender(desc: String): String? = familyRe.find(clean(desc))?.groupValues?.get(1)?.trim()

    /** An ACH credit from a company: "CEMTEX DEP ACHCr HDFC01442000011499 RHI MAGNESITA INDIA". */
    private val achCrRe = Regex("""(?i)ACH\s*CR\s+\S*\d\S*\s+(.+)$""")

    private fun achPayer(desc: String): String? =
        achCrRe.find(clean(desc))?.groupValues?.get(1)
            ?.replace(Regex("""(?i)\b(fnldiv|findiv|intdiv|fin|final|interim|div|dividend|limited|ltd)\b"""), " ")
            ?.replace(Regex("""\b\d{3,}\b"""), " ")
            ?.replace(Regex("""\s+"""), " ")?.trim()
            ?.takeIf { it.count(Char::isLetter) >= 3 }

    /** True when a UPI payment is to or from the account holder's own name, so it is a move between own accounts. */
    private fun isSelfUpi(desc: String, holder: String?): Boolean {
        if (holder.isNullOrBlank()) return false
        val m = upiRe.find(desc) ?: return false
        val seg = squash(m.groupValues[2] + m.groupValues[4])
        val parts = holder.lowercase().split(Regex("""[^a-z]+""")).filter { it.length >= 3 }
        if (parts.isEmpty()) return false
        if (parts.all { seg.contains(it.take(5)) }) return true
        // Banks cut the name short ("PADMA PA" for PADMA PARAG), so also accept the start of the full name, either way round.
        val straight = parts.joinToString("")
        val reversed = parts.reversed().joinToString("")
        val head = squash(m.groupValues[2])
        return head.length >= 6 && (straight.startsWith(head) || reversed.startsWith(head))
    }

    private val companyWords = Regex("""(?i)\b(ltd|limited|pvt|private|bank|services|technolog\w*|corp\w*|mutual|fund|insurance|finance|payments?|pay|india|enterprises?|stores?|mart|traders?|solutions|systems|retail|foods?|hotels?|restaurant|pharmacy|hospital|school|college|gas|oil|electric\w*|telecom|airtel|jio|amazon|flipkart|swiggy|zomato|paytm|phonepe|google|irctc)\b""")

    private fun looksLikePerson(name: String): Boolean =
        name.count { it.isLetter() } >= 3 && name.none { it.isDigit() } && !companyWords.containsMatchIn(name)

    /** Drops an account number and the "AT <branch code> <branch>" tail that some banks add after a payee name. */
    private fun tidyName(s: String): String =
        s.replace(Regex("""(?i)\s+at\s+\d{4,}.*$"""), " ")
            .replace(Regex("""\b\d{5,}\b"""), " ")
            .replace(Regex("""\s+"""), " ").trim()

    private fun upiName(desc: String): String? = upiRe.find(desc)?.groupValues?.get(2)?.trim()?.takeIf { it.any(Char::isLetter) }

    /** A word from the description that identifies a merchant, used to remember the user's choice. */
    fun merchantKey(description: String): String {
        val d = clean(description)
        val seg: String? = when {
            familySender(d) != null -> familySender(d)
            upiRe.containsMatchIn(d) -> upiName(d)
            mbRe.containsMatchIn(d) -> {
                val m = mbRe.find(d)!!
                if (m.groupValues[2].contains("cc payment", ignoreCase = true)) "cc payment" else m.groupValues[3]
            }
            neftRe.containsMatchIn(d) -> neftRe.find(d)!!.groupValues[1]
            neftStarRe.containsMatchIn(d) -> tidyName(neftStarRe.find(d)!!.groupValues[1])
            else -> null
        }
        val cleaned = seg?.lowercase()
            ?.replace(Regex("""\b(limited|ltd|pvt|private|llp|inc|services|service|technologies|india|corporation|corp)\b\.?"""), " ")
            ?.replace(Regex("""[^a-z ]+"""), " ")
            ?.replace(Regex("""\s+"""), " ")?.trim()
        if (cleaned != null && cleaned.count { it.isLetter() } >= 4) return cleaned
        val toks = d.lowercase().split(Regex("""[^a-z]+""")).filter { it.length >= 4 && it !in noise }
        return toks.firstOrNull() ?: ""
    }

    private val acronyms = setOf("rbl", "lic", "iocl", "irctc", "hdfc", "sbi", "icici", "irfc", "ireda", "ircon", "hul", "rhi", "cdsl", "nsdl", "upi", "emi", "nps", "ppf", "sip", "bse", "nse", "gst", "atm")

    private fun titleCase(s: String): String =
        s.lowercase().split(' ').filter { it.isNotEmpty() }
            .joinToString(" ") { w -> if (w in acronyms) w.uppercase() else w.replaceFirstChar { it.uppercase() } }

    /** A short readable name for a statement description, e.g. "UPI/DR/412/SWIGGY LTD/YESB" -> "Swiggy Ltd". */
    fun title(description: String): String {
        val d = clean(description)
        if (d.isEmpty()) return ""
        for ((re, name) in pretty) if (re.containsMatchIn(d)) return name
        familySender(d)?.let { return ("From " + titleCase(it)).take(40) }
        achPayer(d)?.let { return titleCase(it).take(40) }
        upiRe.find(d)?.let { m ->
            val name = m.groupValues[2].trim()
            if (name.any(Char::isLetter)) return titleCase(name.replace(Regex("""[\-_.@*]+"""), " ")).trim().take(40)
        }
        mbRe.find(d)?.let { m ->
            val to = m.groupValues[3].trim()
            if (to.any(Char::isLetter)) return ("To " + titleCase(to)).take(40)
        }
        neftRe.find(d)?.let { m ->
            val remark = m.groupValues[1].replace(Regex("""\b(?=\w*\d)\w{5,}\b"""), " ").replace(Regex("""\s+"""), " ").trim()
            if (remark.count { it.isLetter() } >= 3) return titleCase(remark).take(40)
        }
        neftStarRe.find(d)?.let { m ->
            val who = tidyName(m.groupValues[1])
            if (who.count { it.isLetter() } >= 3) return titleCase(who).take(40)
        }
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
        val lead = setOf("upi", "neft", "imps", "rtgs", "transfer", "to", "from", "by", "pos", "atm", "dr", "cr", "ach", "nach")
        val kept = words.filterNot { w -> w.any(Char::isDigit) && w.length >= 4 }.dropWhile { it.lowercase() in lead }.take(5)
        val out = titleCase(kept.joinToString(" ")).trim()
        return (if (out.isEmpty()) d else out).take(40)
    }

    /**
     * When one of the user's remembered choices names an income source (money in) or an expense (money out),
     * the direction it implies: true = money out. Null when no rule applies or the rule is a transfer.
     */
    fun ruleDirection(t: ParsedTxn, rules: Map<String, String>, categories: List<Category>): Boolean? {
        val norm = clean(t.description).lowercase()
        val rule = rules.entries.filter { it.key.length >= 4 && norm.contains(it.key) }.maxByOrNull { it.key.length } ?: return null
        val v = rule.value
        if (!v.startsWith("c:")) return null
        val id = v.substring(2).toLongOrNull() ?: return null
        val c = categories.firstOrNull { it.id == id } ?: return null
        return c.kind == CategoryKind.EXPENSE
    }

    fun suggest(
        t: ParsedTxn,
        target: Account,
        accounts: List<Account>,
        categories: List<Category>,
        rules: Map<String, String>,
        holder: String? = null
    ): Suggestion {
        val norm = clean(t.description).lowercase()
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

        // 1b. A UPI payment to or from the account holder's own name is a move between own accounts.
        if (target.type != AccountType.INVEST && isSelfUpi(t.description, holder)) {
            val code = upiRe.find(t.description)?.groupValues?.get(3)?.replace(" ", "")?.lowercase().orEmpty()
            val part = bankByCode[code]
            val others = accounts.filter { !it.archived && it.type == AccountType.BANK && it.id != target.id }
            val named = part?.let { w -> others.firstOrNull { it.name.lowercase().contains(w) } }
            val other = named ?: others.firstOrNull()
            if (other != null) {
                return Suggestion(
                    EntryType.TRANSFER, null, other.id, true,
                    if (named != null) "Your own account (${other.name})" else "Looks like your own account — please check which",
                    uncertain = named == null
                )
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
            if (anyHas(norm, toks, listOf("achcr", "cemtex dep", "ach cr", "nach cr"))) {
                val c = catByName(categories, "Dividend", kind)
                if (c != null) {
                    return Suggestion(EntryType.INCOME, c.id, null, true, "Credit from a company by ACH — usually a dividend, please check", uncertain = true)
                }
            }
            val sender = familySender(t.description)
            if (sender != null) {
                val c = catByName(categories, Seed.RECEIVED_FROM_OTHERS, kind)
                if (c != null) {
                    return Suggestion(
                        EntryType.INCOME, c.id, null, true,
                        "Sent by ${titleCase(sender)} — not counted as income. If it was for an expense, choose \"${Seed.RECEIVED_FOR_EXPENDITURE}\""
                    )
                }
            }
            if (norm.contains("central deposit")) {
                val c = catByName(categories, "Dividend", kind)
                if (c != null) {
                    return Suggestion(EntryType.INCOME, c.id, null, true, "Paid through CDSL — usually a dividend or interest on shares or bonds, please check", uncertain = true)
                }
            }
            val up = upiRe.find(t.description)
            if (up != null && up.groupValues[1].equals("CR", ignoreCase = true)) {
                // Money back from a shop or service you normally pay is almost always a refund.
                val who = (up.groupValues[2] + " " + up.groupValues[4]).lowercase()
                val whoToks = tokens(who)
                if (expenseKw.any { k -> anyHas(who, whoToks, k.words) }) {
                    val c = catByName(categories, "Refund", kind)
                    if (c != null) {
                        return Suggestion(EntryType.INCOME, c.id, null, true, "Money back from ${titleCase(up.groupValues[2].trim())} — looks like a refund", uncertain = true)
                    }
                }
            }
            if (up != null && up.groupValues[1].equals("CR", ignoreCase = true) && looksLikePerson(up.groupValues[2])) {
                val c = catByName(categories, Seed.RECEIVED_FROM_OTHERS, kind)
                if (c != null) {
                    return Suggestion(
                        EntryType.INCOME, c.id, null, true,
                        "UPI received from ${titleCase(up.groupValues[2].trim())}", uncertain = holder == null
                    )
                }
            }
            val other = catByName(categories, "Other income", kind)
            return Suggestion(EntryType.INCOME, other?.id, null, true, "Money received — please check the source", uncertain = true)
        }

        // 3. Debits that are not spending.
        if (anyHas(norm, toks, chargeWords)) {
            val c = catByName(categories, "Other dues", kind)
            if (c != null) return Suggestion(EntryType.EXPENSE, c.id, null, true, "Bank charge")
        }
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
        if (norm.contains("achdr") || norm.contains("ach dr")) {
            return Suggestion(EntryType.EXPENSE, other?.id, null, true, "Auto-debit (mandate) — please choose what it was for", uncertain = true)
        }
        val payee = upiName(t.description)
        if (payee != null) {
            return Suggestion(EntryType.EXPENSE, other?.id, null, true, "UPI payment to ${titleCase(payee)} — please choose what it was for", uncertain = true)
        }
        mbRe.find(t.description)?.let { m ->
            val to = m.groupValues[3].trim()
            if (to.any(Char::isLetter)) {
                return Suggestion(EntryType.EXPENSE, other?.id, null, true, "Mobile banking transfer to ${titleCase(to)} — please choose what it was for", uncertain = true)
            }
        }
        return Suggestion(EntryType.EXPENSE, other?.id, null, true, "No category found — please check", uncertain = t.uncertain)
    }
}
