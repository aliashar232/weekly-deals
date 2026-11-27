# QA-06 — Full Dress Rehearsal Checklist

**Target:** November 30, ahead of the December 1 and December 3 demos  
**Scope:** Full run-through, light/dark contrast verification, and offline fallback clips  
**Companion script:** [SPRINT3_DEMO_SCRIPT.md](SPRINT3_DEMO_SCRIPT.md)

**Build revision:** ____________________  **Build provenance:** ____________________  
**Owner phone / demo account label:** ____________________  
**Paired phone / demo account label:** ____________________  
**Observer:** ____________________  **Date/time:** ____________________  
**Run type:** [ ] 3-minute  [ ] 6-minute  **Network:** [ ] Online  [ ] Emulator  [ ] Airplane mode

Use demo accounts and fictional content only. Record what actually happens; a clip, Practice Mode result, or local test result must not be presented as a live paired pass.

## 1. Environment prep

- [ ] Install the exact build under test on two paired phones and record its revision on both devices.
- [ ] Use demo accounts only, with no personal contacts or real survivor information. Prepare fictional notes, entries on two dates, a test photo, contacts, plans, and reminders.
- [ ] For CO-05 screen-privacy evidence, use a **real/release build**, never `demo/recording-build`. Label the evidence with its build revision and provenance.
- [ ] Confirm the `#` + 6-digit PIN unlock, wrong-promo generic error, and Quick Exit before starting the timed run.
- [ ] Confirm that the demo-deals Firebase emulator setup or the live Android, Firestore rules, and backend releases match the features being rehearsed. Do not treat emulator success as a live release decision.
- [ ] Run the paired SOS check once with **Cancel alert** inside five seconds and once with the countdown left to expire. Record 0 alerts and 1 alert only if those outcomes are actually observed.
- [ ] Run selective sharing with two sentences, compare recipient text with preview, revoke while the recipient view is open, and confirm that the original remains on the owner phone.
- [ ] Check **People → Practice sharing → Sam** as the one-device fallback. Close and reopen Practice; confirm that its data resets and label the result as a rehearsal with zero cloud writes.
- [ ] Print the shelf labels and stage three labelled packages, their printed short codes, and two prices to swap.
- [ ] Prepare a demo passphrase of at least 12 characters. Do not place the PIN, passphrase, account credentials, or keys in screenshots, clips, this checklist, or the observation sheet.
- [ ] While both phones are online, select **Prepare offline notes** on both devices for the pairing. Save an offline resource card with a fictional reminder before enabling airplane mode.
- [ ] Install or open Accessibility Scanner and the chosen contrast checker. Prepare a way to save scanner results, permitted release-build screenshots, measured ratios, and evidence references.
- [ ] Stage all fallback clips locally on both phones and verify playback with network access disabled. Keep the master clips and evidence index in the locations specified below.
- [ ] Prepare the Paired Demo Observation Sheet with revision, observer, time, actual outcomes, evidence references, follow-up owner, and recheck date.
- [ ] Assign **Presenter A** to the owner phone and **Presenter B** to the paired phone, timing, and observation log. Keep the projected display free of personal notifications and private content outside the planned beats.

## 2. Full run-through — pass/fail by demo beat

Run both scripts without stopping the timer. Mark one result per applicable run and attach an evidence reference for every pass or failure. An unchecked box is not a pass.

