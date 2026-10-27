import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { assertFails, assertSucceeds, initializeTestEnvironment, RulesTestEnvironment } from "@firebase/rules-unit-testing";
import { PROJECT_ID } from "../support/emulator";

let env: RulesTestEnvironment;
const path = "alerts/medical-alert/medical/info";
const as = (uid: string, claims: Record<string, unknown> = {}) => env.authenticatedContext(uid, claims).firestore();
const owner = () => as("owner", { role: "survivor" });
const trusted = () => as("viewer"); // New-role accounts need no custom claims.
const admin = () => as("admin", { role: "admin", firebase: { sign_in_provider: "password", sign_in_second_factor: "totp" } });
beforeAll(async () => { env = await initializeTestEnvironment({ projectId: PROJECT_ID,
    firestore: { rules: readFileSync(resolve(__dirname, "../../../firebase/firestore.rules"), "utf8") } }); });
beforeEach(async () => {
    await env.clearFirestore();
    await env.withSecurityRulesDisabled(async (ctx) => {
        const db = ctx.firestore();
        await db.doc("users/viewer").set({ role: "trusted" });
        await db.doc("pairings/owner:viewer").set({ survivorUid: "owner", trustedUid: "viewer", status: "accepted" });
        await db.doc("alerts/medical-alert").set({ survivorUid: "owner", recipientUids: ["viewer"], status: "active" });
        await db.doc(path).set({ allergies: "test allergy", notes: "test note" });
    });
});
afterAll(async () => { await env.cleanup(); });
it("allows the owner, explicitly paired recipient and MFA admin while active", async () => {
    await assertSucceeds(owner().doc(path).get());
    await assertSucceeds(trusted().doc(path).get());
    await assertSucceeds(admin().doc(path).get());
});
it("denies anonymous, unrelated users and admins without MFA", async () => {
    await assertFails(env.unauthenticatedContext().firestore().doc(path).get());
    await assertFails(as("stranger", { role: "trusted" }).doc(path).get());
    await assertFails(as("admin", { role: "admin" }).doc(path).get());
});
it("denies a removed pairing even when the alert recipient list is stale", async () => {
    await env.withSecurityRulesDisabled(async (ctx) => { await ctx.firestore().doc("pairings/owner:viewer").delete(); });
    await assertFails(trusted().doc(path).get());
});
it("denies a pending pairing", async () => {
    await env.withSecurityRulesDisabled(async (ctx) => { await ctx.firestore().doc("pairings/owner:viewer").update({ status: "pending" }); });
    await assertFails(trusted().doc(path).get());
});
it("denies a stored role downgrade despite stale trusted claims", async () => {
    await env.withSecurityRulesDisabled(async (ctx) => { await ctx.firestore().doc("users/viewer").update({ role: "survivor" }); });
    await assertFails(as("viewer", { role: "trusted" }).doc(path).get());
});
it.each(["resolved", "cancelled", "unknown"])("denies all medical reads when status is %s", async (status) => {
    await env.withSecurityRulesDisabled(async (ctx) => { await ctx.firestore().doc("alerts/medical-alert").update({ status }); });
    await assertFails(owner().doc(path).get());
    await assertFails(trusted().doc(path).get());
    await assertFails(admin().doc(path).get());
});
it("denies all client writes including the owner and admin", async () => {
    for (const db of [owner(), trusted(), admin()]) {
        await assertFails(db.doc(path).set({ allergies: "replaced" }));
        await assertFails(db.doc(path).delete());
    }
});
it("does not grant access to private profiles or notes", async () => {
    await assertFails(trusted().doc("privateProfiles/owner").get());
    await assertFails(admin().doc("notes/private-note").get());
    await assertFails(trusted().collection("alerts/medical-alert/medical").get());
});
