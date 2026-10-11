# Contact phone and Messages fixes: emulator checks

Run the updated debug app from Android Studio on Japesh. Start the existing Firebase
manual emulators using `npm run serve` in `functions`. Use fictional contact details.
No database reset, contact migration, backend deployment or Production changes are needed.

## Phone input (Add and Edit)

1. Open Trusted contacts and Add contact. Supply a name and relationship, then save with
   `7805551234`. The saved phone should be `+17805551234`.
2. Edit the same contact, saving each of `780-555-1234`, `(780) 555-1234`,
   `+17805551234`, `+1 (780) 555-1234`, and `1-780-555-1234`. Each should save the
   same normalized number. Repeat representative formats when creating contacts.
3. Reject incomplete numbers (`780555123`), excess digits (`78055512345`), invalid
   area/exchange prefixes (`1234567890`, `7801551234`), letters and repeated plus signs.
   Optional email validation remains unchanged. Existing explicit international numbers
   such as `+44 20 7946 0123` remain supported.
4. Restart/unlock and verify saved contact details, pairing and SOS selections persist.
   Only phone representation changes when you explicitly save the contact.

## Messages and pairing

1. Add a contact without pairing. Open Messages. It should list that contact as **Not paired yet**,
   explain the invite process, and disable Send. A stored phone number does not identify or
   authorize another Firebase account.
2. Use the Trusted contacts button in Messages. Sign in as the survivor and create an invite
   for the existing contact. On a second emulator/device, sign in as a **trusted** account
   on the same Firebase project and accept that code. See PROFILE_CONTACTS_DEMO.md for
   emulator-only trusted-account setup if needed.
3. Return to Messages. Connections refresh when the page opens; Refresh connections is
   also available. The accepted conversation should appear with the saved contact name.
   The other device can see its paired conversation even if it has no local contact row.
4. Select the contact chip, type a message and Send. Verify that it appears on the other
   device. Reply and confirm both sides receive the correct plaintext; server message bodies
   remain ciphertext. **Sent to server** means Firestore accepted the upload, not that the
   other device received/read it. Recipient acknowledgement is not implemented.
5. Pair a second contact. Send distinct messages to each selected chip and verify that the
   correct recipient receives each message. Switching contacts clears the previous draft;
   switching/refreshing is disabled while a send is in progress.
6. Turn off the network before refreshing: the app must show a verification error and disable
   sending instead of claiming the contact is unpaired or ready. Reconnect and refresh.
7. Disconnect after a connection was verified, then send. The message may remain pending
   locally; after the upload timeout an unconfirmed-upload notice appears. It must not say
   delivered. Firestore may upload its queued write after reconnecting; only server acceptance
   changes the status to Sent to server. Do not resend immediately unless you intend a duplicate.
8. Restart/unlock and verify existing contacts and message history remain. Quick Exit cancels
   active message operations and closes the encrypted vault as before.

Automated tests cover Add/Edit normalization, invalid numbers, mapping an accepted pairing
to existing contacts, encrypted writes to the chosen conversation, rejection propagation,
ignoring optimistic snapshots, pairing guidance/disabled Send, and clearing drafts on selection.
