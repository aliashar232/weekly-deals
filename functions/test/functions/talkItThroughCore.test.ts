import {
  containsPersonalInfo, generateTalkReply, GROQ_URL, MAX_TURNS, nextTalkQuota, parseTalkInput, plainText, SYSTEM_PROMPT,
  USER_DAILY_LIMIT, GLOBAL_DAILY_LIMIT,
} from "../../src/talkItThroughCore";

const user = (text: string) => ({ fromUser: true, text });
const bot = (text: string) => ({ fromUser: false, text });

describe("talk it through input boundary", () => {
  it("accepts a bounded history that ends with the person's message", () => {
    expect(parseTalkInput({ turns: [user(" Is this normal? ")] })).toEqual([user("Is this normal?")]);
    expect(parseTalkInput({ turns: [user("hi"), bot("Hello"), user("He checks my phone")] })).toHaveLength(3);
  });
  it("rejects extra fields, wrong shapes, too many turns and a trailing assistant turn", () => {
    for (const raw of [
      null, [], "text", {}, { turns: [] }, { turns: [user("hi")], uid: "x" },
      { turns: [{ fromUser: true, text: "hi", role: "system" }] },
      { turns: [{ fromUser: "yes", text: "hi" }] },
      { turns: [user("   ")] },
      { turns: [user("hi"), bot("Hello")] },
      { turns: Array.from({ length: MAX_TURNS + 1 }, (_, i) => (i % 2 === 0 ? user("m") : bot("r"))) },
      { turns: [user("a".repeat(601))] },
    ]) expect(() => parseTalkInput(raw)).toThrow("invalid-input");
  });
  it("rejects identifying details in the person's messages", () => {
    for (const text of ["email me at a@b.ca", "call 780-555-1234", "I live at 123 Main Street", "T5J 4P6", "pin 123456"]) {
      expect(containsPersonalInfo(text)).toBe(true);
      expect(() => parseTalkInput({ turns: [user(text)] })).toThrow("personal-information");
    }
    expect(containsPersonalInfo("He gets angry when I see my sister")).toBe(false);
  });
  it("trims long earlier replies instead of rejecting them", () => {
    const [first] = parseTalkInput({ turns: [bot("r".repeat(5000)), user("ok")] });
    expect(first.text).toHaveLength(1800);
  });
});

describe("talk it through limits and provider call", () => {
  it("enforces per-account and global daily caps and a cooldown", () => {
    expect(() => nextTalkQuota({ count: USER_DAILY_LIMIT }, {}, 50_000)).toThrow("quota-exceeded");
    expect(() => nextTalkQuota({}, { count: GLOBAL_DAILY_LIMIT }, 50_000)).toThrow("quota-exceeded");
    expect(() => nextTalkQuota({ lastAt: 49_000 }, {}, 50_000)).toThrow("quota-exceeded");
    expect(nextTalkQuota({}, {}, 50_000)).toEqual({ user: { count: 1, lastAt: 50_000 }, total: { count: 1 } });
  });
  it("sends the server-owned system prompt and the turns, with the key only in a header", async () => {
    const fetcher = jest.fn().mockResolvedValue({ ok: true, json: async () => ({ choices: [{ message: { content: "<think>x</think>**I hear you.**" } }] }) });
    await expect(generateTalkReply([user("hi"), bot("Hello"), user("help")], "test-secret", fetcher)).resolves.toBe("I hear you.");
    const [url, request] = fetcher.mock.calls[0];
    expect(url).toBe(GROQ_URL);
    expect(request.headers.Authorization).toBe("Bearer test-secret");
    const body = JSON.parse(request.body);
    expect(body.messages[0]).toEqual({ role: "system", content: SYSTEM_PROMPT });
    expect(body.messages.slice(1).map((m: { role: string }) => m.role)).toEqual(["user", "assistant", "user"]);
    expect(body.tools).toBeUndefined();
    expect(request.body).not.toContain("test-secret");
  });
  it("keeps the safety rules and verified numbers in the prompt", () => {
    for (const text of ["911", "310-1818", "Legal Aid Alberta", "Never invent"]) expect(SYSTEM_PROMPT).toContain(text);
  });
  it("does not leak a provider error body and handles empty replies", async () => {
    await expect(generateTalkReply([user("hi")], "key", jest.fn().mockResolvedValue({ ok: false, status: 429 }))).rejects.toThrow("quota-exceeded");
    await expect(generateTalkReply([user("hi")], "key", jest.fn().mockResolvedValue({ ok: false, status: 500 }))).rejects.toThrow("provider-unavailable");
    await expect(generateTalkReply([user("hi")], "key", jest.fn().mockResolvedValue({ ok: true, json: async () => ({ choices: [] }) }))).rejects.toThrow("provider-unavailable");
    await expect(generateTalkReply([user("hi")], " ", jest.fn())).rejects.toThrow("not-configured");
  });
  it("turns Markdown into plain chat text", () => {
    expect(plainText("## Steps\n- **Pack** a bag\n\n\n\nDone")).toBe("Steps\n• Pack a bag\n\nDone");
  });
});
