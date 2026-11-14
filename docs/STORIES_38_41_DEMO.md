# Stories 38 and 41: manual demo

Medical Info and Safety Plan implementation and manual verification guide.

## Environment

Story 41 is entirely offline. Story 38's remote attachment requires this branch's updated `sendDistressAlert` / `resolveAlert` Functions and Firestore rules. No live Firebase service has been deployed. An older backend will not confirm medical attachment success.

For the medical demo, use only local Firebase emulators and fake data:

1. Start `npm.cmd run serve` from `functions` in a terminal. This builds the current local Functions and starts the normal development emulators; automated tests use separate ports. The development Firestore emulator loads the local rules file.
2. The committed Firebase settings target the live project. Build an emulator-only debug APK from a separate PowerShell terminal at the project root (the current ignored local.properties contains no Firebase overrides):

   ```powershell
   $env:JAVA_HOME = 'C:/Program Files/Android/Android Studio/jbr'
   $env:FIREBASE_PROJECT_ID = 'demo-deals'
   $env:FIREBASE_USE_EMULATOR = 'true'
   $env:FIREBASE_EMULATOR_HOST = '10.0.2.2'
   ./gradlew.bat :app:installDebug --no-configuration-cache
   ```

   Do not change firebase.properties or deploy anything. Environment variables apply to this terminal; an ordinary Android Studio build may use different settings. `10.0.2.2` is for the standard Android Emulator.
3. Use two Android Emulators for simultaneous survivor and trusted/admin sessions, or use the existing account-switching demo flow. Keep both on the same local `demo-deals` project. Existing real-project accounts do not exist in that emulator project.
4. For an emulator-only admin account, reuse the guarded seed script described in `docs/demo/35.6.md`. It refuses live projects. It can reset its own demo accounts; use it before recording. Any MFA exemption applies only to the emulator demo data.
5. Create the survivor in the app so the local Privacy PIN is initialized. Create/pair the trusted account using the existing trusted-contact invite flow; a manually added phone contact alone is not a pairing. Do not manufacture a pairing in Firestore.

## Story 38: medical info

1. Unlock the survivor's hidden app. Open **Medical Info** from **Your space**.
2. Enter fake values in Allergies, Conditions, Medications and Notes.
3. Confirm **Attach this information to new alerts** starts OFF. Save, leave and reopen: the values persist locally and the option remains OFF.
4. Send an emergency alert using **Share location → Send emergency alert**. A location fix is optional. With the option OFF, no medical subdocument should exist and no private profile field should be copied.
5. Return to Medical Info, turn attachment ON and Save. Trigger a new alert from Share location while the private vault is unlocked. The encrypted outbox snapshots the consented medical fields at queue time and retains that snapshot for offline retries. The app requires backend acknowledgment of the medical attachment; it does not confirm delivery to a person's device or that a recipient has read it.
6. In the paired trusted account, open **Active alert medical information** from the trusted dashboard. Choose the survivor's active alert. All explicitly attached fake fields should display. An authorized admin reaches the same feature from the gated admin dashboard.
7. Resolve the alert from the existing admin Active alerts tab. The medical view must disappear or become unavailable. Server storage at `alerts/{id}/medical/info` is deleted; the medical details were never stored in the ordinary alert metadata.
8. Reopen the resolved medical path through the client: rules deny it even if an old subdocument remains. Unpaired users, removed pairings, downgraded roles and password-only admins without required MFA must not read it (covered by automated tests).
9. Turn the attachment option OFF and Save. The next alert must omit medical info. Changing this option does not retroactively change earlier active alerts; resolve those to end access.
10. Existing profile sharing stays independent. If you previously opted into sharing the general profile medical field, manage that option in Your information. This story does not expose private notes, documents or Safety Plan data.

An authorized person can remember or copy data while permitted to view it; revocation cannot erase their knowledge. Alerts raised while the private vault is locked do not bypass the Privacy PIN to read medical information. Already queued, explicitly authorized medical snapshots can be delivered while locked through the existing Keystore/SQLCipher-protected outbox.

The app uses its existing memory-only Firestore cache and clears the medical UI when the active alert or permission can no longer be confirmed online.

## Story 41: Safety Plan

1. Unlock the hidden app and open **Safety Plan**.
2. Fill in a fake safe destination, support people, transport, dependents/pets and notes.
3. Scroll to the go-bag checklist; check Phone and charger plus Spare keys. Tap **Save plan and checklist** and wait for **Saved on this device**.
4. Leave and reopen the screen, then close/restart the app and unlock again. Confirm the text and checked items persist.
5. Uncheck one item, Save, and reopen to confirm it stays unchecked.
6. Test in airplane mode: editing and saving still work. No plan or checklist is uploaded to Firebase or attached to alerts.
7. Confirm Quick Exit and automatic locking still return to the cover. The source links open a browser and leave the private app; use a safer device if monitoring is a concern.

## Content sources

The short safety-planning prompts and go-bag checklist were adapted from these public sources, consulted October 21, 2026:

- Public Health Agency of Canada: https://www.canada.ca/en/public-health/services/health-promotion/stop-family-violence/plan-your-safety.html
- Alberta family-violence supports: https://www.alberta.ca/family-violence-find-supports

The app links both sources. Plan details and checklist progress are saved in SQLCipher via a non-destructive Room 5→6 migration (with both historical version-5 schemas supported). Existing notes, photos, documents, contacts and conversations remain in their existing tables.

## Integration notes

Medical attachment consent is snapshotted when an SOS is queued while the private vault is unlocked. It travels through the existing encrypted outbox with account checks, idempotent retries and backend acknowledgment. Locked-background alerts do not bypass the PIN to read private medical information.

Room version 6 preserves Production's message expiry and accepts both historical version-5 databases without dropping medical, Safety Plan, message or note data. The legacy preparation schema is retained as a migration test fixture only.

Earlier photo-picker and personal-hotline work, emulator exports and machine configuration are excluded from this integration.

## Verification

The selective Production integration passed the Android debug app and test-APK builds, 554 JVM tests, 326 backend/security-rule tests, TypeScript typechecking and 12 selected device tests (preparation forms and encrypted persistence, outbox reconnects, Resources navigation, notes/Security Events and screenshot/recording privacy). Firebase was not deployed.

Reviewed against both sources on November 2, 2026 (task 41.1). 310-1818 is confirmed as Alberta's 24/7 Family Violence Info Line. The seven-step shape is adapted from the Stanley-Brown safety plan model and is not the original instrument; design doc 5.5 names myPlan, so the doc needs a short note.
