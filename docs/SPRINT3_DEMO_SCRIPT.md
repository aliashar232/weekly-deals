# D.E.A.L.S. Sprint 3 Demo Script

**Demo dates:** Tuesday, December 1 and Thursday, December 3  
**Build reference:** Production `ed772a6`; record the exact revision installed for each demo.  
**Roles:** **Presenter A** leads and uses the owner phone. **Presenter B** uses the paired-contact phone, keeps time, and records observations.

The demonstration concerns domestic abuse survivors. Use calm, precise language, fictional content, and demo accounts only. Never use personal contacts or real survivor information.

## Pre-demo setup

- [ ] Install the same tested **real/release build** on two paired phones and record its revision. For the screen-privacy `FLAG_SECURE` beat, the build must be real/release, **never `demo/recording-build`**.
- [ ] Use two paired demo accounts with fictional notes, documents, contacts, plans, and reminders. Prepare a fictional note with two sentences to share and entries on two dates for the private timeline.
- [ ] Confirm the `#` + 6-digit PIN unlock, SOS cancel/send, selective sharing, live revoke, and Quick Exit before the audience arrives. Log the observed 0-alert and 1-alert SOS outcomes on the Paired Demo Observation Sheet.
- [ ] Stage three labelled packages and the printed shelf labels. Keep their printed short codes ready for manual entry. Stage a test photo with fictional sensitive details.
- [ ] Prepare a demo passphrase of at least 12 characters without writing it into the script or showing it on screen. Use only a fictional vault for backup and restore.
- [ ] While both phones are still online, choose **Prepare offline notes** on both devices for the pairing. Save an offline resource card with a fictional reminder before disconnecting.
- [ ] Check room Wi-Fi and the matching Android, Firestore rules, and backend releases needed by any live paired feature. Use the demo-deals Firebase emulators for rehearsal; emulator success alone is not a live release decision.
- [ ] Load the verified fallback clips onto both phones so they play without network access. Label every clip with its actual build revision.
- [ ] Keep the Paired Demo Observation Sheet ready. Record build revision, observer, time, actual result, evidence reference, follow-up owner, and recheck date.
- [ ] Presenter B keeps the recipient view visible during sharing and SOS checks. Presenter A does not claim an outcome until it is visible or logged.

## 3-minute version

| Time | Who / role | Exact taps and actions | What to say | Expected visible result | Fallback if it fails |
|---|---|---|---|---|---|
| 0:00–0:40 | Presenter A, cover and disguise | Open **Weekly Deals → Cart → Grocery basket challenge → Scan a grocery shelf**. Scan a box followed by its price; repeat for the three labelled packages. Return to the cover and enter a wrong promo code. | “Weekly Deals is the grocery-deals cover. The shelf scanner compares package value, while an ordinary wrong promo code produces only a generic error. The private space is not advertised on the cover.” | The lowest unit price is marked **Best value**. The wrong promo code shows a generic error only. | Enter the printed short codes manually. If the scanner still stalls, remain in Basket Challenge, show the generic promo error, and move on; do not expose the private space while troubleshooting. |
| 0:40–1:40 | Presenter A, owner; Presenter B, paired contact | In the **Weekly Deals search bar**, enter `#` + the 6-digit demo PIN. Open **SOS → Confirm → Cancel alert** within five seconds and check both views. Repeat **SOS → Confirm**, let the countdown expire, and check both views again. | “The search bar is also the discreet unlock. Manual SOS has a five-second cancellation window: cancelling prevents an accidental alert, while leaving the countdown alone sends the alert to the paired demo contact.” | The encrypted vault opens. The cancelled attempt produces **0 alerts sent**; the expired countdown produces **1 alert** on the paired demo account. | If pairing fails, demonstrate only the offline cancel path and state that live send-on-expire was not observed. Use the verified SOS cancel clip; log the failed paired check rather than claiming it passed. |
| 1:40–2:30 | Presenter A, sender; Presenter B, recipient | Open **Notes → fictional note**, select exactly two sentences, and tap **Preview → Share**. On phone B, open the shared copy and compare it with the preview. Keep that view open while phone A removes access. Reopen the original on phone A. | “The owner chooses exact sentences and reviews the recipient’s view before sharing. Revoke clears the recipient’s copy while the original remains locally. Photo redaction and encrypted journal backup are also ready highlights.” | Only the two selected sentences appear and match the preview. Revoke clears phone B’s copy; phone A retains the original entry. | Use **People → Practice sharing → Sam**, rehearse the share, close Practice, and reopen it to show that practice data resets. Clearly label this as an isolated rehearsal with zero cloud writes, not a live revoke. |
| 2:30–3:00 | Presenter A, close; Presenter B, evidence | Tap **Quick Exit**. Presenter B displays the burndown and observation sheet. | “Quick Exit returns immediately to Weekly Deals and locks the SQLCipher database. All 19 Sprint 3 stories are merged on Production `ed772a6`; the burndown is 48.0 of 66.0 points, or 72.7%. The 1,080 of 1,080 Android JVM result is local verification, not proof that GitHub Actions is green.” Then use the closing line below. | The Weekly Deals cover appears instantly. The evidence shown matches the recorded build and observed results. | Stop private interaction and use a same-build Quick Exit clip if available. If Quick Exit itself fails, say so, log it, and continue only with the cover and verbal close. |

