# Innoq TV Store

An Android TV-friendly app catalog client written in Kotlin and Java. It runs
on Android 5.0 (API 21) through Android 10 (API 29). Its bundled list opens
Aptoide search results; an operator can also configure an HTTPS catalog of
authorized APKs, which the app verifies by SHA-256 before handing them to
Android's package installer.

## Build

Install JDK 17 or newer, Android SDK Platform 35, and Gradle 8.9 or newer. From
the repository root, run:

```shell
gradle assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Install it
on an Android TV device or emulator running Android 5–10. Android 8 and newer
also require allowing Innoq TV Store to install unknown apps in system
settings; the app opens that settings screen when needed.

## App links and Innoq APK catalogs

The bundled catalog includes an official Aptoide search link for each app
name. Selecting an app opens its Aptoide result; Aptoide controls availability,
downloads, and installation. This does not copy or host Aptoide APKs.

To offer APKs you are authorized to distribute, publish a JSON document with
an `apps` array over HTTPS. Enter its URL in the Android app or website and
load it. Cross-origin website catalogs must allow CORS from the website's
origin. An Innoq APK entry looks like:

```json
{
  "apps": [
    {
      "id": "sample-player",
      "name": "Sample Player",
      "packageName": "com.example.tvplayer",
      "developer": "Example Studio",
      "description": "A video player designed for TV.",
      "category": "Video",
      "version": "1.0.0",
      "tvSupported": true,
      "minApi": 21,
      "maxApi": 29,
      "innoqHosted": true,
      "apkUrl": "https://downloads.example.com/sample-player.apk",
      "sha256": "REPLACE_WITH_THE_64_CHARACTER_APK_SHA256"
    }
  ]
}
```

Each direct APK entry must include `packageName`, `apkUrl`, `sha256`,
`tvSupported: true`, and the Android API range it supports. `apkUrl` must be
an HTTPS URL. Generate the checksum from the exact APK you publish (for
example, `certutil -hashfile sample-player.apk SHA256` on Windows). Only
include apps you have permission to distribute, and verify that each APK
targets Android TV and supports the declared API range. Entries with
`tvSupported` set to `false`, or API ranges that do not include the device,
are not shown.

An Aptoide search entry uses `storeSearch: true` and an official Aptoide
`aptoideStoreUrl`, for example
`https://en.aptoide.com/search?query=Sample+Player`. It opens Aptoide; it does
not make the APK an Innoq download.

The client uses Android's DownloadManager and package installer. It cannot
install apps silently, bypass Android's unknown-app settings, or guarantee an
APK will run on a particular TV; those decisions remain with Android and the
app publisher.

## Host the website

[`scripts/import_applications.py`](scripts/import_applications.py) imports the
unique names from `applications.txt` into the website catalog and Android
asset catalog, with one Aptoide search link per app. It generated 281 entries
from the provided list, removing duplicate names.

The standalone web store is in [`website/`](website/). The repository-root
[`index.html`](index.html) redirects to it, so GitHub Pages can publish from
the repository root. You can also deploy the `website/` directory directly
to any static HTTPS web host. It starts with the imported Aptoide links in
[`website/catalog.json`](website/catalog.json); rerun the import script to
update it from the text list. The browser store provides app search,
categories, sorting, and Aptoide links. Users can enter a hosted catalog URL in the page;
the browser remembers that URL locally. To make the APK catalog the default
for all visitors, publish it as `website/catalog.json`. The website supports
an optional `iconUrl` containing an HTTPS app icon URL.

On Android TV, open the deployed page in a browser to browse the imported list
without installing the Innoq Store app. Aptoide links open Aptoide search
results; authorized Innoq APK links download from the configured catalog.
Android requires the device owner to approve APK installations. Only
distribute apps you have permission to publish, and serve the website, catalog,
and APKs over HTTPS.
