# Simulated satellite SOS (47.2, 47.4)

**This is a simulation. Nothing in the app sends anything by satellite.**

## Why it is simulated
47.1 (Gurshmeer, `docs/research/47.1-satellite.md` on `feature/sprint2-landing`) found that no
public Android API can send a message by satellite: `SatelliteManager` (API 36) only reports
satellite state, and Pixel Satellite SOS is Google's own flow to emergency services, which cannot
reach our trusted contacts. The decision was a channel interface with a simulated implementation,
labelled as simulated everywhere, and never implying real satellite delivery to a survivor.

## What happens
1. Every SOS (Share location "Send emergency alert", the secret alert code, the sound countdown)
   goes through `OutboxQueue.queue`, which queues the full SOS for `sendDistressAlert` as before.
2. At that moment `AndroidNetworkCheck` looks at the phone's networks
   (`ConnectivityManager` + `TelephonyManager`, only the install-time `ACCESS_NETWORK_STATE`
   permission, so no prompt). If the phone has a cellular radio but **no cellular network with
   internet**, the queue also stores a compact copy (`OutboxKind.SATELLITE_SOS`, outbox key
   `satellite-<clientAlertId>`). A phone whose carrier service sits behind an active Wi-Fi counts as
   having a cell network; a Wi-Fi-only tablet never uses the channel.
3. The outbox worker sends the full SOS first, then the compact copy through `SosChannel`. Today the
   only implementation is `SimulatedSatelliteChannel`: **whenever any internet path exists (Wi-Fi in
   the demo) it calls the `relaySatelliteSos` callable, which plays the satellite gateway.** With no
   path at all it stays queued and retries like any outbox item.
4. Both use the same `clientAlertId`, so the server keeps **one** alert (`alertIdFor(uid, id)`):
   - relay first: it creates the alert exactly like `sendDistressAlert` (shared `raiseAlert` code),
     plus `via: "satellite_simulated"`, `satelliteRelayedAt` and `shortMessage`. The full SOS that
     follows changes nothing, except that it attaches its medical details (the compact copy never
     carries any) while the alert is still active.
   - full SOS first: the relay only adds `via`, `satelliteRelayedAt` and `shortMessage`.
   - Trusted contacts are notified once, by whichever call created the alert.
5. The survivor (hidden app only, Share location screen) sees "... a short SOS also went via
   simulated satellite (a demo stand-in, not a real satellite link)" or, while still queued, that it
   is waiting for the simulated satellite channel. The secret code and sound paths stay silent: the
   cover shows nothing, as before.
6. The trusted contact's alert card (47.4) shows "Sent by satellite (simulated): ... not a real
   satellite link" and "Their message: ..." with the survivor's chosen message (47.3).

## The survivor's message (47.3)
Hidden app → Settings → **Satellite SOS message**. The survivor picks one of four presets or
writes their own, ahead of time: an SOS from the cover (alert code, sound countdown) has no screen
to ask on, and design doc 3.2.5.a.i calls it the "preset help message".
- Presets: "SOS - I need help." (the default, `CompactSos.DEFAULT_MESSAGE`), "I can't talk. Please
  call 911 for me.", "I'm not safe. Please come to my location.", "Please check on me. Don't call
  my phone." The Spanish hidden app shows Spanish presets; accents are dropped when saving, because
  the contract below allows only plain letters.
- Their own words are tidied the same way (`CompactSos.normaliseMessage`) and must fit the contract;
  otherwise Save shows an error and the old message stays.
- Saved in `PrivateSettingsStore` (Keystore-encrypted, version 3 of the file), which can be read
  while the app is locked and is deleted by Erase my data. Never logged.
- `OutboxQueue` reads it only when it queues a satellite copy. If nothing is saved, or it is
  unreadable or invalid, the copy carries the default, and the SOS is never held up.
- Only the compact copy carries it. The full SOS through `sendDistressAlert` has no message field;
  adding one belongs with the SMS story (3.2.5.a.i).

## The compact SOS contract
`CompactSos` / `relaySatelliteSos` take `{ clientAlertId, lat?, lng?, msg? }`:
- `clientAlertId`: the full SOS's id, `[A-Za-z0-9_-]{8,64}`.
- `lat`, `lng`: together or not at all, rounded to 5 decimals (about 1 m); no accuracy or time.
  Without them the server falls back to the last shared location, as `sendDistressAlert` does.
- `msg`: 1 to 100 characters of `A-Z a-z 0-9 space . , ! ? ' ( ) : -`; the survivor's message
  (see above).
- Encoded as JSON it stays within `CompactSos.MAX_WIRE_BYTES` (256), even at the limits.
- The app never adds medical details, names or message text from chats. A message the survivor
  writes themselves goes to their trusted contacts as written.

## Still to do
- A real satellite channel, if one ever becomes possible, replaces `SimulatedSatelliteChannel`
  only.
- **47.5 (Gurshmeer), demo:** deploy functions (`relaySatelliteSos` is new). On the survivor phone
  turn on airplane mode, then turn Wi-Fi back on, and send an alert from Share location: the
  message mentions the simulated satellite. On the trusted phone, refresh the dashboard to see the
  "Sent by satellite (simulated)" card. Say out loud that it is simulated.

## Limits worth saying in the demo
- It is not satellite: the "satellite" hop is just another HTTPS call over Wi-Fi.
- With no internet at all nothing can leave the phone; both copies wait in the outbox.
- The survivor's "via simulated satellite" note is remembered only until the app process ends.