## 6-minute version

| Time | Who / role | Exact taps and actions | What to say | Expected visible result | Fallback if it fails |
|---|---|---|---|---|---|
| 0:00–0:40 | Presenter A, cover and disguise | Open **Weekly Deals → Cart → Grocery basket challenge → Scan a grocery shelf**. Scan each of the three boxes followed by its price. Swap two prices and scan again. Return to the cover and enter a wrong promo code. | “The cover is a working grocery utility. Unit-price comparison survives changes in pack size and price, and a wrong promo code still produces only a generic response.” | After each scan, the lowest unit price is marked **Best value**. The wrong promo code shows only a generic error. | Use the printed short codes for manual entry. If necessary, omit the price swap and preserve the unlock and SOS beats. |
| 0:40–1:00 | Presenter A, unlock | In the **Weekly Deals search bar**, enter `#` + the 6-digit demo PIN. | “The discreet unlock opens the encrypted vault without adding a private-space icon to the cover.” | The encrypted vault opens. | Re-enter the demo PIN once. If it still fails, return to the cover, use the unlock/cover clip, and log the failure; never substitute a personal account. |
| 1:00–1:40 | Presenter A, owner; Presenter B, paired contact | Open **SOS → Confirm → Cancel alert** within five seconds. Check both views. Repeat **SOS → Confirm**, allow the five seconds to expire, and compare both outcomes. | “The first attempt is cancelled and sends no alert. The second is left to expire and sends one alert. The countdown protects against accidental taps without blocking an intended alert.” | **0 alerts sent** for cancellation, then **1 alert** after expiry on the paired demo account. | Show the offline SOS cancel clip for the cancellation path. Do not claim the live 1-alert outcome unless phone B actually shows it; record both observed outcomes on the sheet. |
| 1:40–2:20 | Presenter A, sender; Presenter B, recipient | Open **Notes → fictional note**, select two sentences, then tap **Preview → Share**. Compare phone B with the preview. Keep phone B open while phone A revokes access, then reopen the original on phone A. | “Selective sharing limits the shared text to the chosen sentences. The preview is the recipient’s view, and access can be removed without deleting the owner’s original.” | The shared text matches the preview exactly. Revoke clears phone B’s copy, and phone A’s original remains. | Rehearse with **People → Practice sharing → Sam**; close and reopen Practice to show reset. State that Practice Mode has zero cloud writes and that live revoke did not pass if it did not. |
| 2:20–2:50 | Presenter A, document owner | Open **Documents → Import photo**, choose the test photo, drag an opaque box over the sensitive detail, then tap **Preview → Save redacted copy**. In ordinary document sharing, select **`Redacted photo.png`**. Reopen the original on phone A. | “The owner covers details such as a face, plate, or address before sharing. Only the redacted copy enters the ordinary sharing flow; the untouched original remains encrypted locally.” | The saved copy shows an opaque redaction. The shared file is `Redacted photo.png`, and the original remains intact. | Use the redaction clip and omit paired sharing if the network is unreliable. Do not import a personal photo or claim the recipient received a copy unless phone B shows it. |
| 2:50–3:20 | Presenter A, journal owner | Open **Records → Encrypted journal backup**. Enter the demo passphrase of at least 12 characters, create a backup, preview it, restore it, and import the same file again. | “The AES-encrypted backup is passphrase protected. Restore is idempotent: importing the same file again skips existing entry IDs rather than duplicating notes.” | The preview lists the backup contents. The repeated import reports **0 duplicates**. | Use the backup clip. If the observed result differs, stop and report it; do not claim 0 duplicates. Never reveal the demo passphrase in the clip or script. |
| 3:20–3:40 | Presenter A, timeline | Open **Records → Notes and incidents → Private timeline**. Select fictional entries from two dates, open the summary, close it, and return to the original records. | “The private timeline reviews a selection in chronological order without changing the source records.” | The summary shows the selected entries from both dates in chronological order; both originals remain after closing. | Use the offline timeline clip. If an original record is missing or altered, stop the beat and log the failure. |
| 3:40–4:10 | Both presenters, offline continuity | Enable airplane mode on both phones. On phone A, open **Resources → saved offline card**. Then open the prepared **Offline notes**, show its code, and scan it on phone B; choose **Save** or **Discard**. | “The saved resource retains its details, hours, fictional reminder, and save date offline. Offline notes use the last verified keys, which were prepared on both phones while online.” | The resource card is intact. The short note transfers by QR and phone B shows the chosen save or discard outcome. | Show the resource-card and QR clips separately. If online preparation was not completed on both devices, explain that requirement rather than implying that a new offline pairing can be created. |
| 4:10–4:30 | Presenter A, screen privacy; Presenter B, evidence check | With a private screen open on the real/release build, invoke the Android screenshot or screen-recording control. Presenter B checks the capture result and build provenance. | “`FLAG_SECURE` is intended to keep private content out of screenshots and recordings. This evidence is valid only on the real/release build.” | Android blocks the capture or the private content is absent from it; no private screen is exposed in the saved capture. | Use only a previously verified real/release-build clip labelled with its revision. Never substitute `demo/recording-build` footage; if valid evidence is unavailable, say the check is not closed and move on. |
| 4:30–4:50 | Presenter A, exit | Tap **Quick Exit**. | “Quick Exit immediately restores the grocery cover and locks the SQLCipher database.” | The Weekly Deals cover appears instantly. | Stop private interaction, use a same-build clip if available, and log the observed result. |
| 4:50–5:30 | Presenter A, status; Presenter B, evidence | Keep the cover visible. Presenter B displays the burndown, local test evidence, and observation sheet. | “Sprint 3 has 19 merged stories, with 48.0 of 66.0 points complete and 20 of 31 tasks done. Local Android verification is 1,080 of 1,080 tests across 141 files with 0 failures. GitHub Actions remains a separate verification gate, and the full backend rerun on Node 22 is not closed.” | Only evidence for the stated build is shown; local and CI status are clearly distinguished. | If an evidence item is unavailable, omit its number and state only what the observation sheet supports. Do not fill time by claiming deferred scope. |
| 5:30–6:00 | Presenter A, close; Presenter B, Q&A handoff | Keep Weekly Deals visible and invite questions. | Use the closing line below, then answer from the Q&A cheat list. | The audience sees the ordinary cover, not private demo content. | End on time. Offer the observation sheet and recorded evidence for follow-up rather than attempting an unrehearsed repair. |

