# Sharing with a trusted contact

## Try it at the showcase

Use fictional records and two paired test accounts. On the survivor’s device, open **Records → Notes and incidents**, open a record’s sharing controls, and choose a contact. Pick one or more sentences and tap **Preview selected text**. Read the preview aloud before tapping **Share**. The trusted contact can open the survivor in their dashboard to see the shared text.

Leave that dashboard open. On the survivor’s device, open **People → Who can see my notes?** and choose the contact. Select a record, tap the removal button, then confirm. With both devices online, the shared text disappears from the contact’s open dashboard. The survivor can reopen the original journal entry.

For a one-phone rehearsal, use **People → Practice sharing**. The fictional contact is named Sam. Practice runs entirely in memory and resets when closed.

## What to verify

| User story | Expected result |
| --- | --- |
| Choose sentences | The selected sentences appear in their original order. The title, other sentences and photos stay private. Full-text sharing remains available as an explicit choice. |
| Preview as the contact | The app sends the exact text shown at confirmation. Going back permits edits before sharing. |
| Review access by person | Choosing a contact lists copies held for that contact. Former pairings with leftover copies can be reviewed for removal. |
| Remove several shares | One confirmation removes the selected versions together. A concurrent replacement requires a fresh review. |
| See access change live | Removing one record clears its text on the connected contact’s open dashboard. Other shared records remain visible. |
| Verify access | A successful server check shows the time of verification. A failed check offers a retry. The recipient view hides private text while access is unverified. |
| Rehearse privately | Practice uses a made-up journal and contact. The demo can be repeated without an account action or a network request. |

Removing access withdraws the cloud copy available through Weekly Deals. A person can retain a copy they already made. The verification time records when this device checked access. It does not indicate that another person read a note.

## Test surfaces

The sentence-selection tests cover blank and stale choices, repeated sentences, ordering, Unicode and title omission. Android tests exercise the practice flow, immediate exit, two authenticated clients, an open recipient, stale versions and atomic removal. Firebase tests use the isolated `demo-deals` project. Hardware casting and real external transactions require separate verification.
