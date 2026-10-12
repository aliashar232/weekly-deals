# Stories 20 and 24: manual emulator verification

## Preparation

Work on Japesh and run the updated app from Android Studio. Do not clear app data: the
version 1 → 2 encrypted database migration preserves documents, notes, contacts and messages.
The configuration edit and previous stashes remain separate.

Restart `npm run serve` in `functions`. It now starts **Auth, Firestore, Functions and Storage**
and forwards ports 9099, 8080, 5001 and 9199 to connected Android devices. Existing manual
emulator data stays in the ignored `.emulator-data` folder. These functions/rules have not been
deployed to a live Firebase project. Live setup requires a provisioned Storage bucket,
`firebase.storageBucket` in ignored `local.properties` (or `FIREBASE_STORAGE_BUCKET`), a matching
backend default bucket, and the team's authorized deployment of the new functions/rules.

Use fictional files and accounts. For document sharing, use **two emulators/devices** with the
same Firebase emulator project: a survivor and an admin. Each device needs its own Privacy PIN.
If you need a local admin demo account, first create a test account through the app on the second
device so its PIN is initialized. For **emulator-only** testing, copy its UID from the local Auth UI
and assign the role:

```powershell
$adminDemoUid = 'COPY_LOCAL_TEST_ACCOUNT_UID'
$adminDemoBody = @{ localId = $adminDemoUid; customAttributes = '{"role":"admin"}' } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/projects/demo-deals/accounts:update' -Headers @{ Authorization = 'Bearer owner' } -ContentType 'application/json' -Body $adminDemoBody
$adminDemoRoleBody = @{ fields = @{ role = @{ stringValue = 'admin' } } } | ConvertTo-Json -Depth 4
Invoke-RestMethod -Method Patch -Uri "http://127.0.0.1:8080/v1/projects/demo-deals/databases/(default)/documents/users/$adminDemoUid`?updateMask.fieldPaths=role" -Headers @{ Authorization = 'Bearer owner' } -ContentType 'application/json' -Body $adminDemoRoleBody
```

Sign out and sign in again to get the new role token. For real accounts use the existing
organization-admin bootstrap/grant workflow described in functions/README.md, not this emulator command.

Production's Firestore role document is authoritative for document sharing. New accounts need
no role custom claim to share or receive authorized files. A stale admin/survivor claim cannot
override a stored role downgrade. Role claims remain only the older-account fallback when no
role document exists. Missing Storage/backend configuration must show an unavailable/error
state; private imports remain local and must never be reported as uploaded.

## Story 20 — upload, encryption and explicit sharing

Preview/privacy regression checks: import a PNG/JPEG photo and a PDF with multiple pages.
The import form explicitly selects **Private — no remote access**. Save without enabling
sharing, open/close the photo repeatedly, and use Next/Previous page on the PDF. Neither should
crash. Try a damaged photo/PDF or unsupported file: a closable preview error should appear.
The saved document's Sharing switch must remain OFF; selecting its Private chip must not upload
anything. Verify no new Storage object appears and the paired admin cannot see the private file.
An offline/unverified row explicitly asks you to refresh before relying on remote access status.
For an already shared file, selecting Private requests revocation; wait for confirmation before
assuming remote access has ended.

1. Unlock and open **Documents**. Choose file or Choose photo. The system picker backgrounds
   the private app, so the vault locks as before. After selecting, unlock again; Documents opens
   with the pending selection. This preserves the background-lock policy and does not leave the
   vault unlocked while another app is on screen.
2. Check the selected filename/type, choose a category, and set Sensitive document as desired.
   Save encrypted and private. Check filename, MIME type, category, byte size, sensitive flag and
   status. Sharing begins off. Both sensitive and non-sensitive files are encrypted. File limit: 8 MiB.
3. Open the file. PDF pages, images and text preview inside the private app; PDFs use an anonymous
   RAM file descriptor, not a decrypted cache file. Other file formats can be stored/shared but
   have no built-in preview. Quick Exit/background clears the preview; reopen/unlock to view again.
4. Restart/unlock and verify the private document still exists and opens. No cloud document should
   exist merely because a file was imported. Oversized, empty or unreadable files must show an error
   instead of a successful import/upload.
5. On the survivor device create an **admin support-case invite**, copy its code, and give it only
   to the intended admin. On the admin device open Documents, accept that code, then refresh on both
   devices. This uses the supportCases/caseLinks model; ordinary trusted-contact chat invites are
   separate and cannot grant admin document access. Pairing alone shares no document.
6. Select the paired admin on the owner device. Enable Share on one document. Cancel first: nothing
   should upload. Enable again and confirm the exact admin UID in the dialog. Wait for confirmed
   encrypted upload. The admin should see only that explicitly shared file after refreshing.
7. On the admin device open the shared file and confirm its content. Leave another document and a
   journal note private: neither must be accessible to the admin. A different, unpaired admin must
   see no authorized files. The owner's local vault keyset is never transferred.
8. Inspect the Storage emulator: `shared/<ownerUid>/<documentId>` is application/octet-stream
   ciphertext. Its sharedDocs metadata contains exactly the authorized UID and an **encrypted**
   wrapped document key. There is no plaintext file, raw AES key, private note or vault keyset.
9. Disable sharing, wait for revocation confirmation, then refresh on the admin. The file should
   disappear and fresh downloads must be denied. Owner's encrypted local file remains. Copies an
   authorized viewer already downloaded cannot be recalled.
10. Disconnect networking and try sharing/revoking. Errors/timeouts must not claim success. A local
    switch records the last known setting; the row asks you to refresh when remote status is not
    verified. Reconnect and refresh before relying on remote privacy status, then retry as needed.

## Story 24 — archive and permanent local deletion

1. Open Messages and select a paired contact with some history. Choose Archive conversation.
   It must disappear from active contact chips. If no active conversation remains, sending is disabled.
2. Open **Archives**. The conversation should appear separately. Open read-only and verify the
   existing message history. There is no composer; new incoming messages do not modify this archive.
3. Background/restart, unlock and open Archives again. The history must still be present. A refreshed
   server pairing must not move it back into the active list.
4. Return to the archive list and choose Permanently delete. Cancel first: it remains. Confirm:
   the archived conversation and associated local messages must disappear.
5. Restart/unlock and refresh Messages/Archives. The deleted thread must not reappear. The encrypted
   database keeps an opaque deletion marker for sync suppression. The other participant's copy and
   append-only Firebase history are not deleted; this is permanent deletion **from this device**.
6. Check another active contact and existing notes/Security Events: they must remain unchanged.

## Automated evidence

- DocumentsArchiveTest checks private encrypted imports, authenticated transfer encryption,
  archive guards/cascade deletion/sync suppression, and version 1 migration preserving notes/documents.
- DocumentsArchivePersistenceTest performs the migration in a real SQLCipher database, reopens it
  around archive deletion, tests owner/admin key wrapping and rejects an unpaired decryption key,
  and renders a decrypted PDF without a plaintext disk file.
- DocumentsArchiveScreenTest checks explicit share confirmation, shared-only admin UI, read-only
  history and permanent-delete confirmation.
- documents.test.ts uses isolated Auth/Firestore/Functions/Storage emulators to test encrypted admin
  download, unshared/private-note denial, revocation, role removal, invite replay, publication
  authorization, MIME restrictions and cross-owner Storage authorization.

PDF memory preview uses Android's documented `Os.memfd_create` API (available before the project's
minimum SDK): https://developer.android.com/reference/android/system/Os#memfd_create(java.lang.String,int)
