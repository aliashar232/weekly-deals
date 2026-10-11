import { deleteApp } from "firebase/app";
import { signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { adminDb, clearEmulators, client, Client, expectCallableError, signInAs } from "../support/emulator";

let owner: Client;
let trusted: Client;
let stranger: Client;
let admin: Client;
beforeAll(() => {
  // Calls within one millisecond must still have independent Auth sessions.
  const clock = jest.spyOn(Date, "now").mockReturnValue(1_700_000_000_000);
  try {
    owner = client(); trusted = client(); stranger = client(); admin = client();
    expect(new Set([owner, trusted, stranger, admin].map((c) => c.app.name)).size).toBe(4);
    expect(new Set([owner, trusted, stranger, admin].map((c) => c.auth)).size).toBe(4);
  } finally { clock.mockRestore(); }
});
beforeEach(async () => {
  await Promise.all([owner, trusted, stranger, admin].map((c) => signOut(c.auth)));
  await clearEmulators();
});
afterAll(async () => { await Promise.all([owner, trusted, stranger, admin].map((c) => deleteApp(c.app))); });

describe("selected profile sharing", () => {
  it("uploads only selected fields, replaces deselected fields, and revokes an empty profile", async () => {
    const uid = await signInAs(owner, "owner", "survivor");
    const trustedUid = await signInAs(trusted, "trusted", "trusted");
    await signInAs(stranger, "stranger", "trusted");
    await adminDb().collection("pairings").doc("accepted").set({ survivorUid: uid, trustedUid, status: "accepted" });
    const publish = httpsCallable(owner.functions, "publishSharedProfile");
    const read = httpsCallable(trusted.functions, "listSharedProfiles");
    await publish({ fields: { situationSummary: "Shared situation", documentsToGather: "Shared list" } });
    const stored = (await adminDb().collection("sharedProfiles").doc(uid).get()).data();
    expect(stored?.fields).toEqual({ situationSummary: "Shared situation", documentsToGather: "Shared list" });
    expect(stored?.fields.medicalInfo).toBeUndefined();
    expect((await read()).data).toEqual({ profiles: [{ ownerUid: uid, fields: stored?.fields }] });
    expect((await httpsCallable(stranger.functions, "listSharedProfiles")()).data).toEqual({ profiles: [] });
    await publish({ fields: { documentsToGather: "Updated list" } });
    expect((await read()).data).toEqual({ profiles: [{ ownerUid: uid, fields: { documentsToGather: "Updated list" } }] });
    await publish({ fields: {} });
    expect((await read()).data).toEqual({ profiles: [] });
    expect((await adminDb().collection("sharedProfiles").doc(uid).get()).exists).toBe(false);
  });

  it("requires sign-in and correct role; clients cannot choose an owner or recipients", async () => {
    await expectCallableError(httpsCallable(owner.functions, "publishSharedProfile")({ fields: {} }), "unauthenticated");
    await signInAs(owner, "owner", "survivor");
    await signInAs(trusted, "trusted", "trusted");
    await signInAs(admin, "admin", "admin");
    await expectCallableError(httpsCallable(trusted.functions, "publishSharedProfile")({ fields: {} }), "permission-denied");
    await expectCallableError(httpsCallable(owner.functions, "listSharedProfiles")(), "permission-denied");
    await expectCallableError(httpsCallable(admin.functions, "listSharedProfiles")(), "permission-denied");
    for (const data of [{ fields: { unexpected: "private" } }, { fields: { medicalInfo: 42 } },
      { fields: { situationSummary: "x".repeat(4001) } }, { fields: {}, ownerUid: "other" }, { fields: {}, allowedUids: ["other"] }]) {
      await expectCallableError(httpsCallable(owner.functions, "publishSharedProfile")(data), "invalid-argument");
    }
  });

  it("pending and revoked pairings cannot read profiles", async () => {
    const uid = await signInAs(owner, "owner", "survivor");
    const trustedUid = await signInAs(trusted, "trusted", "trusted");
    const pairing = adminDb().collection("pairings").doc("pairing");
    await httpsCallable(owner.functions, "publishSharedProfile")({ fields: { situationSummary: "Shared" } });
    for (const status of ["pending", "accepted", "revoked"]) {
      await pairing.set({ survivorUid: uid, trustedUid, status });
      const result = (await httpsCallable(trusted.functions, "listSharedProfiles")()).data as { profiles: unknown[] };
      expect(result.profiles).toHaveLength(status === "accepted" ? 1 : 0);
    }
  });
});
