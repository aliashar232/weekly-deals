# UI state handoff

These screens demonstrate UI behavior with local sample data. They do not create accounts, authenticate users, fetch deals, or send password-reset emails. Firebase remains the backend team's integration task.

## Review in Android Studio

Open `AuthScreen.kt` or `CoverScreen.kt` and choose **Split** or **Design**. The named previews show the normal screen and the loading, error, empty, and success variants. Success is relevant to account actions; empty is relevant to grocery lists.

## Review in the running prototype

1. Launch the app to see a short deals-loading state before the sample products appear.
2. Open **Saved** before saving a product. **Browse deals** returns to Home; a product's heart adds it to Saved for this session.
3. Search for a product that is not in the sample catalogue. **Clear search** restores the list.
4. Open **Login / Sign up**, fill the form with fictional details, and submit. A short loading state leads to a success confirmation. **Continue to Weekly Deals** returns to the grocery cover.
5. Use `offline@example.com` with any locally valid password to demonstrate an account connection error. Edit the email to `designer@example.com` and retry to demonstrate recovery. This is a fixed UI scenario; no network request is made.
6. During submission, use Back to return to the cover. The delayed demo result is cancelled. Backgrounding a private screen also exits to the cover.

A newly entered privacy PIN becomes the session's demo PIN only after the Create Account success confirmation is continued. Restarting the app restores `#482913`. The sample PIN gate is not authentication or encryption.

## Screen behavior

| Screen / state | Visual and interaction | Backend integration |
| --- | --- | --- |
| Account / Idle | Editable fields with inline validation | Accept email/password and a local PIN setup request where applicable |
| Account / Loading | Progress indicator, explicit operation label, disabled fields and submission | Start the request, prevent duplicate submission, retain Back navigation |
| Account / Error | Readable error feedback, retained inputs, submission available for retry | Supply a safe user-facing error message; clear stale errors on edits or a new attempt |
| Account / Success | Confirmation replaces the form; Continue returns to Weekly Deals | Show only after confirmed success; clear secret inputs; keep local PIN setup separate from remote authentication |
| Deals / Loading | List area shows progress; navigation remains available | Load products through a repository |
| Deals / Error | Recovery message and Try again | Retry the failed operation and return to Loading |
| Saved / Empty | Explanation and Browse deals | Supply the current saved-product IDs |
| Search / Empty | No deals found and Clear search | Distinguish an empty result from a failed request |
| Catalogue / Empty | No deals available and Check back soon | Supply an empty product list after a successful fetch |

## Connection points

- `AuthScreen` accepts `AuthUiState`: `Idle`, `Loading`, `Error`, or `Success`, plus an optional message.
- `onCreateAccount(email, password, pin)` and `onLogin(email, password)` provide form values for the integration layer. Password confirmation and PIN confirmation stay in UI validation.
- `onContinue` handles leaving the success screen; `onDismissError` resets feedback when fields change. The backend developer should own state transitions through a ViewModel/repository.
- `CoverScreen` accepts `CoverUiState`, a product list, `onRetry`, and `onClearSearch`. `Ready` with an empty result produces the appropriate empty view.
- `MainActivity.kt` is the local demo state host. Replace its delays and the `offline@example.com` rule with real results during integration.

## Trusted contacts handoff

The **Your space → Trusted contacts** tile opens `TrustedContactsScreen`. It has empty, loading, error, and populated previews, plus add/edit/remove flows. In the running prototype, entries live in memory only until Quick Exit; no contact or SOS message is sent.

- `TrustedContactsUiState` supplies contacts, loading, and a user-safe error message. Map the existing `ContactRepository.observeAll()` flow into this state after the private database is unlocked.
- `TrustedContactUiModel` carries display fields and connection status. Map `pairedUid != null` to `paired`; keep priority ordering from the local repository.
- `onSaveTrustedContact(id, draft)` uses a null id for add and an existing id for edit. Persist the phone, email, private note, stay preference, SOS recipient preference, and relationship in the encrypted local database. `privateNote` is local-only.
- `onRemoveTrustedContact(id)` and `onSetSosRecipient(id, selected)` are local actions. SOS selection is only a preference; this prototype does not deliver alerts.
- `onInviteTrustedContact(id)` receives only the opaque local contact id. Keep `pairingAvailable` false until the pairing flow exists, then set it true and update `paired` from backend state. Do not send the local phone number, email, or private note to the pairing service.
- `onRetry` retries the contact load. Keep the current UI state contract so Loading and Error remain visible and recoverable.

Keep Quick Exit and background-exit behavior when connecting real requests. Cancel or disregard late private callbacks after exit, and never repeat a submitted `#PIN` in search-result copy or logs. Grocery empty views intentionally contain only ordinary shopping language.

## Acceptance checks

- Submitting twice during Loading does not create a second operation.
- Error recovery preserves input and clears the previous error when edited.
- Success remains visible until Continue.
- Back or backgrounding during a pending submission does not allow a late result to reopen private navigation or change the demo PIN.
- Browse deals and Clear search leave navigation usable and restore the expected products.
- State text and actions remain readable and reachable on short screens and with larger font sizes.
