/**
 * Loads the hand-picked Amazon.ca catalogue (backlog #53) from scripts/catalog.json into the
 * `shoppingCatalog` collection. Each product is stored as shoppingCatalog/{asin}, with no price: the cover shows
 * "See today's price" and Amazon shows the live one. Keep the file in the order the cover
 * should list it.
 *
 * Emulator (default): refuses anything but a local Firestore emulator and a `demo-` project id,
 * and makes the collection match the file exactly.
 *   FIRESTORE_EMULATOR_HOST=127.0.0.1:8080 npm run seed-catalog
 *
 * Real project (--live): signs in with your own Google account, never a key file. It is a dry
 * run that only prints the plan until --confirm is added, and it removes documents that are not
 * in the file only with --prune. The separate shoppingCatalog collection leaves older builds and their priced deals untouched.
 *   gcloud auth application-default login
 *   npm run seed-catalog -- --live --project <project-id>              (dry run)
 *   npm run seed-catalog -- --live --project <project-id> --confirm    (writes)
 */
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { initializeApp } from "firebase-admin/app";
import { FieldValue, getFirestore } from "firebase-admin/firestore";

const LOCAL_HOSTS = new Set(["127.0.0.1", "localhost", "[::1]", "::1"]);
const CATALOG_FILE = resolve(__dirname, "catalog.json");
const ASIN = /^[A-Z0-9]{10}$/;
const COMPARED_FIELDS = ["asin", "name", "unit", "category", "description", "imageUrl", "sampleDiscountPercent", "sortOrder"] as const;

export interface CatalogEntry {
  asin: string;
  name: string;
  unit: string;
  category: string;
  description: string;
  imageUrl?: string;
  sampleDiscountPercent?: number;
}

export interface SeedOptions {
  projectId: string;
  live: boolean;
  confirm: boolean;
  prune: boolean;
}

/** A catalogue entry as stored, minus the server timestamp. */
export type DealDocument = CatalogEntry & { sortOrder: number };

export interface SyncPlan {
  add: DealDocument[];
  change: DealDocument[];
  unchanged: string[];
  remove: string[];
  /** In Firestore but not in the file, kept because --prune was not given. */
  kept: string[];
}

export function parseArgs(argv: string[]): SeedOptions {
  const options: SeedOptions = { projectId: "demo-deals", live: false, confirm: false, prune: false };
  let projectGiven = false;
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === "--project") {
      options.projectId = argv[++i] ?? "";
      projectGiven = true;
    } else if (arg === "--live") options.live = true;
    else if (arg === "--confirm") options.confirm = true;
    else if (arg === "--prune") options.prune = true;
    else throw new Error(`Unknown argument: ${arg}`);
  }
  if (options.live && (!projectGiven || options.projectId.length === 0)) {
    throw new Error("--live needs --project <project-id>, so the target is always typed out.");
  }
  if (!options.live && (options.confirm || options.prune)) {
    throw new Error("--confirm and --prune only apply with --live; the emulator seed always writes and prunes.");
  }
  return options;
}

function isLocalHost(hostAndPort: string | undefined): boolean {
  if (!hostAndPort) return false;
  const host = hostAndPort.startsWith("[") ? hostAndPort.slice(0, hostAndPort.indexOf("]") + 1) : hostAndPort.split(":")[0];
  return LOCAL_HOSTS.has(host);
}

/** Every check must pass, or nothing is read or written. */
export function checkEnvironment(options: SeedOptions, env: NodeJS.ProcessEnv): void {
  if (env.GOOGLE_APPLICATION_CREDENTIALS) {
    throw new Error("Refusing to run: unset GOOGLE_APPLICATION_CREDENTIALS; use your own login, never a key file.");
  }
  if (options.live) {
    if (env.FIRESTORE_EMULATOR_HOST) {
      throw new Error("Refusing to run: unset FIRESTORE_EMULATOR_HOST, or the live seed would write to the emulator.");
    }
    if (options.projectId.startsWith("demo-")) {
      throw new Error("Refusing to run: a demo- project id only exists in the emulator; drop --live.");
    }
    return;
  }
  if (!isLocalHost(env.FIRESTORE_EMULATOR_HOST)) {
    throw new Error("Refusing to run: set FIRESTORE_EMULATOR_HOST to a local emulator address (e.g. 127.0.0.1:8080).");
  }
  if (!options.projectId.startsWith("demo-")) {
    throw new Error("Refusing to run: without --live the project id must start with 'demo-'.");
  }
}