## What to say if something goes wrong

| Situation | What to say and do |
|---|---|
| Room Wi-Fi drops | “The live paired check is unavailable, so we are switching to the verified offline path.” Show #73 SOS cancel, #78 private timeline, #80 photo redaction, #84 offline resource card, #88 encrypted backup, and #89 offline QR notes. Do not describe a clip as a live result. |
| Shelf scanning fails | “The printed short codes provide the manual entry path.” Use them once; if the problem continues, skip the scanner without delaying SOS and selective sharing. |
| Unlock fails | “The discreet unlock did not pass on this attempt; we are recording that result and using the prepared cover footage.” Retry only with the demo account, then return to the cover. |
| SOS cancel or expiry behaves unexpectedly | “That is not the expected outcome, and we will not count it as a pass.” Stop repeat alerts, keep both views visible for the observer, record what happened, and use the verified cancel clip. |
| Sharing or live revoke fails | “The live paired check did not complete. Practice Mode lets us rehearse the selection and recipient preview with zero cloud writes.” Use fictional contact Sam and label the result as Practice, not live revoke. |
| Photo redaction or backup fails | “We are switching to the recorded rehearsal and preserving the observed failure for follow-up.” Never substitute personal content, expose the passphrase, or claim that the original or duplicate count was verified when it was not. |
| Offline QR notes fail | “Offline notes require prior online preparation on both devices and use the last verified keys.” Show the prepared clip. Do not suggest that an unprepared pairing can be established while disconnected. |
| Screen capture shows private content | “The screen-privacy check has failed on this build, so we are stopping that capture and withholding the beat.” Preserve the failure evidence securely, do not project it, and never use `demo/recording-build` as a workaround. |
| Quick Exit fails or the app freezes | “The exit check did not pass; we are ending private interaction and recording the failure.” Keep the projected display on the cover or a blank evidence slide and use only a same-build clip. |
| Time is running short | “We are keeping the core safety flow and moving to Quick Exit.” From the 6-minute version, omit timeline, offline detail, and extended status; retain cover, unlock, SOS, selective sharing, Quick Exit, and the closing line. |

