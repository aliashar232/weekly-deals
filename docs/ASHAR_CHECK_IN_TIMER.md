# Safety check-in: 64.1, 64.2, 64.3

Open the private survivor dashboard and choose **Check-in timer**. Enable Android's **Alarms & reminders** access, select a duration (1–1440 minutes), optionally add a private note (240 characters), then start. The two-minute preset supports the backlog demo. The active screen shows the due time, countdown, note, and the time of the cached location fix. **I'm safe — check in** and **Cancel timer** stop the timer before the deadline. Leaving the private screen or Quick Exit keeps an armed timer running.

The note stays local in a device-bound AES-GCM file in `noBackupFilesDir`, using a separate Android Keystore alias. The owner UID and saved location are encrypted with it. The note is never included in a notification, work request, alarm intent, or SOS payload. No new API key, billing service, database migration, or Firebase deployment is introduced.

A reminder appears up to one minute before expiry (30 seconds for a one-minute timer), using only **Your saved deal is ending soon** and neutral Weekly Deals wording. Tapping it opens a fresh cover task; the user must enter their PIN to reach the private check-in. There is no notification action that lets someone bypass the PIN or silently cancel the timer. Notification denial or a disabled channel does not disable missed-deadline processing.

At a missed deadline, the timer's stable random ID becomes the existing outbox's `clientAlertId`. The SOS uses the original owner and the most recent saved location available to this timer. The last fix is captured when arming, and subsequent foreground location refreshes copy newer fixes before returning, even if Quick Exit cancels the screen just after saving. There is no request for background location access or continuous tracking. No fix means an SOS without coordinates; the private UI makes that explicit. The existing SOS backend chooses recipients and applies #45 escalation. The private note is never attached.

The state changes to **SOS saved for delivery**, not a claim that anyone received it. Existing outbox retries handle offline delivery. **Location and alerts** opens the existing delivery/false-alarm cancellation flow (#15). At or after the deadline, the check-in/cancel buttons cannot suppress an already-due alert; use the existing false-alarm flow instead.

AlarmManager schedules the user-visible reminder and deadline with `setAlarmClock`. Both avoid the short-interval idle quota that can delay closely spaced allow-while-idle alarms. The Android alarm indicator and app name may therefore be visible while a timer is armed; the UI explains this before starting. WorkManager fallbacks and recovery broadcasts cover normal process restart, reboot after first unlock, app update, clock/time-zone changes, and restored alarm permission. Permission revocation can delay fallback execution. Android timing behavior is documented in [Schedule alarms](https://developer.android.com/develop/background-work/services/alarms).

The phone must be on. Force-stop prevents Android from delivering the app's scheduled work until the app is opened again. Network/server availability still controls actual SOS delivery. There is no claim of real-time delivery while powered off, force-stopped, or disconnected.

Account changes cancel the old timer and remove its note. An explicit owner check before saving an outbox item prevents a sign-in change during medical-data lookup from sending under a different account. Timer callbacks are idempotent; duplicate callbacks and crash retries use the same client alert ID. Timely check-in/cancellation stores the terminal state before cancelling alarms, so a racing stale callback cannot create an SOS. PIN reset and Erase my data clear the timer; erase also deletes its file and Keystore alias.

## Verification

Both the debug app and Android test APKs built successfully. All 58 focused JVM/Robolectric tests passed with zero failures, errors, or skips. This includes 25 new coordinator, encrypted-store, location-handoff, and SOS-ownership checks, alongside the existing outbox queue/worker and local-erasure tests.

All four API 36 native tests passed: native alarm registration/cancellation and on-time check-in; neutral notification contents with no private payload; reopening the encrypted fixture after leaving the screen and queuing one missed alert with its original fix; and navigation from the dashboard tile into the timer screen. The screenshots were reviewed for layout. The missed-deadline test advances a fixture clock; it is not a two-minute real-world delivery test.

Tests use a separate encrypted fixture and fake SOS sink. No real accounts or recipients were contacted, and no SOS was sent to Firebase. Full paired-account delivery (64.4), physical-device doze/reboot behavior, and force-stop recovery remain manual integration checks. The temporary test device is removed after verification; the existing Pixel device and SDK images are preserved.

The JVM run filters `ca.weeklydeals.app.data.checkin.*`, `OutboxQueueTest`, `OutboxWorkerTest`, and `LocalDataEraserTest`. The native test class is `ca.weeklydeals.app.CheckInTimerTest`. Other app and backend suites were not rerun for this feature.

## Manual integration demo (64.4 remains separate)

1. Use two test accounts that are already paired as survivor/trusted contact, with the existing SOS backend working.
2. On the survivor phone, save a location through Location and alerts. Return, start a two-minute check-in with fictional text, then Quick Exit.
3. Show the neutral reminder. Let the deadline pass, then inspect the trusted contact's alert and last-known coordinates. Distinguish queued from delivered on the survivor side.
4. Cancel the test alert through the existing false-alarm flow.
5. Start another two-minute timer and check in before expiry. Wait past its original deadline and show that no new alert appears.

The tracker workbook was read only. Do not mark 64.4's real paired-account delivery demo complete until that demo is performed.
