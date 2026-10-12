import { decideAdminAccess, hasSecondFactor, mfaRequiredFromConfig } from "../../src/adminGate";

describe("adminGate (pure)", () => {
  it("detects a second factor only from a non-empty firebase.sign_in_second_factor string", () => {
    expect(hasSecondFactor({ firebase: { sign_in_second_factor: "totp" } })).toBe(true);
    expect(hasSecondFactor({ firebase: { sign_in_second_factor: "phone" } })).toBe(true);
    expect(hasSecondFactor({ firebase: { sign_in_second_factor: "" } })).toBe(false);
    expect(hasSecondFactor({ firebase: { sign_in_second_factor: true } })).toBe(false);
    expect(hasSecondFactor({ firebase: {} })).toBe(false);
    expect(hasSecondFactor({ firebase: null })).toBe(false);
    expect(hasSecondFactor({})).toBe(false);
    expect(hasSecondFactor(undefined)).toBe(false);
  });

  it("treats a missing doc, a missing field or anything but false as MFA required", () => {
    expect(mfaRequiredFromConfig(undefined)).toBe(true);
    expect(mfaRequiredFromConfig({})).toBe(true);
    expect(mfaRequiredFromConfig({ mfaRequired: true })).toBe(true);
    expect(mfaRequiredFromConfig({ mfaRequired: "false" })).toBe(true);
    expect(mfaRequiredFromConfig({ mfaRequired: 0 })).toBe(true);
    expect(mfaRequiredFromConfig({ mfaRequired: false })).toBe(false);
  });

  it("allows an admin with a second factor whether or not MFA is required", () => {
    const token = { role: "admin", firebase: { sign_in_second_factor: "totp" } };
    expect(decideAdminAccess(token, true)).toBe("allowed");
    expect(decideAdminAccess(token, false)).toBe("allowed");
  });

  it("denies an admin without a second factor only when MFA is required", () => {
    const token = { role: "admin", firebase: { sign_in_provider: "password" } };
    expect(decideAdminAccess(token, true)).toBe("mfa-required");
    expect(decideAdminAccess(token, false)).toBe("allowed");
  });

  it("never allows a non-admin, even with a second factor", () => {
    for (const role of ["survivor", "trusted", undefined, "Admin"]) {
      const token = { role, firebase: { sign_in_second_factor: "totp" } };
      expect(decideAdminAccess(token, true)).toBe("not-admin");
      expect(decideAdminAccess(token, false)).toBe("not-admin");
    }
    expect(decideAdminAccess(undefined, false)).toBe("not-admin");
  });
});