| Demo beat and exact check | Expected visible result | 3-min Pass | 3-min Fail | 6-min Pass | 6-min Fail | Evidence / observation reference |
|---|---|:---:|:---:|:---:|:---:|---|
| Weekly Deals cover and wrong promo: open cover, enter a wrong promo code | Grocery cover is credible as a shopping app; generic error only | [ ] | [ ] | [ ] | [ ] | __________ |
| Shelf scanner #90: scan three labelled boxes and prices; swap two prices in the 6-minute run | Lowest unit price is marked **Best value** after each scan | [ ] | [ ] | [ ] | [ ] | __________ |
| Discreet unlock: enter `#` + 6-digit demo PIN in the Weekly Deals search bar | Encrypted vault opens; no private-space exposure on the cover before unlock | [ ] | [ ] | [ ] | [ ] | __________ |
| SOS cancel #73: **SOS → Confirm → Cancel alert** inside five seconds; inspect sender and recipient | Cancelled attempt has **0 alerts sent** | [ ] | [ ] | [ ] | [ ] | __________ |
| SOS expiry #73: repeat and allow countdown to expire; inspect sender and recipient | Expired attempt has **1 alert** on the paired demo account | [ ] | [ ] | [ ] | [ ] | __________ |
| Selective sharing #75: select two sentences, preview, and share | Recipient text contains exactly the selected sentences and matches preview | [ ] | [ ] | [ ] | [ ] | __________ |
| Live revoke #75: keep recipient view open, remove access, then reopen owner original | Recipient copy clears; owner original remains locally | [ ] | [ ] | [ ] | [ ] | __________ |
| Practice fallback, if used: **People → Practice sharing → Sam**, close and reopen | Practice data resets; result is labelled Practice with zero cloud writes, not live revoke | [ ] | [ ] | [ ] | [ ] | __________ |
| Photo redaction #80: import test photo, drag opaque box, preview, save, and select `Redacted photo.png` | Redacted copy covers the chosen detail; original remains intact and encrypted locally | — | — | [ ] | [ ] | __________ |
| Encrypted backup #88: create with a 12+ character demo passphrase, preview, restore, and re-import the same file | Contents preview opens; repeated import skips existing IDs and shows **0 duplicates** | — | — | [ ] | [ ] | __________ |
| Private timeline #78: select entries from two dates, open summary, close, and inspect originals | Selection is chronological; original records remain | — | — | [ ] | [ ] | __________ |
| Offline continuity #84/#89: enable airplane mode, reopen saved resource, then show and scan prepared QR note | Card retains details, hours, reminder, and save date; note shows chosen Save or Discard outcome | — | — | [ ] | [ ] | __________ |
| Screen privacy: invoke Android capture on a private screen using the real/release build | Capture is blocked or private content is absent; build provenance is valid | — | — | [ ] | [ ] | __________ |
| Quick Exit: tap from the private space | Weekly Deals cover appears instantly; record the SQLCipher-locked app state as the expected result | [ ] | [ ] | [ ] | [ ] | __________ |
| Evidence close: show burndown, local test evidence, and observation sheet | Numbers match the recorded build; local verification is not described as green CI | [ ] | [ ] | [ ] | [ ] | __________ |

### Timing and run quality

- [ ] The 3-minute run finishes at **3:00**, including Quick Exit and the closing line.
- [ ] The 6-minute run finishes at **6:00**, including the evidence close and closing line.
- [ ] Presenter B keeps the recipient view visible for every paired comparison.
- [ ] Presenters use the stated fallbacks without improvising new features or claiming unobserved outcomes.
- [ ] Every failure has an owner, evidence reference, and recheck date: ____________________________________________
- [ ] A final continuous run is completed after any correction; revised run date/time: ____________________

## 3. Light and dark theme contrast checks

**WCAG AA thresholds for every required screen and state:**

- Normal text: **at least 4.5:1** against its adjacent background.
- Large text: **at least 3:1** against its adjacent background.
- Meaningful UI components and states needed to identify or operate a control: **at least 3:1** against adjacent colors.

Record the **lowest measured ratio** in each category. If a category is genuinely absent, write `N/A` and the reason; never use `N/A` for an element that was not tested. Any applicable ratio below its threshold is a failure, not an average across the screen.

### How to measure on Android

1. [ ] On the real/release build, open each screen in light theme and run **Accessibility Scanner**. Save the results, then repeat in dark theme. Include default, selected, error, countdown, cancelled, and saved states where they appear in the demo.
2. [ ] Where release-build capture is permitted, take matching light/dark screenshots of the same state. Open each screenshot in a contrast checker, sample solid foreground and adjacent background areas rather than anti-aliased edges, and record the ratios for normal text, large text, icons, control boundaries, and state indicators.
3. [ ] Manually review scanner coverage; a scanner result alone does not establish that every text element and UI component passed. Check the least-contrasting state, including the generic promo error, selected sentences, SOS countdown and Cancel control, offline labels, and settings controls.
4. [ ] If `FLAG_SECURE` blocks a private-screen screenshot, use the on-device scanner result and check the exact foreground/background theme color values in the contrast checker. Do not bypass the protection with `demo/recording-build`, and do not calculate ratios from a photograph of the display.
5. [ ] Name permitted screenshot evidence `QA06_contrast_<screen>_<theme>_<revision>.png`. Link scanner exports and ratio records in the evidence column below.
6. [ ] After any contrast correction, rerun both themes for the affected screen and replace the failed ratios with the new measured evidence; preserve the original failure in the observation log.

