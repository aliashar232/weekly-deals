# Instacart checkout setup (story 108)

The cover basket can be sent to Instacart so the shopper picks a real local store and checks out there.
Amazon.ca stays the default and the fallback. The button only appears when an API key is configured.

## Get a key
1. Apply for the Instacart Developer Platform at https://docs.instacart.com/developer_platform_api/ (create a developer account, then request an API key).
2. Start with the **development** key; it works against `https://connect.dev.instacart.tools`. A production key uses `https://connect.instacart.com` (the default in the app).

## Where to put it
Add one line to `local.properties` (git-ignored, never commit it):

```
INSTACART_API_KEY=your-key-here
```

A Gradle property (`-PINSTACART_API_KEY=...`) or an `INSTACART_API_KEY` environment variable also works. It is read into `BuildConfig.INSTACART_API_KEY`, empty by default.
A development key needs the host changed: use `InstacartLinks.DEVELOPMENT_HOST` as the `baseUrl` where `InstacartLinks` is created in `MainActivity.kt`.

## What is sent
Only product names and quantities (via `line_item_measurements`, unit `each`), with the neutral title "Weekly basket" (`POST /idp/v1/products/products_link`, `Authorization: Bearer <key>`). Nothing about the user. The returned link opens in the same private in-app browser as Amazon checkout, which is wiped on close.

## Demo
1. Rebuild with the key set, open the cover, add a few deals.
2. Open the Cart tab: below "Check out on Amazon" there is "Shop at a local store".
3. Tap it: the Instacart page opens in the private browser; pick an Edmonton store there. With no network it shows a short error and Amazon still works.
