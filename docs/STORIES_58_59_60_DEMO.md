# Stories 58–60 demo

Use fictional names and entries. For sharing, use two test accounts on the same local `demo-deals` Firebase emulators. Keep test devices separate from devices holding existing live accounts and encrypted data.

## 58.3 Contact notes and Safe to Stay

1. In the hidden dashboard, open Trusted Contacts. Add or edit a test contact, enter a private note, and choose Yes for the stay option.
2. Save and check the Safe to stay label. Add the contact to the People step in Safety Plan and check the same label.
3. Close the app, reopen it, unlock it, and check the badge and saved private note. Clear the note in the editor and save to remove it.

## 59.3 Directory

1. Open Resources and find WIN House and Lurana Shelter. Their phone lines are available around the clock. The label describes phone availability. For shelter intake or a bed, contact the provider. [WIN House](https://www.winhouse.org/our-programs) · [Lurana Shelter](https://www.cssalberta.ca/Our-Services/Domestic-Abuse-Shelters-Support/Lurana-Shelter)
2. Find Legal Aid Alberta phone applications and the CMHA Edmonton drop-in counselling entry. Compare their displayed hours to the providers. [Legal Aid Alberta](https://www.legalaid.ab.ca/contact/) · [Drop-in Counselling locations](https://www.dropinyeg.ca/locations/)
3. Toggle Open now. The list includes services open under their published Edmonton schedule, including 24/7 lines. An unknown schedule is labelled Hours unknown in the unfiltered list. Published hours can change on holidays.

## 60.5 Selected entries

1. Start the Auth and Firestore emulators with this branch’s rules. The project’s usual `npm.cmd run serve` from `functions` also starts Functions and Storage and sets up ADB forwarding.
2. Install the same emulator-mode debug APK on both test devices. Build with `FIREBASE_USE_EMULATOR=true`, or use an ignored local Firebase override for a test build. Confirm both accounts appear in the `demo-deals` Auth emulator.
3. Create a survivor account and accept its invitation from a separate trusted account. Save one fictional note and one fictional security event on the survivor side.
4. Open Share or unshare on just one entry. Select the paired contact and confirm. The app shares a snapshot of the title and text. Attached photos stay local.
5. On the trusted device, open People you support and select the survivor. Verify that the chosen entry appears under Shared notes and security events and the unselected one is absent.
6. On the survivor side, open the same entry’s sharing dialog and unshare it from the contact. Confirm it disappears from the trusted view. Reopen the trusted view to confirm there is no cloud copy.
7. Share the entry again, then Delete it in the journal. The app waits for the server to remove every recipient copy before deleting the local original. Repeat with a new test entry while offline. The original should remain, with a message to reconnect and retry.

Live testing requires the updated Firestore rules and index, and the `deleteSharedJournalEntry` callable in the existing project. Journal deletion requires a server confirmation even if the current device has no record of a share. An interrupted cleanup blocks new shares and is safe to retry. Story 44’s live acknowledgment endpoint is a separate known deployment issue.
