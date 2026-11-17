# Weekly Deals: shopping and private navigation

The cover now has a cream and sage editorial layout, an original grocery photograph, category filters, curated/alphabetical ordering, expandable product cards, saved finds, a cart and Amazon.ca checkout. Saving, adding and switching sections have visual feedback and gentle transitions. Product prices are confirmed on Amazon, never invented or cached as a current offer.

The private survivor dashboard groups the existing features under Safety, People, Records and Settings. Back from a record returns to Records; Back from contacts or messaging returns to People. Quick Exit remains immediately available above every private destination. PIN verification, vault ownership, SQLCipher storage, screenshot protections and background locking remain in the existing root flow.

## Shopping data and checkout

The existing story 53–55 branches supply ASIN validation, the public catalog model, a separate Room cart database, bounded quantities, checkout links and a private WebView session. The new client reads `shoppingCatalog`, leaving `deals` and older installed apps' grocery data untouched. Only administrators can maintain shopping products. The collection now contains 72 products across six categories, with genuine Amazon photo URLs and explicitly fictional sample offer percentages. See DEALS_CATALOG_72.md for provenance and display details. Adding more products is a catalog task, not an app release.

Checkout opens Amazon.ca inside Weekly Deals. The customer signs in to their own Amazon account and Amazon handles price, availability, shipping, payment and confirmation. Weekly Deals cannot confirm an order or place one automatically. The existing browser session cleanup remains in place. No real order or payment was made during testing; a completed purchase has not been verified.

## Gemini

`askAssistant` is deployed in `northamerica-northeast1` on `com-example-myfirstapp-fb6da`. It calls the verified `gemini-3.5-flash-lite` Developer API model. The key belongs to the user's confirmed Free tier Gemini project. There is no paid-model fallback, web grounding or tool execution.

The key is stored in Secret Manager and bound only to this function. The owner explicitly approved enabling Secret Manager and accepted possible charges above its free allowance. No billing setting was changed. Existing Firebase backend services retain their existing billing plan; backend hosting, Firestore and Secret Manager are not guaranteed to cost zero.

The function requires Firebase sign-in. A transaction caps attempts at six per account per UTC day and forty across the app per UTC day, with a ten-second per-account cooldown. Failures also count toward the quota. It uses one maximum instance, no warm instances, a 30-second timeout and bounded input/output. Quota documents contain only counts, timestamps and a hashed account identifier; no conversation is stored. The default Firestore deny rule prevents clients from accessing these documents.

Online help is off until the person enables it for that screen visit. The UI explains that Google's unpaid service may use submitted content to improve products. The shopping assistant accepts short general shopping questions; users must not include personal information. Its convenience checks reject obvious PIN-like sequences and email addresses, but do not claim to detect every kind of sensitive text.

Private online help accepts only server-owned help topics. Typed private questions always use the local guide, even with online help enabled. No saved notes, messages, medical information, location, PINs or pairing codes are retrieved or uploaded. Neither assistant can send messages or alerts, pair accounts, place purchases or change app data. Chat and consent stay in memory and are discarded when the screen closes.

The local `.secret.local` file is ignored by Git and explicitly excluded from function uploads, alongside local environment files and emulator snapshots. Teammates do not need their own Gemini key. Never put it in `local.properties`, an APK, a commit, chat, a screenshot or a log.

## Phone update

The connected Pixel 7 currently has a teammate-signed installation. Android refused an in-place update with this laptop's signing key. The installed application and its data were left untouched. To preserve its PIN and records, the teammate must build this Production code using the original signing key, then install that APK over the existing app. Do not uninstall or clear storage to work around the signature check.

The project has laptop-only Compose/Robolectric checks for browsing, saving, cart review, private section navigation and the private Gemini boundary. Their screenshots use synthetic, empty screen state, not records from the phone. Existing shopping, checkout, catalog, help, PIN and locking tests remain relevant. Emulator security tests use `demo-deals`, not real user accounts. A live endpoint smoke test used a temporary synthetic account which was removed afterwards.

## Artwork

`app/src/main/res/drawable-nodpi/grocery_editorial.png` was generated with the built-in image generator as original editorial artwork. Prompt: photorealistic grocery still life on cream limestone, linen tote, pears, leafy greens, baguette and unlabelled oats jar; soft morning window light, muted sage and neutral colours, wide crop, no people, text, logos or product brands. It is not a photograph of an Amazon listing.

References: [Gemini pricing](https://ai.google.dev/gemini-api/docs/pricing), [Gemini terms](https://ai.google.dev/gemini-api/terms), [Firebase secrets](https://firebase.google.com/docs/functions/config-env).