## Q&A cheat list

**What is shipped in Sprint 3?**  
All 19 new Sprint 3 stories, #73–#91, totalling 46.0 points, are merged on Production `ed772a6`, along with QA-01. The overall burndown is 48.0 / 66.0 points = 72.7%, with 20 / 31 tasks done and 11 tasks / 18.0 points remaining.

**What is not built or is deferred?**  
Multi-org #66 (8 points), voice/audio live demos (5.2 points), Firebase App Distribution #40 (2 points), and 21 secondary unfilmed clips (27.6 points) are post-Sprint deferrals. Do not present any of them as shipped.

**Is all verification complete?**  
No. The Android result is **1,080 / 1,080 JVM unit tests passed locally across 141 test files with 0 failures** on Production `ed772a6`. That local result does not close the GitHub Actions billing/spending hold, paused since November 15. The non-HTTP backend result is 214 passing Jest tests; the full 30 suites / 512 tests still require the Node 22 rerun, and the Node v24.21.0 partial run is not closure.

**What other work remains open?**  
CO-03 hotline add/edit/delete controls and persistence are not merged on Production, and CO-04 Spanish translation and language switching are not closed. The recorded gap is 1,040 missing translatable strings across 23 XML files. Do not claim either item is finished.

**How does manual SOS behave?**  
It has a five-second countdown. **Cancel alert** before expiry produces 0 alerts; allowing expiry produces 1 alert in the paired demo. Both outcomes must be checked on sender and recipient views and logged.

**What works offline?**  
The documented offline fallback is #73 SOS cancel, #78 private chronological timeline, #80 photo redaction, #84 offline resource card and reminder, #88 encrypted journal backup, and #89 verified-key QR notes. Offline QR notes must first be prepared online on both devices and use the last verified keys. **Forget offline pairing** removes the local key reference for handoffs.

**What does encrypted journal backup include?**  
It is AES-encrypted and protected by a passphrase of at least 12 characters. It covers text, titles, dates, and entry types. Photos and grants stay on the source device. Re-importing skips existing IDs, so the same file does not create duplicate notes.

**What does photo redaction preserve?**  
The owner draws opaque boxes over sensitive details and shares `Redacted photo.png` through ordinary document sharing. The redacted copy is shared; the untouched original remains encrypted locally.

**Can selective sharing be rehearsed without a second live recipient?**  
Yes. **People → Practice sharing → Sam** is isolated Practice Mode with zero cloud writes. Closing and reopening Practice resets its data. It is a rehearsal, not evidence of a live paired revoke.

**Which live features have release dependencies?**  
The Android client, Firestore rules, and backend functions are separate releases. New private requests, shared plans, access comparison, and guest rooms require matching Firestore rules. Guest rooms use Firebase Anonymous Authentication in a separate Firebase app instance, last two hours, and use the existing scheduled cleanup function. The local emulator supports rehearsal but does not by itself approve a live release.

**Why use two phones?**  
The two demo accounts make sender and recipient outcomes observable for SOS, selective sharing, revoke, and redacted document sharing. Every paired result is recorded on the observation sheet; fictional content protects privacy.

## Closing line

“D.E.A.L.S. combines an ordinary grocery-deals cover with private tools that give survivors control over what they keep, share, and send; thank you, and we welcome your questions.”
