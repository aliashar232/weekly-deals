import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { checkEnvironment, parseArgs, planSync, validateCatalog } from "../../scripts/seedCatalog";

/** The seed's checks mirror validDeal() in firebase/firestore.rules (backlog #53). */
describe("catalog seed validation", () => {
  const good = { asin: "B0BS1QCFHX", name: "Headphones", unit: "Wireless", category: "Electronics", description: "" };

  it("accepts the committed catalog.json", () => {
    const catalog = JSON.parse(readFileSync(resolve(__dirname, "../../scripts/catalog.json"), "utf8"));
    expect(validateCatalog(catalog).length).toBeGreaterThan(0);
  });

  it("rejects an empty catalogue", () => {
    expect(() => validateCatalog([])).toThrow("non-empty");
  });

  it("rejects a bad or duplicate ASIN", () => {
    expect(() => validateCatalog([{ ...good, asin: "b0bs1qcfhx" }])).toThrow("asin");
    expect(() => validateCatalog([good, good])).toThrow("duplicate");
  });

  it("rejects a missing name or category", () => {
    expect(() => validateCatalog([{ ...good, name: "" }])).toThrow("name");
    expect(() => validateCatalog([{ ...good, category: "" }])).toThrow("category");
  });

  it("drops fields the rules would reject, such as a price", () => {
    expect(validateCatalog([{ ...good, priceCents: 999 }])).toEqual([good]);
  });
});

describe("catalog seed arguments and safety checks", () => {
  it("defaults to the demo emulator project", () => {
    expect(parseArgs([])).toEqual({ projectId: "demo-deals", live: false, confirm: false, prune: false });
  });

  it("needs a typed-out project for --live", () => {
    expect(() => parseArgs(["--live"])).toThrow("--project");
    expect(parseArgs(["--live", "--project", "team-project", "--confirm"]))
      .toEqual({ projectId: "team-project", live: true, confirm: true, prune: false });
  });

  it("rejects --confirm or --prune without --live, and unknown flags", () => {
    expect(() => parseArgs(["--confirm"])).toThrow("only apply with --live");
    expect(() => parseArgs(["--prune"])).toThrow("only apply with --live");
    expect(() => parseArgs(["--force"])).toThrow("Unknown argument");
  });

  it("never runs with a key file", () => {
    const live = parseArgs(["--live", "--project", "team-project"]);
    expect(() => checkEnvironment(live, { GOOGLE_APPLICATION_CREDENTIALS: "key.json" })).toThrow("key file");
    expect(() => checkEnvironment(parseArgs([]), {
      FIRESTORE_EMULATOR_HOST: "127.0.0.1:8080",
      GOOGLE_APPLICATION_CREDENTIALS: "key.json",
    })).toThrow("key file");
  });

  it("keeps live runs away from the emulator and demo ids", () => {
    const live = parseArgs(["--live", "--project", "team-project"]);
    expect(() => checkEnvironment(live, {})).not.toThrow();
    expect(() => checkEnvironment(live, { FIRESTORE_EMULATOR_HOST: "127.0.0.1:8080" })).toThrow("emulator");
    expect(() => checkEnvironment(parseArgs(["--live", "--project", "demo-deals"]), {})).toThrow("demo-");
  });

  it("keeps emulator runs on a local emulator and a demo- id", () => {
    expect(() => checkEnvironment(parseArgs([]), { FIRESTORE_EMULATOR_HOST: "127.0.0.1:8080" })).not.toThrow();
    expect(() => checkEnvironment(parseArgs([]), {})).toThrow("FIRESTORE_EMULATOR_HOST");
    expect(() => checkEnvironment(parseArgs([]), { FIRESTORE_EMULATOR_HOST: "example.com:8080" }))
      .toThrow("FIRESTORE_EMULATOR_HOST");
    expect(() => checkEnvironment(parseArgs(["--project", "team-project"]), { FIRESTORE_EMULATOR_HOST: "127.0.0.1:8080" }))
      .toThrow("demo-");
  });
});

describe("catalog sync plan", () => {
  const a = { asin: "B000000001", name: "A", unit: "", category: "Home", description: "" };
  const b = { asin: "B000000002", name: "B", unit: "", category: "Home", description: "" };

  it("adds new products, changes edited or reordered ones and leaves the rest", () => {
    const existing = new Map<string, Record<string, unknown>>([
      [a.asin, { ...a, sortOrder: 2, updatedAt: "old" }],
      [b.asin, { ...b, sortOrder: 2, updatedAt: "old" }],
    ]);
    const c = { ...a, asin: "B000000003", name: "C" };

    const plan = planSync([a, b, c], existing, false);

    expect(plan.change.map((d) => d.asin)).toEqual([a.asin]);
    expect(plan.unchanged).toEqual([b.asin]);
    expect(plan.add).toEqual([{ ...c, sortOrder: 3 }]);
  });

  it("keeps documents missing from the file unless pruning", () => {
    const existing = new Map<string, Record<string, unknown>>([["milk", { name: "Milk", priceCents: 249 }]]);

    expect(planSync([a], existing, false)).toMatchObject({ remove: [], kept: ["milk"] });
    expect(planSync([a], existing, true)).toMatchObject({ remove: ["milk"], kept: [] });
  });
});
