package dev.taskdesk.mobile

import dev.taskdesk.mobile.api.AccountUsage
import dev.taskdesk.mobile.api.ProviderUsage
import java.util.Locale

/**
 * The words and rules of Settings, the same as the iPhone's SettingsView, NotificationsView and BehaviorView
 * (ios/Taskdesk/NewTaskView.swift), and UsageView.swift. Pure, tested in SettingsRulesTest.
 */
object SettingsRules {

    /** The Behavior row's hint: what differs from the defaults, else "Default". */
    fun behaviorSummary(autoNext: Boolean, workingChip: Boolean, voiceOff: Boolean, linksInApp: Boolean, chatFullWidth: Boolean = false): String {
        val on = buildList {
            if (autoNext) add(tr("Next task"))
            if (chatFullWidth) add(tr("Chat full width"))
            if (workingChip) add(tr("Working chip"))
            if (voiceOff) add(tr("Voice off"))
            if (linksInApp) add(tr("Links in app"))
        }
        return if (on.isEmpty()) tr("Default") else on.joinToString(" · ")
    }

    /** The Quick link as a web address (https:// added when it has no scheme); null: no button. */
    fun quickLink(s: String): String? {
        val t = s.trim()
        if (t.isEmpty() || t.any { it.isWhitespace() }) return null
        val u = if (t.contains("://")) t else "https://$t"
        val scheme = u.substringBefore("://").lowercase(Locale.ROOT)
        if (scheme != "https" && scheme != "http") return null
        val host = u.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@').substringBefore(':')
        return if (host.isEmpty()) null else u
    }

    /** The host of a Quick link, for the button's description. */
    fun hostOf(url: String): String = url.substringAfter("://").substringBefore('/').substringBefore('?').substringAfterLast('@').substringBefore(':')

    /** Only web pages open in the app; mailto:, tel:, taskdesk:// and the like go to the system as before. */
    fun isWeb(url: String): Boolean {
        val s = url.substringBefore(':', "").lowercase(Locale.ROOT)
        return s == "https" || s == "http"
    }

    /** Live text's language for Android's recognizer (one language at a time): "auto" is the phone's language when it is
     *  German or English, else English. */
    fun liveLocale(setting: String, phoneLanguage: String): String = when {
        setting != "auto" -> setting
        phoneLanguage.lowercase(Locale.ROOT).startsWith("de") -> "de-DE"
        else -> "en-US"
    }

    /** The text of the live preview: the finished pieces and the current guess. */
    fun liveJoin(done: List<String>, partial: String): String =
        (done + partial).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")

    // Usage (UsageView.swift)

    /** The state of an account as a shared server says it; a single computer (no `state`): from the other fields. */
    fun accountState(a: AccountUsage, now: Double = System.currentTimeMillis().toDouble()): String = a.state ?: when {
        a.expired == true -> "rejected"
        (a.limitedUntil ?: 0.0) > now -> "limited"
        else -> "ok"
    }

    /** The accounts the person may use, in their order. */
    fun shownAccounts(list: List<AccountUsage>): List<AccountUsage> =
        list.filter { it.mayUse != false }.sortedBy { it.rank ?: Int.MAX_VALUE }

    /** The badge of an account card. Second: whether it is bad (red). */
    fun accountBadge(a: AccountUsage, now: Double = System.currentTimeMillis().toDouble()): Pair<String, Boolean> = when (accountState(a, now)) {
        "limited" -> tr("Limited") to true
        "problem" -> tr("Skipped") to true
        "rejected" -> tr("Token rejected") to true
        "no-token" -> tr("No token") to true
        else -> (if (a.active == true) tr("In use") else "OK") to false
    }

    /** The red line under an account: its problem, or the token-rejected hint. */
    fun accountProblem(a: AccountUsage, now: Double = System.currentTimeMillis().toDouble()): String? {
        val s = accountState(a, now)
        if (a.problem != null && (s == "problem" || s == "rejected")) return a.problem
        if (s == "rejected") return tr("Claude rejected its token. Sign it in again on your computer.")
        return null
    }

    fun tasksRunning(n: Int): String = when {
        n <= 0 -> tr("No task running")
        n == 1 -> tr("1 task running")
        else -> tr("{n} tasks running", "n" to n)
    }

    /** "checked 5 min ago"; null when the numbers were never read. */
    fun checkedAgo(at: Double?, now: Double = System.currentTimeMillis().toDouble()): String {
        at ?: return tr("not checked yet")
        val m = ((now - at) / 60_000).toLong()
        return when {
            m < 1 -> tr("checked just now")
            m < 60 -> tr("checked {n} min ago", "n" to m)
            m < 48 * 60 -> tr("checked {n} h ago", "n" to m / 60)
            else -> tr("checked {n} days ago", "n" to m / 1440)
        }
    }

    data class VendorSection(val id: String, val label: String, val providers: List<ProviderUsage>) {
        /** Something in it is ready to use now. */
        val ready: Boolean get() = providers.any { it.ready }
    }

