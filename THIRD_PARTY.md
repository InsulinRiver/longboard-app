# Third-party software and nutrition data

Longboard is Apache-2.0 (`LICENSE`, Copyright 2026 Insulin River LLC). It vendors or copies no outside source code.
A search of this repo found no Nightscout source and no AndroidAPS source. Nightscout is only called over its
HTTP API. AndroidAPS is only opened on its launcher screen. Neither program is included, linked, or adapted here.

Values may be out of date; check the restaurant's current nutrition info.

## Nutrition catalog

The app reads `android/app/src/main/assets/nutrition/official/catalog.json`. Each shipped row has an item name, nutrition numbers, and a public `source_url`. Raw chain HTML, PDFs, and API responses are not distributed. `catalog/official/raw/` is gitignored. See `catalog/official/README.md`.

Chains with shipped US rows, and the public page those numbers were read from:

| Chain | Public source |
|---|---|
| Chick-fil-A | https://www.chick-fil-a.com/nutrition-allergens |
| Burger King | https://bk-use1-prod.sites.rbictg.com/nutrition/nutrition.pdf |
| Sonic | https://assets.ctfassets.net/whnlxz6bna9d/665Hn9SdgyT53pJgF9cmkK/090ae5fe05d8cd9643fb98fcde32ef1a/61667-1_FEE_0926_NUTBRO_SEPTEMBER_FA_rg_WCAG.pdf |
| McDonald's | https://www.mcdonalds.com/dnaapp/itemList?country=US&language=en&showLiveData=true |

Wendy's US rows are not shipped. https://www.wendys.com/nutrition publishes a United Kingdom nutrition PDF and no US carbohydrate table that could be matched item for item. No Wendy's value was estimated. Starbucks has no shipped rows. Twenty-two Chick-fil-A item links that pointed at an ordering host were retargeted to the public nutrition-allergens page. The numbers on those rows were not changed.

`as_of` on each chain is the retrieval date of the shipped rows, or null when no rows are shipped.

## Python packages

The Python packages below are installed from PyPI at the exact versions and sha256 hashes in `requirements.lock`
(`pip install --require-hashes -r requirements.lock`); none of their files are in this repo.
Licenses are as declared in each package's own metadata (checked 2026-10-28 from the installed packages).

| Package | Version | License | Why it's here |
|---|---|---|---|
| pydantic | 2.14.1 | MIT | data models (direct dependency) |
| pydantic-core | 2.50.1 | MIT | used by pydantic |
| annotated-types | 0.8.0 | MIT | used by pydantic |
| typing-extensions | 4.16.0 | PSF-2.0 | used by pydantic, pydantic-core, typing-inspection |
| typing-inspection | 0.4.4 | MIT | used by pydantic |
| pytest | 9.2.0 | MIT | tests only (direct dependency) |
| iniconfig | 2.3.1 | MIT | used by pytest |
| packaging | 26.3 | Apache-2.0 OR BSD-2-Clause | used by pytest |
| pluggy | 1.7.0 | MIT | used by pytest |
| pygments | 2.21.0 | BSD-2-Clause | used by pytest |

## Android dependencies

Android dependencies are resolved from Google Maven and Maven Central. Versions are the ones in `android/app/build.gradle.kts` (checked 2026-11-14). None of their source is copied into this repo.

| Component | Version | License | Why it's here |
|---|---|---|---|
| AndroidX Compose (BOM: ui, foundation, material3) | 2024.12.01 | Apache-2.0 | phone UI |
| androidx.activity | 1.9.3 | Apache-2.0 | activity and Compose setup |
| androidx.core | 1.15.0 | Apache-2.0 | AndroidX basics |
| androidx.lifecycle | 2.8.7 | Apache-2.0 | view models |
| kotlinx-coroutines-android | 1.9.0 | Apache-2.0 | background reads |
| androidx.security:security-crypto | 1.0.0 | Apache-2.0 | encrypted token storage |
| play-services-auth | 21.3.0 | Android Software Development Kit License | on-device Google sign-in |
| JUnit | 4.13.2 | EPL-1.0 | Android unit tests only |
| org.json:json | 20240303 | Public Domain | unit tests only (the app uses the platform JSON library) |
| sqlite-jdbc | 3.47.1.0 | Apache-2.0 | unit tests only |

The Meta Wearables SDK (`com.meta.wearable:mwdat-core` and `mwdat-display`) is pulled via Gradle under Meta's own terms. It is not Apache-2.0, and it is not vendored in this repo. No Meta application id or client token is committed. Missing credentials stay at the placeholder `0`.

The Android app bundles Inter, under the SIL Open Font License. The license text is kept in the repo.

| Font | License file |
|---|---|
| Inter (The Inter Project Authors) | `android/app/src/main/assets/licenses/Inter-OFL.txt` |

Not part of Longboard, not distributed with it:

- **Python 3.13** standard library (PSF-2.0) runs Longboard.
- **Nightscout** (AGPL-3.0) is only talked to over its HTTP API. Longboard doesn't include, link or adapt any Nightscout code.
  The local authentication probe from 2026-10-28 was written to run inside a Nightscout checkout and follows the setup
  pattern of Nightscout's own tests, so it is kept outside the repo (git-ignored `local/`); see `docs/nightscout-auth.md`.
- **AndroidAPS** (AGPL-3.0) is not included. The phone app only opens its launcher screen.
