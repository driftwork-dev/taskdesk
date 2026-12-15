package dev.taskdesk.mobile

import dev.taskdesk.mobile.api.ProviderUsage
import dev.taskdesk.mobile.api.json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One provider per agent (server/providers.ts baseIdOf, foldAccounts): a task on one of an agent's accounts shows as
 *  the agent, the accounts decode under it, and Use first builds the order the server takes. The iPhone's
 *  ProviderAccountsTests has the same cases. */
class ProviderAccountsTest {
    private fun provider(id: String, kind: String, email: String? = null) = ProviderUsage(id = id, kind = kind, name = id, email = email, ready = true, status = "ok")

    private val codex = provider("codex", "codex").copy(
        accounts = listOf(provider("codex", "codex", "a@example.com"), provider("codex-3", "codex", "b@example.com")),
        accountIds = listOf("codex", "codex-3"),
    )

    @Test fun agentOfAnAccount() {
        val list = listOf(provider("claude", "claude"), codex, provider("openrouter", "openrouter"))
        assertEquals("codex", ProviderUsage.agentOf("codex-3", list)?.id)
        assertEquals("codex", ProviderUsage.agentId("codex-3", list))
        assertEquals("codex", ProviderUsage.agentId("codex", list))
        assertEquals("openrouter", ProviderUsage.agentId("openrouter", list))
        // Not here (yet): the id itself, no agent.
        assertNull(ProviderUsage.agentOf("antigravity-2", list))
        assertEquals("antigravity-2", ProviderUsage.agentId("antigravity-2", list))
    }

    @Test fun pickerShowsTheAgent() {
        val list = listOf(codex)
        assertEquals(ModelRows.Pick("codex", "gpt-5"), dev.taskdesk.mobile.ui.agentPick(ModelRows.Pick("codex-3", "gpt-5"), list))
        assertEquals(ModelRows.Pick("auto", "auto"), dev.taskdesk.mobile.ui.agentPick(ModelRows.Pick("auto", "auto"), list))
        assertEquals(ModelRows.Pick("", ""), dev.taskdesk.mobile.ui.agentPick(ModelRows.Pick("", ""), list))
    }

    @Test fun decodesAccountsUnderTheAgent() {
        val p = json.decodeFromString(ProviderUsage.serializer(), """
            {"id":"codex","kind":"codex","name":"OpenAI Codex","ready":true,"status":"Ready","accountIds":["codex","codex-2"],
             "accountOrder":["codex-2"],
             "accounts":[{"id":"codex-2","kind":"codex","name":"OpenAI Codex 2","ready":true,"status":"Ready","email":"b@example.com",
                          "usage":[{"group":"Codex","window":"5h","pct":12}]},
                         {"id":"codex","kind":"codex","name":"OpenAI Codex","ready":false,"status":"Signed out","limitedUntil":5}]}
        """.trimIndent())
        assertEquals(listOf("codex", "codex-2"), p.accountIds)
        assertEquals(listOf("codex-2", "codex"), p.accountList.map { it.id })
        assertEquals(12.0, p.accountList[0].usage?.first()?.pct ?: 0.0, 0.0)
        assertEquals(5.0, p.accountList[1].limitedUntil ?: 0.0, 0.0)
        val one = json.decodeFromString(ProviderUsage.serializer(), """{"id":"x","kind":"codex","name":"X","ready":true,"status":""}""")
        assertTrue(one.accountList.isEmpty())
    }

    @Test fun useFirstOrderAndMenus() {
        val agent = codex.copy(accountOrder = listOf("codex", "gone"))
        assertEquals(listOf("codex-3", "codex"), ProviderMenu.useFirstOrder(agent, "codex-3", null))
        val v = AccountMenu.Viewer(false, null, false)
        // No card of the agent: each account row carries Move up / down, Use first and the agent's items.
        val second = ProviderMenu.accountItems(agent.accountList[1], 1, agent, v, adds = true) { it }
        assertEquals(listOf(ProviderMenu.Item.MoveUp(false), ProviderMenu.Item.MoveDown(true), ProviderMenu.Item.UseFirst), second.take(3))
        assertTrue(ProviderMenu.Item.Remove in second)
        assertTrue(ProviderMenu.Item.Edit in second)
        assertTrue(ProviderMenu.Item.AddAccount in second)
        val first = ProviderMenu.accountItems(agent.accountList[0], 0, agent, v) { it }
        assertFalse(ProviderMenu.Item.UseFirst in first)
        assertEquals(ProviderMenu.Item.MoveUp(true), first.first())
        assertFalse(ProviderMenu.Item.AddAccount in first)
        // One account: no moves, no Use first.
        val one = provider("codex", "codex", "a@example.com")
        assertTrue(ProviderMenu.accountItems(one, 0, one, v) { it }.none { it == ProviderMenu.Item.UseFirst || it is ProviderMenu.Item.MoveUp })
    }

    /** The web's `showsAccounts` (web/ProviderAccounts.tsx): Codex and Antigravity signed in with a subscription show
     *  account rows, one account or several; an API key keeps the provider card; other kinds never. */
    @Test fun showsAccounts() {
        assertTrue(codex.showsAccounts)
        assertTrue(provider("codex", "codex").showsAccounts)
        assertTrue(provider("antigravity", "antigravity").showsAccounts)
        assertFalse(provider("codex", "codex").copy(status = "Ready (API key)").showsAccounts)
        assertFalse(provider("codex", "codex").copy(status = "uses an api key").showsAccounts)
        // Several accounts: rows, even when the agent's own status names a key.
        assertTrue(codex.copy(status = "API key").showsAccounts)
        assertFalse(provider("openrouter", "openrouter").showsAccounts)
        assertFalse(provider("claude", "claude").showsAccounts)
        // One sign-in: one row, the provider itself.
        assertEquals(listOf("codex"), provider("codex", "codex").accountRows.map { it.id })
        assertEquals(listOf("codex", "codex-3"), codex.accountRows.map { it.id })
    }

    /** In use: the first account in order that is ready and not at a limit; the badge of each row. */
    @Test fun inUseAndBadges() {
        val limited = provider("codex", "codex", "a@example.com").copy(limitedUntil = 2_000.0)
        val ready = provider("codex-3", "codex", "b@example.com")
        val off = provider("codex-4", "codex").copy(ready = false)
        val agent = codex.copy(accounts = listOf(limited, ready, off))
        assertEquals("codex-3", SettingsRules.inUseId(agent, 1_000.0))
        assertEquals(SettingsRules.RowBadge("Limited", bad = true, strong = false), SettingsRules.accountRowBadge(limited, false, 1_000.0))
        assertEquals(SettingsRules.RowBadge("In use", bad = false, strong = true), SettingsRules.accountRowBadge(ready, true, 1_000.0))
        assertEquals("Ready", SettingsRules.accountRowBadge(ready, false, 1_000.0).text)
        assertEquals("Not ready", SettingsRules.accountRowBadge(off, false, 1_000.0).text)
        // After the limit: the first one is in use again.
        assertEquals("codex", SettingsRules.inUseId(agent, 3_000.0))
    }

    @Test fun decodesThePlan() {
        val p = json.decodeFromString(ProviderUsage.serializer(), """{"id":"codex","kind":"codex","name":"OpenAI Codex","ready":true,"status":"","plan":"ChatGPT Plus"}""")
        assertEquals("ChatGPT Plus", p.plan)
    }
}