/** Same limits as validDeal() in firebase/firestore.rules. */
export function validateCatalog(entries: unknown): CatalogEntry[] {
  if (!Array.isArray(entries) || entries.length === 0) throw new Error("catalog.json must be a non-empty array.");
  const seen = new Set<string>();
  return entries.map((entry, index) => {
    const e = entry as Partial<CatalogEntry>;
    const where = `catalog.json entry ${index + 1}`;
    if (typeof e.asin !== "string" || !ASIN.test(e.asin)) throw new Error(`${where}: asin must be 10 upper-case letters or digits.`);
    if (seen.has(e.asin)) throw new Error(`${where}: duplicate asin ${e.asin}.`);
    seen.add(e.asin);
    if (typeof e.name !== "string" || e.name.length === 0 || e.name.length > 120) throw new Error(`${where}: name must be 1-120 characters.`);
    if (typeof e.unit !== "string" || e.unit.length > 60) throw new Error(`${where}: unit must be at most 60 characters.`);
    if (typeof e.category !== "string" || e.category.length === 0 || e.category.length > 30) {
      throw new Error(`${where}: category must be 1-30 characters.`);
    }
    if (typeof e.description !== "string" || e.description.length > 300) {
      throw new Error(`${where}: description must be at most 300 characters.`);
    }
    if (e.imageUrl !== undefined && (typeof e.imageUrl !== "string" || !/^https:\/\/(m\.media-amazon\.com|images-na\.ssl-images-amazon\.com|images-eu\.ssl-images-amazon\.com)\/images\/I\/[A-Za-z0-9+_.,%~-]+\.(jpg|jpeg|png|webp)$/.test(e.imageUrl))) {
      throw new Error(`${where}: imageUrl must be an Amazon product photo URL.`);
    }
    if (e.sampleDiscountPercent !== undefined && (!Number.isInteger(e.sampleDiscountPercent) || e.sampleDiscountPercent < 0 || e.sampleDiscountPercent > 80)) {
      throw new Error(`${where}: sampleDiscountPercent must be an integer from 0 to 80.`);
    }
    return { asin: e.asin, name: e.name, unit: e.unit, category: e.category, description: e.description,
      ...(e.imageUrl === undefined ? {} : { imageUrl: e.imageUrl }),
      ...(e.sampleDiscountPercent === undefined ? {} : { sampleDiscountPercent: e.sampleDiscountPercent }) };
  });
}

/** Works out what a sync would do, without touching Firestore. */
export function planSync(
  catalog: CatalogEntry[],
  existing: Map<string, Record<string, unknown>>,
  prune: boolean,
): SyncPlan {
  const plan: SyncPlan = { add: [], change: [], unchanged: [], remove: [], kept: [] };
  catalog.forEach((entry, index) => {
    const wanted: DealDocument = { ...entry, sortOrder: index + 1 };
    const current = existing.get(entry.asin);
    if (!current) plan.add.push(wanted);
    else if (COMPARED_FIELDS.some((field) => current[field] !== wanted[field])) plan.change.push(wanted);
    else plan.unchanged.push(entry.asin);
  });
  const inFile = new Set(catalog.map((entry) => entry.asin));
  for (const id of existing.keys()) {
    if (!inFile.has(id)) (prune ? plan.remove : plan.kept).push(id);
  }
  return plan;
}

function printPlan(projectId: string, plan: SyncPlan): void {
  console.log(`Catalogue plan for ${projectId}:`);
  plan.add.forEach((deal) => console.log(`  add     ${deal.asin}  ${deal.name}`));
  plan.change.forEach((deal) => console.log(`  change  ${deal.asin}  ${deal.name}`));
  plan.unchanged.forEach((id) => console.log(`  same    ${id}`));
  plan.remove.forEach((id) => console.log(`  remove  ${id}`));
  plan.kept.forEach((id) => console.log(`  keep    ${id}  (not in catalog.json; add --prune to remove)`));
}

async function main(): Promise<void> {
  const options = parseArgs(process.argv.slice(2));
  checkEnvironment(options, process.env);
  const catalog = validateCatalog(JSON.parse(readFileSync(CATALOG_FILE, "utf8")));
  initializeApp({ projectId: options.projectId });
  const db = getFirestore();
  const deals = db.collection("shoppingCatalog");

  const snapshot = await deals.get();
  const existing = new Map(snapshot.docs.map((doc) => [doc.id, doc.data()]));
  const plan = planSync(catalog, existing, options.live ? options.prune : true);
  printPlan(options.projectId, plan);

  if (options.live && !options.confirm) {
    console.log("Dry run: nothing was written. Rerun with --confirm to apply this plan.");
    return;
  }
  const writes = [...plan.add, ...plan.change];
  if (writes.length === 0 && plan.remove.length === 0) {
    console.log("Nothing to change.");
    return;
  }
  const batch = db.batch();
  writes.forEach((deal) => batch.set(deals.doc(deal.asin), { ...deal, updatedAt: FieldValue.serverTimestamp() }));
  plan.remove.forEach((id) => batch.delete(deals.doc(id)));
  await batch.commit();
  console.log(`Wrote ${writes.length} and removed ${plan.remove.length} products in shoppingCatalog/ on ${options.projectId}.`);
}

if (require.main === module) {
  main().catch((error: unknown) => {
    console.error(`Failed: ${error instanceof Error ? error.message : "unknown error"}`);
    process.exit(1);
  });
}
