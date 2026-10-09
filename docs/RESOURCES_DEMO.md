# Story 9: Resources demo

1. Run the app from Android Studio and unlock your private space with your existing PIN.
2. Open **Resources**. The directory groups saved entries into Hotlines, Shelters, Legal support,
   Counselling, and Crisis lines; categories without entries are omitted.
3. Tap **Call** beside a listed service. It opens the phone dialer with the number filled in.
   A call is placed only if you choose to place it in the dialer.
4. Tap **Website** to open the service's website in a browser. Leaving the app triggers its existing
   Quick Exit/background lock behavior. Unlock again to return to Resources.
5. Tap **Refresh directory**. A successful refresh saves published Firestore records into the
   encrypted local database; bundled services remain available as fallback entries.
6. Use Quick Exit, unlock again, and confirm that the saved directory remains available offline.

## Test a published update locally

Use the existing Firebase emulator setup in functions/README.md. Sign in to an emulator account
before unlocking: Firestore rules permit resources reads for signed-in users only. Never weaken
those rules or supply real personal information for a demo.

In the Firestore emulator dashboard, add a document to the **resources** collection with these fields:

    Document ID: story9-demo
    name: Demo support service
    category: SHELTER
    phone: +17805550100
    website: https://example.org/
    address: Fictional demo address
    open24h: false

Return to the app and refresh. The demo entry should appear under Shelters. After stopping the
emulators, the entry should remain in the local list and a refresh should report failure without
removing saved services. The demo number is fictional; do not place a call to it.

Document IDs identify published records. A record with a bundled ID, such as default-fvil,
overrides that bundled record on refresh. Category must be one of HOTLINE, SHELTER, LEGAL,
COUNSELLING, or CRISIS. name is required; phone, website, and address are optional strings,
and open24h is an optional boolean. An empty or invalid snapshot leaves the saved directory intact.
Client writes remain prohibited; publish through the emulator dashboard or trusted admin tooling.

## Automated verification

The repository, ViewModel, and Firestore-adapter JVM tests cover seeding, legacy websites,
server-only reads, validation, refresh failures and timeout, and preservation of personal resources.
ResourcesScreenTest captures dialer/browser intents without calling a real service or opening
a real website. ResourcesPersistenceTest reopens an isolated SQLCipher database to check the cache.