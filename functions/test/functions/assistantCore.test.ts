import { assistantPrompt, generateAssistantAnswer, nextQuota, parseAssistantInput } from "../../src/assistantCore";

describe("assistant privacy boundary", () => {
  it("accepts only fixed help topics and rejects raw private input and extra context", () => {
    expect(parseAssistantInput({ mode: "guide", topic: "pairing" })).toEqual({ mode: "guide", topic: "pairing" });
    expect(() => parseAssistantInput({ mode: "guide", question: "private" })).toThrow();
    expect(() => parseAssistantInput({ mode: "guide", topic: "pairing", notes: "private" })).toThrow();
    expect(() => parseAssistantInput({ mode: "guide", topic: "__proto__" })).toThrow();
  });
  it("limits shopping input and rejects obvious personal information", () => {
    for (const question of ["", "a".repeat(401), "my pin 123456", "email person@example.test"]) {
      expect(() => parseAssistantInput({ mode: "shopping", question })).toThrow();
    }
    expect(parseAssistantInput({ mode: "shopping", question: "  Compare wired and wireless headphones  " })).toEqual({ mode: "shopping", question: "Compare wired and wireless headphones" });
    expect(() => parseAssistantInput({ mode: "shopping", question: "Headphones", history: [] })).toThrow();
  });
  it("builds private prompts solely from server-owned facts and a fixed topic", () => {
    const prompt = assistantPrompt({ mode: "guide", topic: "pairing" });
    expect(prompt.question).toContain("pair");
    expect(prompt.system).toContain("cannot act");
  });
});

describe("free-use bounds", () => {
  it("enforces both user and global limits and a cooldown", () => {
    expect(() => nextQuota({ count: 6 }, {}, 50_000)).toThrow("quota-exceeded");
    expect(() => nextQuota({}, { count: 40 }, 50_000)).toThrow("quota-exceeded");
    expect(() => nextQuota({ lastAt: 45_000 }, {}, 50_000)).toThrow("quota-exceeded");
    expect(nextQuota({}, {}, 50_000)).toEqual({ user: { count: 1, lastAt: 50_000 }, total: { count: 1 } });
  });
  it("keeps the key in a header and sends no tools, history or user identity", async () => {
    const fetcher = jest.fn().mockResolvedValue({ ok: true, json: async () => ({ candidates: [{ content: { parts: [{ text: "A concise reply" }] } }] }) });
    await expect(generateAssistantAnswer({ mode: "guide", topic: "privacy" }, "test-secret", fetcher)).resolves.toBe("A concise reply");
    const [url, request] = fetcher.mock.calls[0];
    expect(url).not.toContain("test-secret");
    expect(request.headers["x-goog-api-key"]).toBe("test-secret");
    const body = JSON.parse(request.body);
    expect(body.tools).toBeUndefined();
    expect(body.contents).toHaveLength(1);
    expect(request.body).not.toContain("test-secret");
  });
  it("does not leak a provider error body and handles empty responses", async () => {
    await expect(generateAssistantAnswer({ mode: "guide", topic: "notes" }, "key", jest.fn().mockResolvedValue({ ok: false, status: 429 }))).rejects.toThrow("quota-exceeded");
    await expect(generateAssistantAnswer({ mode: "guide", topic: "notes" }, "key", jest.fn().mockResolvedValue({ ok: true, json: async () => ({}) }))).rejects.toThrow("provider-unavailable");
  });
});