    /** The order of the sections (web/vendors.ts `vendorOrder`): Claude always first (ready or not), then sections
     *  with something ready to use, then the rest, each part by name. Empty sections are left out by the caller. */
    fun <S> vendorOrder(sections: List<S>, label: (S) -> String, ready: (S) -> Boolean): List<S> =
        // The same name key as web/vendors.ts `nameKey`: lower case, no spaces ("OpenAI" before "Open source").
        sections.sortedWith(compareBy<S> { if (label(it) == "Claude") 0 else if (ready(it)) 1 else 2 }.thenBy { label(it).lowercase().filterNot { c -> c.isWhitespace() } })

    /** The text a list shows while no AI provider is set up (web/vendors.ts `NO_PROVIDER`): every provider named, none first. */
    const val NO_PROVIDER = "No AI provider yet. Add one: Claude, Google Antigravity, OpenAI Codex, OpenRouter, Ollama, LM Studio or any endpoint."

    /** One section of Settings › AI providers: the Claude accounts or a vendor of providers, all as equals. */
    sealed class UsageSection(val key: String, val label: String, val ready: Boolean) {
        class Claude(val accounts: List<AccountUsage>, ready: Boolean) : UsageSection("claude", "Claude", ready)
        class Vendor(val vendor: VendorSection) : UsageSection(vendor.id, vendor.label, vendor.ready)
    }

    /** The sections of Settings › AI providers in `vendorOrder`; Claude only when it has accounts to show. */
    fun usageSections(shown: List<AccountUsage>, providers: List<ProviderUsage>, now: Double = System.currentTimeMillis().toDouble()): List<UsageSection> {
        val all = byVendor(providers).map { UsageSection.Vendor(it) } +
            (if (shown.isNotEmpty()) listOf(UsageSection.Claude(shown, shown.any { it.effectiveState(now) == "ok" })) else emptyList())
        return vendorOrder(all, { it.label }, { it.ready })
    }

    fun vendorOf(kind: String): String = when (kind) { "antigravity" -> "google"; "codex" -> "openai"; else -> "open" }

    /** Providers other than the Claude accounts (which have a list of their own) by vendor (Google, OpenAI, Open source), in their order; empty sections left out. */
    fun byVendor(list: List<ProviderUsage>): List<VendorSection> {
        val others = list.filter { it.id != "claude" && it.kind != "claude" }
        return listOf("google" to "Google", "openai" to "OpenAI", "open" to tr("Open source")).mapNotNull { (id, label) ->
            others.filter { vendorOf(it.kind) == id }.takeIf { it.isNotEmpty() }?.let { VendorSection(id, label, it) }
        }
    }

    fun windowLabel(w: String) = when (w) { "5h" -> tr("5 hours"); "day", "daily" -> tr("Day"); "week", "weekly" -> tr("Week"); "month", "monthly" -> tr("Month"); else -> w }

    data class NamedWindow(val label: String, val pct: Double, val resetsAt: Double?)
    data class Group(val name: String, val windows: List<NamedWindow>, val limited: Boolean, val limitedUntil: Double?)

    /** A provider's usage by model group (Antigravity's Gemini vs Claude and GPT), in their order. */
    fun groups(p: ProviderUsage, now: Double = System.currentTimeMillis().toDouble()): List<Group> {
        val usage = p.usage.orEmpty()
        return usage.map { it.group }.distinct().map { name ->
            val wins = usage.filter { it.group == name }.map { NamedWindow(windowLabel(it.window), it.pct, it.resetsAt) }
            val full = wins.filter { it.pct >= 100 && (it.resetsAt == null || it.resetsAt > now) }
            Group(name, wins, full.isNotEmpty(), full.mapNotNull { it.resetsAt }.filter { it > now }.maxOrNull())
        }
    }

    /** A provider limited as a whole; `resetsAt`: when it is usable again (null: not known). */
    data class Limit(val resetsAt: Double?)

    /** Provider-wide limit (runtime, or every group at 100 %); null: not limited. */
    fun limit(p: ProviderUsage, now: Double = System.currentTimeMillis().toDouble()): Limit? {
        p.limitedUntil?.takeIf { it > now }?.let { return Limit(it) }
        val g = groups(p, now)
        if (g.isEmpty() || !g.all { it.limited }) return null
        val resets = g.mapNotNull { it.limitedUntil }.filter { it > now }
        return Limit(if (resets.size == g.size) resets.min() else null)
    }

    /** The account new tasks take ("In use"): the first of the agent's account rows that is ready and not at a limit. */
    fun inUseId(agent: ProviderUsage, now: Double = System.currentTimeMillis().toDouble()): String? =
        agent.accountRows.firstOrNull { it.ready && limit(it, now) == null }?.id

    /** An account row's badge (web ProviderAccounts.tsx): Not ready, Limited, In use (strong, like a Claude account in
     *  use) or Ready. */
    data class RowBadge(val text: String, val bad: Boolean, val strong: Boolean)

    fun accountRowBadge(a: ProviderUsage, inUse: Boolean, now: Double = System.currentTimeMillis().toDouble()): RowBadge = when {
        !a.ready -> RowBadge(tr("Not ready"), bad = true, strong = false)
        limit(a, now) != null -> RowBadge(tr("Limited"), bad = true, strong = false)
        inUse -> RowBadge(tr("In use"), bad = false, strong = true)
        else -> RowBadge(tr("Ready"), bad = false, strong = false)
    }

}
