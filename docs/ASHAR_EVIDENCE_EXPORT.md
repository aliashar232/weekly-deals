# Evidence export: 65.1, 65.2, 65.3

Open the survivor dashboard, choose **Settings → Export evidence**. Select the original creation-date range and Notes, Security events, or both. The end date includes that entire calendar day in the phone's time zone. Last 7 days and Last 30 days are shortcuts; the two date buttons open calendar pickers.

Choose **Create PDF to preview** or **Create and share PDF**, then enter the six-digit privacy PIN without `#`. Each new export requires the existing PIN check, with the same attempt limits as unlocking. The Android viewer chooser or share sheet opens only after verification and generation succeed. A PDF viewer must be installed for previewing. Choosing another app can cause that app to save or upload its own copy.

The PDF includes the selected entries' current saved title and body, stable entry IDs, original creation times, last-update times, and attached photos. All report timestamps are explicit UTC instants with their stored precision. Photo times mean when an attachment was saved, not the camera capture time. Exports are not a revision history or a cryptographic proof of events. Original database values are never modified by exporting.

No new API, key, billing, Firebase deployment, or database migration is needed. Existing entries/photos are read from SQLCipher through Room. A transaction selects matching text and photo metadata; photos are fetched individually and their byte arrays are wiped after rendering. A missing/unreadable attachment fails the export instead of silently omitting it. Long text wraps across numbered pages. Photos scale to fit the page; the stored originals remain unchanged. An export is limited to 100 pages, 24 MB, and 16 million decoded photo pixels to bound native PDF memory. Larger selections request a shorter range.

The generated PDF exists only in process memory. A non-exported, read-only content provider supplies a seekable descriptor, with access granted to the exact URI through the Android intent. It expires after ten minutes; the next export replaces it. Expiry, replacement, and Erase my data wipe the buffer and revoke grants. Process death also removes the temporary export. Copies already read or saved by another app cannot be recalled. There is no plaintext cache file or automatic cloud upload.

Leaving the page, Quick Exit, or backgrounding cancels unfinished work, clears the PIN dialog, and discards an unhanded result. After an approved PDF has been handed to Android, it remains available for its short lifetime while the private app locks normally.

## Verification

Verified on November 14, 2026:

- Debug app APK and Android test APK build successfully.
- 59 focused JVM/Robolectric tests passed, with no failures, errors, or skips. These include 18 new export tests plus existing PIN, note, and erase-data regression tests.
- All five API 36 device tests passed in the final run. They verify wrong-PIN rejection, a seekable multipage PDF with the attached photo, denial of ungranted shell-UID access, removal of an exported URI, cancellation on leaving/backgrounding, empty selections, and the actual Android ChooserActivity.
- The three-page synthetic PDF was rendered and inspected. Text extraction confirmed all 120 body lines appear exactly once and the PDF's creation, update, and attachment labels match the exact stored instants. The fixture edits its note before exporting so the creation and update instants differ.

The checks use synthetic records in a separate encrypted test database, with no real accounts or PINs. A separate temporary API 36 device was used and removed after verification. Unrelated Messages/Google Play services startup interruptions were disabled on that disposable device; no changes were made to the existing Pixel device. No recipient was chosen or file sent. The tracker workbook was read only and has not been marked complete automatically.

The JVM run used `:app:testDebugUnitTest` filtered to `ca.weeklydeals.app.data.export.*`, `ca.weeklydeals.app.ui.export.*`, `NoteRepositoryTest`, `PasscodeGateTest`, and `LocalDataEraserTest`. The native class is `ca.weeklydeals.app.EvidenceExportTest`. Other app/backend suites were not rerun for this feature.

## Manual demo (65.4 remains a separate tracker task)

1. Save a fictional note with a photo and a security event. Edit the note later so its created and updated times differ.
2. Export a week containing both entries. Try the wrong PIN once: no PDF or share sheet should open.
3. Use the correct PIN and preview the PDF. Check the original creation time, updated time, UTC labels, text, attached photo, and photo attachment time.
4. Return through the cover/PIN if the app locked, repeat the selection, then choose Create and share PDF. Show the Android share sheet without sending private information to anyone.
5. Select Notes only, then Security events only, and check each PDF contains only that type. Try a date range with no entries.
6. Start an export and leave the page before it finishes. No viewer or share sheet should appear afterward.

Do not mark 65.4's personal demo complete until that demo has actually been performed.
