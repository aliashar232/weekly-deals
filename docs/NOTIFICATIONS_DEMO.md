# Notifications demo (#7, #28)

Manual acceptance checks for tasks 7.4 and 28.3, from the design document 3.3.6.a and 4.3:
"A trusted person and an admin each send a message; the survivor's phone shows only 'New deal found!'".

## How it works

- A chat message written to `conversations/{id}/messages` runs the `onMessageCreated` Cloud Function. For each other member it writes an entry to `users/{uid}/inbox` (type and conversation only, no text) and sends a **data-only** FCM push carrying just `{type: "new_message"}`.
- On the phone, `DealsMessagingService` reads only `type` and `CoverNotifier` posts **"New deal found!"** on the "Deal alerts" channel. Tapping it always opens the cover app; the PIN is still needed.
- After unlock, the **Updates** tab of the real app lists the inbox with real wording ("New message from Alex Sample"), using contact names from the encrypted local database. Tapping an update opens that chat and marks it read; the tab shows an unread badge.
- Every role sees the same cover wording.

## Setup

The Firebase emulators cannot deliver pushes, so this demo needs the demo Firebase project and devices with Google Play services.

1. Deploy the rules and functions to the demo project: `firebase deploy --only firestore:rules,functions`.
2. In the ignored `local.properties`, set `firebase.projectId`, `firebase.apiKey`, `firebase.appId`, `firebase.senderId` (the project number) and `firebase.useEmulator=false`.
3. Install the app on two devices. Device A: create a survivor account. Device B: a trusted account. Use fake names and 555 phone numbers only.
4. On A, accept **Get deal alerts?** (Allow). Pair A and B with an invite code from Trusted contacts.

## 28.3: a message shows only a deals notification

1. Lock device A, or leave it on the cover app.
2. On B, send a message to A.
3. **Pass:** A shows "New deal found!" from Weekly Deals, on the lock screen and in the shade. The notification shows no name, message text or count.
4. Tap it. **Pass:** the grocery cover opens, not the real app.

## 7.4: notifications at different times, none showing real content

Send messages from B while A is in each state:

| Device A state | Expected on A |
| --- | --- |
| Screen off | "New deal found!" only |
| Cover app open | "New deal found!" only |
| Real app unlocked | "New deal found!" only; the Updates badge counts up |
| App swiped away | "New deal found!" only |
| Notifications refused in system settings | Nothing outside the app |

Then unlock A with `#` and the PIN and open **Updates**. **Pass:** every message sent above is listed once, newest first, as "New message from (B's contact name)", including those sent while notifications were refused. Tapping one opens the chat and clears its unread dot.

Also check: sign out on A, then send from B. **Pass:** A gets no notification.

## Not covered yet

- Admin and support-staff messages: anonymous support (#34) has no message path yet. When it writes to `conversations/{id}/messages`, the same function notifies the survivor with no changes.
- "Your list was updated" (SOS acknowledged): the wording exists, but `acknowledgeAlert` (#44) does not send it yet.
