import XCTest
@testable import Taskdesk

/// One provider per agent (server/providers.ts baseIdOf, foldAccounts): a task on one of an agent's accounts shows as
/// the agent, the accounts decode under it, and Use first builds the order the server takes.
final class ProviderAccountsTests: XCTestCase {
    private func provider(_ id: String, kind: String, ready: Bool = true, email: String? = nil) -> ProviderUsage {
        ProviderUsage(id: id, kind: kind, name: id, email: email, ready: ready, status: "ok")
    }

    private var codex: ProviderUsage {
        var p = provider("codex", kind: "codex")
        p.accounts = [provider("codex", kind: "codex", email: "a@example.com"), provider("codex-3", kind: "codex", email: "b@example.com")]
        p.accountIds = ["codex", "codex-3"]
        return p
    }

    func testAgentOfAnAccount() {
        let list = [provider("claude", kind: "claude"), codex, provider("openrouter", kind: "openrouter")]
        XCTAssertEqual(ProviderUsage.agent(of: "codex-3", in: list)?.id, "codex")
        XCTAssertEqual(ProviderUsage.agentId(of: "codex-3", in: list), "codex")
        XCTAssertEqual(ProviderUsage.agentId(of: "codex", in: list), "codex")
        XCTAssertEqual(ProviderUsage.agentId(of: "openrouter", in: list), "openrouter")
        // Not here (yet): the id itself, no agent.
        XCTAssertNil(ProviderUsage.agent(of: "antigravity-2", in: list))
        XCTAssertEqual(ProviderUsage.agentId(of: "antigravity-2", in: list), "antigravity-2")
    }

    func testDecodesAccountsUnderTheAgent() throws {
        let json = """
        {"id":"codex","kind":"codex","name":"OpenAI Codex","ready":true,"status":"Ready","accountIds":["codex","codex-2"],
         "accountOrder":["codex-2"],
         "accounts":[{"id":"codex-2","kind":"codex","name":"OpenAI Codex 2","ready":true,"status":"Ready","email":"b@example.com",
                      "usage":[{"group":"Codex","window":"5h","pct":12}]},
                     {"id":"codex","kind":"codex","name":"OpenAI Codex","ready":false,"status":"Signed out","limitedUntil":5}]}
        """
        let p = try JSONDecoder().decode(ProviderUsage.self, from: Data(json.utf8))
        XCTAssertEqual(p.accountIds, ["codex", "codex-2"])
        XCTAssertEqual(p.accountList.map(\.id), ["codex-2", "codex"])
        XCTAssertEqual(p.accountList[0].usage?.first?.pct, 12)
        XCTAssertEqual(p.accountList[1].limitedUntil, 5)
        // One account: no list under it.
        let one = try JSONDecoder().decode(ProviderUsage.self, from: Data(#"{"id":"x","kind":"codex","name":"X","ready":true,"status":""}"#.utf8))
        XCTAssertTrue(one.accountList.isEmpty)
    }

    func testUseFirstOrderAndMenus() {
        var agent = codex
        agent.accountOrder = ["codex", "gone"]
        XCTAssertEqual(ProviderMenu.useFirstOrder(agent, first: "codex-3", me: nil), ["codex-3", "codex"])
        let v = AccountMenu.Viewer(multiplayer: false, me: nil, admin: false)
        // No card of the agent: each account row carries Move up / down, Use first and the agent's items.
        let second = ProviderMenu.accountItems(agent.accountList[1], pos: 1, agent: agent, viewer: v, personName: { $0 }, adds: true)
        XCTAssertEqual(Array(second.prefix(3)), [.moveUp(disabled: false), .moveDown(disabled: true), .useFirst])
        XCTAssertTrue(second.contains(.remove))
        XCTAssertTrue(second.contains(.edit))
        XCTAssertTrue(second.contains(.addAccount))
        let first = ProviderMenu.accountItems(agent.accountList[0], pos: 0, agent: agent, viewer: v, personName: { $0 })
        XCTAssertFalse(first.contains(.useFirst))
        XCTAssertEqual(first.first, .moveUp(disabled: true))
        XCTAssertFalse(first.contains(.addAccount))
        // One account: no moves, no Use first.
        let one = provider("codex", kind: "codex", email: "a@example.com")
        XCTAssertFalse(ProviderMenu.accountItems(one, pos: 0, agent: one, viewer: v, personName: { $0 }).contains(where: { $0 == .useFirst || $0 == .moveUp(disabled: true) }))
    }

    /// The web's `showsAccounts` (web/ProviderAccounts.tsx): Codex and Antigravity signed in with a subscription show
    /// account rows, one account or several; an API key keeps the provider card; other kinds never.
    func testShowsAccounts() {
        XCTAssertTrue(codex.showsAccounts)
        XCTAssertTrue(provider("codex", kind: "codex").showsAccounts)
        XCTAssertTrue(provider("antigravity", kind: "antigravity").showsAccounts)
        var key = provider("codex", kind: "codex")
        key.status = "Ready (API key)"
        XCTAssertFalse(key.showsAccounts)
        key.status = "uses an api key"
        XCTAssertFalse(key.showsAccounts)
        // Several accounts: rows, even when the agent's own status names a key.
        var many = codex
        many.status = "API key"
        XCTAssertTrue(many.showsAccounts)
        XCTAssertFalse(provider("openrouter", kind: "openrouter").showsAccounts)
        XCTAssertFalse(provider("claude", kind: "claude").showsAccounts)
        // One sign-in: one row, the provider itself.
        XCTAssertEqual(provider("codex", kind: "codex").accountRows.map(\.id), ["codex"])
        XCTAssertEqual(codex.accountRows.map(\.id), ["codex", "codex-3"])
    }

    /// In use: the first account in order that is ready and not at a limit; the badge of each row.
    func testInUseAndBadges() {
        var agent = codex
        var limited = provider("codex", kind: "codex", email: "a@example.com")
        limited.limitedUntil = 2_000
        agent.accounts = [limited, provider("codex-3", kind: "codex", email: "b@example.com"), provider("codex-4", kind: "codex", ready: false)]
        XCTAssertEqual(agent.inUseId(now: 1_000), "codex-3")
        XCTAssertEqual(ProviderUsage.accountBadge(limited, inUse: false, now: 1_000).text, "Limited")
        XCTAssertTrue(ProviderUsage.accountBadge(limited, inUse: false, now: 1_000).bad)
        let use = ProviderUsage.accountBadge(agent.accounts![1], inUse: true, now: 1_000)
        XCTAssertEqual(use.text, "In use")
        XCTAssertTrue(use.strong)
        XCTAssertEqual(ProviderUsage.accountBadge(agent.accounts![1], inUse: false, now: 1_000).text, "Ready")
        XCTAssertEqual(ProviderUsage.accountBadge(agent.accounts![2], inUse: false, now: 1_000).text, "Not ready")
        // After the limit: the first one is in use again.
        XCTAssertEqual(agent.inUseId(now: 3_000), "codex")
    }

    func testDecodesThePlan() throws {
        let p = try JSONDecoder().decode(ProviderUsage.self, from: Data(#"{"id":"codex","kind":"codex","name":"OpenAI Codex","ready":true,"status":"","plan":"ChatGPT Plus"}"#.utf8))
        XCTAssertEqual(p.plan, "ChatGPT Plus")
    }
}
