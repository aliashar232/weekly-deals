# Weather cover demo (#67-#72)

Manual acceptance demo script for the selectable weather disguise cover (Stories 67-72).

## How it works

- The application is a disguised safety app. The primary visible cover is normally a grocery "Weekly Deals" app. A second selectable cover looks and functions like an ordinary weather app.
- Selecting the disguise: unlock the hidden app (type `#` followed by the 6-digit PIN in the cover search bar), navigate to Settings, tap "Disguise", and choose "Weather" (or "Grocery deals"). The selection is stored on the phone in plain preferences and takes effect the next time the app locks or Quick Exit is triggered. The default disguise is Grocery deals.
- Weather cover features: includes a city search bar ("Search for a city"), current weather conditions, a 24-hour hourly strip, a 7-day forecast, saved cities, and footer text "Data: Open-Meteo.com". Live data is retrieved from Open-Meteo without requiring an API key. When offline, it displays the last retrieved forecast or bundled sample data for Edmonton, never displaying an error screen.
- Unlocking from the weather cover: type `#` followed by the 6-digit PIN into the city search bar and submit. Entering an incorrect code displays "City not found", matching the response for an unknown city name. Attempt counters and lockouts operate unchanged in the background; the emergency alert code also triggers silently when submitted.
- Quick Exit and automatic lock: leaving or locking the hidden app returns to whichever cover is currently selected.
- Data Erase: triggering Settings > Erase my data deletes the cached forecast, saved cities, and cover preference, resetting the app to the default Grocery deals cover.

## Setup

1. Build and install the debug APK on an Android 12+ phone or emulator.
2. Ensure internet connectivity is enabled.
3. Launch the app to the default Weekly Deals cover.
4. Create an account and set a 6-digit Privacy PIN from the Deals cover (account creation is accessible only from the Deals cover).

## Demo steps

1. **Choose disguise**
   - In the unlocked app, navigate to Settings > Disguise.
   - Select "Weather" (default is "Grocery deals").
   - Tap Quick Exit or trigger lock.
   - **Pass:** The app locks and immediately displays the Weather cover.

2. **Weather cover looks real**
   - Inspect the Weather cover interface.
   - **Pass:** The screen shows a city search bar ("Search for a city"), current weather conditions, a 24-hour hourly forecast strip, a 7-day forecast, saved cities, and footer text reading "Data: Open-Meteo.com". Weather data loads cleanly from Open-Meteo with no placeholder or debug markers.

3. **Unlock from weather search**
   - Tap the "Search for a city" search bar, enter `#` followed by the 6-digit PIN, and submit the search.
   - **Pass:** The app intercepts the PIN and unlocks directly into the private safety app space.

4. **Wrong code gives "City not found"**
   - Lock the app to return to the Weather cover.
   - Tap the search bar, enter `#` followed by an invalid PIN (for example, `#000000`), and submit.
   - **Pass:** The screen displays "City not found", exactly identical to searching for a non-existent city. No PIN error, failed attempt message, or security warning appears. Attempt counters and lockouts update silently. (Typing the configured emergency alert code also executes silently).

5. **Quick Exit returns to weather**
   - Unlock the private app using `#` and the valid PIN.
   - Tap Quick Exit.
   - **Pass:** The app closes the private space immediately and returns to the Weather cover, not the grocery deals cover.

6. **Offline (airplane mode) shows last forecast**
   - Enable airplane mode or disconnect data on the emulator/device.
   - Open or refresh the Weather cover.
   - **Pass:** The screen displays the last fetched forecast or bundled sample data for Edmonton. No network error screen, toast, or crash dialog is displayed.

7. **Switch back to Grocery deals**
   - Unlock the private space, open Settings > Disguise, and select "Grocery deals".
   - Tap Quick Exit.
   - **Pass:** The app locks and returns to the Weekly Deals grocery cover.

8. **Data Erase clears cover cache and returns to deals cover**
   - Unlock the app, go to Settings > Disguise, select "Weather", and lock to confirm weather cover is active.
   - Unlock the app again, navigate to Settings > Erase my data, and confirm with the PIN.
   - **Pass:** Cached weather forecasts and saved cities are deleted, the disguise setting is reset, and the app locks back to the default Weekly Deals cover.

## Checks that must NOT happen

- Nothing on the weather cover mentions PINs, access codes, private spaces, or hidden features.
- An invalid PIN or secret code must never display an "incorrect PIN", "authentication failed", or security error; it must only display "City not found".
- The weather screen must never display a network error banner, connection failure popup, or broken layout when offline.
- Weather data requests must never require API keys or prompt for third-party account credentials.

## Known limits

- Notification wording is still in the deals style ("New deal found!") on both covers; weather-themed notification wording is planned as a follow-up.
- Creating an account and trusted/admin sign-in are accessible only from the Deals cover.
- The weather cover has not been tested on a physical phone yet.
- Weather functionality requires an active internet connection for live data updates.
