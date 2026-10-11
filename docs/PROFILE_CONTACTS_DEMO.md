# Stories 31–33: manual verification

## Setup

Run the debug app from Android Studio. Start the existing local Firebase emulators with
`npm run serve` from `functions` (restart that command if it was already running so the
new profile callables are built and loaded). This work does not deploy Cloud Functions
to the live Firebase project. Live testing requires deploying the two new callables
through your team's approved backend deployment process.

Use fictional details only. Keep your current Privacy PIN; the tests do not clear your vault.
For the sharing demo, use one survivor account and a separate trusted account/device.
On the survivor's Trusted contacts page, create an invite. On the trusted device, accept
it using the existing invite-code panel. Both devices must use the same Firebase project.

If a trusted test account is not available, create an account in the **local Auth emulator**
UI, copy its UID, and assign its trusted role using the emulator admin REST endpoint:

```powershell
$trustedTestUid = 'COPY_THE_LOCAL_EMULATOR_ACCOUNT_UID'
$trustedTestBody = @{ localId = $trustedTestUid; customAttributes = '{"role":"trusted"}' } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/projects/demo-deals/accounts:update' -Headers @{ Authorization = 'Bearer owner' } -ContentType 'application/json' -Body $trustedTestBody
```

Sign in after assigning the role. This is emulator-only setup, not a production admin operation.

## Story 31: profile and explicit sharing

1. Unlock the app, open **Your information**, and enter fictional situation, documents,
   and medical details. On a new profile all three Share switches are off.
2. Turn on Share only for Situation summary, then Save profile. Wait for the successful
   sharing message. Reopen the page and verify all local details and the switches persist.
3. Sign in as the paired trusted person on the other device, unlock, open Your information,
   and refresh shared profiles. Only Situation summary should appear; Documents and Medical
   information must be absent, including their labels.
4. Change the selected value and save; refresh on the trusted device and verify the update.
   Turn its Share switch off, save successfully, and refresh: it must disappear.
5. An unpaired trusted account must see no profiles. Admin accounts cannot view private profiles.
6. Disconnect networking, edit and save locally. Confirm the local-save/pending-sharing notice.
   Reconnect and use Retry sharing saved profile, or unlock again to retry automatically.
   Offline unsharing takes effect remotely only after a successful retry.
7. Quick Exit/background the app and unlock again: saved local data persists, while private
   screen contents are cleared from the unlocked session. Trusted profiles require a fresh
   online refresh and are not persisted as a plaintext cache.

## Story 32: edit a contact

1. Add a fictional contact (name, relationship, E.164 phone such as +15555550123, optional email,
   safe-to-stay choice, private note and SOS selection).
2. Tap Edit. All saved form fields must be prefilled. Cancel should leave the list unchanged.
3. Save changed details and verify the list updates. Restart/unlock and verify they persist.
4. Blank name/relationship, malformed phone (including a +0 prefix), or malformed nonblank
   email must prevent Save. A blank optional email is allowed. Add and Edit use the same checks.
5. Editing must preserve the contact's identity, pairing, priority, code phrase and SOS text style.

## Story 33: delete a contact

1. Select a contact for SOS, tap Remove, then Cancel. It must remain in both lists.
2. Tap Remove and confirm. The contact must disappear from the list and the repository's SOS
   recipients. Other contacts must remain unchanged.
3. Restart/unlock and verify the deleted contact is still absent. Existing chat history and
   account pairing remain; this story deletes the local contact and its SOS selection only.

## Automated coverage

ProfileContactRepositoryTest checks sharing projections, input validation, identity preservation,
and removal from SOS recipients. ProfileViewModelTest checks selected uploads, offline retry,
and clearing stale trusted results. ProfileContactsScreenTest exercises the editor, shared-only
view, prefilled contact editing, invalid input and deletion confirmation. ProfileContactsPersistenceTest
closes/reopens an isolated SQLCipher database to verify edits/deletion survive restart. Backend
tests exercise paired-only access, deselection/revocation, role checks, payload validation, and
denial of all direct client access to sharedProfiles.