| Screen and states to inspect | Theme | Normal text: lowest ratio ≥4.5:1 | Large text: lowest ratio ≥3:1 | UI components: lowest ratio ≥3:1 | Evidence reference | Pass | Fail |
|---|---|---|---|---|---|:---:|:---:|
| Cover: Weekly Deals home, search bar, wrong-promo generic error | Light | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| Cover: Weekly Deals home, search bar, wrong-promo generic error | Dark | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| Cover: Cart, Basket Challenge, shelf labels, prices, Best value | Light | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| Cover: Cart, Basket Challenge, shelf labels, prices, Best value | Dark | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| Unlock: `#` + 6-digit PIN entry and transition to the vault, without recording the PIN | Light | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| Unlock: `#` + 6-digit PIN entry and transition to the vault, without recording the PIN | Dark | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| Dashboard: Private Home, three one-step actions, Edit action, SOS and Quick Exit controls | Light | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| Dashboard: Private Home, three one-step actions, Edit action, SOS and Quick Exit controls | Dark | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| Notes: list/editor, two selected sentences, recipient preview, revoke state, private timeline | Light | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| Notes: list/editor, two selected sentences, recipient preview, revoke state, private timeline | Dark | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| SOS: Confirm, five-second countdown, Cancel alert, cancelled and sent outcomes | Light | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| SOS: Confirm, five-second countdown, Cancel alert, cancelled and sent outcomes | Dark | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| Resources: directory entry, Save offline card, details, hours, reminder, save date, offline state | Light | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| Resources: directory entry, Save offline card, details, hours, reminder, save date, offline state | Dark | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| Settings: visible labels, values, theme controls, toggles, and actionable rows | Light | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |
| Settings: visible labels, values, theme controls, toggles, and actionable rows | Dark | ____:1 | ____:1 | ____:1 | __________ | [ ] | [ ] |

**Contrast failure owner / recheck date:** ____________________________________________

## 4. Offline mode checks — airplane mode

Complete online preparation first: pair the demo accounts, prepare offline notes on **both** devices, and save the resource card. Then enable airplane mode on both phones. These checks do not prove online sending, receiving, or live revoke.

| Offline check | Exact steps | Expected visible result | Evidence reference | Pass | Fail |
|---|---|---|---|:---:|:---:|
| Airplane-mode baseline | Enable airplane mode on both phones, return to Weekly Deals, and reopen the planned private screen | Airplane-mode state is visible; demo content remains available for the documented offline checks | __________ | [ ] | [ ] |
| SOS cancel #73 | Open **SOS → Confirm → Cancel alert** inside five seconds | Cancel completes with **0 alerts sent**; no offline send-on-expire claim is made | __________ | [ ] | [ ] |
| Private timeline #78 | Open **Records → Notes and incidents → Private timeline**, select entries from two dates, open and close summary | Chronological summary opens and original records remain | __________ | [ ] | [ ] |
| Photo redaction #80 | Import the local test photo in **Documents**, drag an opaque box, preview, and save `Redacted photo.png`; reopen original | Redacted copy is saved with sensitive detail covered; untouched original remains locally | __________ | [ ] | [ ] |
| Offline resource card #84 | Disconnect, reopen **Resources**, and open the saved directory card | Details, hours, fictional reminder, and save date are retained | __________ | [ ] | [ ] |
| Encrypted backup #88 | Open **Records → Encrypted journal backup**, create and preview with a 12+ character demo passphrase, restore, and re-import the same file | Backup operations complete offline; repeated import shows **0 duplicates** and does not duplicate notes | __________ | [ ] | [ ] |
| Verified-key QR notes #89 | With prior online preparation complete, open **Offline notes**, show a code on one phone, scan on the other, then choose **Save** or **Discard** | Short note transfers using the last verified keys and the chosen outcome is visible | __________ | [ ] | [ ] |
| Offline pairing hygiene, after QR checks | Review the **Forget offline pairing** control and, if tested, confirm the local key reference is removed | Result is recorded accurately; do not continue QR handoffs after forgetting the pairing without online preparation again | __________ | [ ] | [ ] |

- [ ] All offline failures are logged with revision, observer, evidence, owner, and recheck date.
- [ ] Airplane mode is disabled after the offline run, and live paired prerequisites are rechecked before the next online rehearsal.

## 5. Offline fallback clips to record

**Length:** 30–45 seconds per clip.  
**File naming:** `QA06_<NN>_<short-name>_offline_<revision>.mp4`; replace `<revision>` with the actual tested build revision.  
**Master storage:** `demo/qa-06/offline-clips/`  
**Offline playback copies:** `Movies/QA-06/` on both demo phones.

Show the airplane-mode indicator at the start of each clip, use fictional content only, and keep credentials and passphrases out of the recording. Record the actual revision, observer, date, and result in the evidence index. Store a valid CO-05 `FLAG_SECURE` clip separately as release-build evidence; it is not a substitute for any offline clip below.

