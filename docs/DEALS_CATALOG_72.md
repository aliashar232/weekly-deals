# Deals collection: 72 products and a darker shopping design

The collection contains twelve distinct ASINs in each of six categories: Pantry, Drinks, Home & Kitchen, Household, Baby and Electronics. The original three product IDs remain available, so saved items and cart entries survive this change. Existing products are not pruned and the legacy `deals` collection is not changed.

Every product has a genuine product-photo URL taken from its Amazon.ca listing. All 72 URLs were checked on November 17, 2026; the local QA copies returned valid image headers and display-sized dimensions. The provenance is recorded in `functions/scripts/catalog.sources.json`. These are curated listing records, not an official Amazon API feed. Images and availability can change; the image view has a labelled unavailable state.

The app loads the photos using Coil, fits the complete product inside a light panel, and disables disk image caching. Only HTTPS Amazon image hosts and product-image paths are accepted. No Firebase credentials, private information or Amazon WebView login cookies are attached to photo requests. Local UI tests use deterministic image responses, with verified photo fixtures used for visual QA; CI needs neither Amazon access nor any image/API key.

Percentage-off badges are **fictional sample offers**, requested for the prototype. They are labelled “Sample” on each product and cart row, explained beside the catalog, and explicitly identified as fictional in expanded details. No real Amazon prices or verified discounts are claimed. The shopping assistant is instructed to explain that these badges are fictional. Checkout still goes to Amazon, where the actual price, availability and payment are confirmed. No percentage is passed to Amazon as a coupon or discount.

The Deals cover uses forest green and charcoal, warm cream product cards, sage accents and muted gold offer labels. Product cards form a two-column grid. Six category tiles support direct browsing, with the existing filters, search, alphabetical sorting, saved items and cart controls retained. The private app receives deeper forest accents while preserving its saved light/dark preference. The teammate's Weather cover retains its own styling and routing.

Coil 3.3.0 is used to match the existing Kotlin compiler. Updating the whole compiler toolchain was unnecessary for this UI work.

The Pixel 7 was not modified during this work. Its existing teammate-signed installation still needs an update built with the original signing key to preserve its saved data. Do not uninstall it or clear its data to bypass the signing mismatch.