| Clip name | Exact file name | Length | What the clip must show | Recorded / verified |
|---|---|---|---|:---:|
| 01 — SOS cancel offline | `QA06_01_sos-cancel_offline_<revision>.mp4` | 30–45 sec | Airplane mode; **SOS → Confirm**, visible five-second countdown, **Cancel alert**, and 0 alerts sent | [ ] |
| 02 — Private timeline offline | `QA06_02_private-timeline_offline_<revision>.mp4` | 30–45 sec | Entries selected from two dates, chronological summary, close, and unchanged original records | [ ] |
| 03 — Photo redaction offline | `QA06_03_photo-redaction_offline_<revision>.mp4` | 30–45 sec | Test photo, opaque box, preview, saved `Redacted photo.png`, and intact original | [ ] |
| 04 — Offline resource card | `QA06_04_resource-card_offline_<revision>.mp4` | 30–45 sec | Saved card reopened while disconnected, including details, hours, fictional reminder, and save date | [ ] |
| 05 — Encrypted backup offline | `QA06_05_encrypted-backup_offline_<revision>.mp4` | 30–45 sec | Backup creation and preview without exposing the 12+ character passphrase, restore, repeated import, and 0 duplicates | [ ] |
| 06 — Verified-key QR notes offline | `QA06_06_qr-notes_offline_<revision>.mp4` | 30–45 sec | A note prepared online beforehand, QR shown on one phone and scanned on the other while disconnected, then Save or Discard | [ ] |

### Clip verification

- [ ] Every filename matches the convention and contains the actual build revision, with no credentials or personal account labels.
- [ ] Every master clip is stored in `demo/qa-06/offline-clips/` and every playback copy is stored in `Movies/QA-06/` on both phones.
- [ ] Each clip plays from local storage in airplane mode and its visible result matches the corresponding offline checklist row.
- [ ] Clips are introduced as recorded rehearsals, never as live paired evidence.
- [ ] No `demo/recording-build` footage is used for the CO-05 screen-privacy beat.
- [ ] Evidence index / storage verified by: ____________________  Date/time: ____________________

## 6. Go/no-go gate

### GO requirements

- [ ] The exact demo revision and real/release build provenance are recorded; both phones contain demo accounts and fictional content only.
- [ ] The final 3-minute and 6-minute runs finish at **3:00** and **6:00** respectively, with all planned beats marked Pass.
- [ ] Core live beats pass on the exact build: cover/generic error, discreet unlock, SOS cancel with 0 alerts, SOS expiry with 1 alert, selective preview/share, live revoke with original retained, and Quick Exit.
- [ ] Every required screen and state has recorded light and dark ratios meeting **4.5:1 normal text**, **3:1 large text**, and **3:1 UI component** thresholds, or a documented correction and passing retest.
- [ ] All six required offline demonstrations pass, and all six fallback clips are recorded, correctly named, stored, and playable in airplane mode on both phones.
- [ ] CO-05 `FLAG_SECURE` evidence, if that beat remains in the script, comes from a real/release build and has valid provenance.
- [ ] The observation sheet and evidence index distinguish live, Practice, recorded, emulator, local-test, and CI results. Deferred scope and open verification work are not described as complete.
- [ ] Every failure has a follow-up owner and recheck date, and no unresolved failure remains in a beat planned for live presentation.

### NO-GO conditions

Tick any that apply; any tick blocks GO until the issue is corrected and the affected run is repeated.

- [ ] A core live beat fails, produces an unexpected alert outcome, exposes private content, or cannot be completed on the exact demo build.
- [ ] Any required contrast ratio is below threshold or any required screen/theme remains unmeasured.
- [ ] Any required offline clip is missing, mislabeled, unusable offline, inconsistent with observed behavior, or contains personal information or credentials.
- [ ] Screen-privacy evidence comes from `demo/recording-build`, lacks build provenance, or shows private content in the capture.
- [ ] The timed run exceeds its limit, the presenters cannot execute the fallback path, or the evidence makes a claim that was not observed.
- [ ] Live release dependencies are unverified for a feature still planned as a live online demonstration.

### Sign-off

**Decision:** [ ] **GO**  [ ] **NO-GO**  
**Conditions / removed beats / required recheck:** ________________________________________________

“I confirm that this checklist records observed results for the stated build, that failures and fallbacks are labelled accurately, and that the go/no-go decision reflects the evidence above.”

**QA-06 lead / signature:** ____________________  **Date/time:** ____________________  
**Paired observer / signature:** ____________________  **Date/time:** ____________________  
**Follow-up owner:** ____________________  **Recheck date:** ____________________
