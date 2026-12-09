# Innoq TV Store

An Android TV-friendly app store client written in Kotlin and Java. It runs on
Android 5.0 (API 21) through Android 10 (API 29). A store operator hosts the
catalog JSON and APK files over HTTPS; the app displays compatible TV apps,
downloads selected APKs, verifies their SHA-256 checksums, and hands them to
Android's package installer. Android always asks the device owner to confirm
an APK installation.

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

## Host a catalog

Publish a JSON document with an `apps` array and serve it over HTTPS. In the
store app, enter that document's URL and choose **Load store**. An entry can
either be an Innoq-hosted APK (with its SHA-256 checksum) or a link to an
official Google Play or Aptoide listing:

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
      "apkUrl": "https://downloads.example.com/sample-player.apk",
      "sha256": "REPLACE_WITH_THE_64_CHARACTER_APK_SHA256"
    }
  ]
}
```

For an original-store listing, use `sourceStore` (`google_play` or `aptoide`)
and a `storeUrl` on the corresponding official domain instead of the APK
fields. The app opens that listing; installation and device compatibility are
handled by the original store. Generate the checksum from the exact APK you
publish (for example,
`certutil -hashfile sample-player.apk SHA256` on Windows). Only include apps
you have permission to distribute, and verify that each APK targets Android
TV and supports the declared API range. Entries with `tvSupported` set to
`false`, or API ranges that do not include the device, are not shown.

The client uses Android's DownloadManager and package installer. It cannot
install apps silently, bypass Android's unknown-app settings, or guarantee an
APK will run on a particular TV; those decisions remain with Android and the
app publisher.

## Search Google Play and Aptoide

The Android app and website include buttons to search Google Play and Aptoide
using the entered search term (or "Android TV apps" when the search is empty).
These links open the original stores. They do not import store databases or
copy/rehost APKs. Search providers control their listings and results; check
the app's TV compatibility and follow the original store's installation
process.

## Host the website

The standalone web store is in [`website/`](website/). The repository-root
[`index.html`](index.html) redirects to it, so GitHub Pages can publish from
the repository root. You can also deploy the `website/` directory directly
to any static HTTPS web host. It starts with selected Google Play and Aptoide
listings in [`website/catalog.json`](website/catalog.json); edit that file to
change the curated listings. The browser store loads it and provides app
search, categories, sorting, and links to the original stores. Entries can
also use the Android store's HTTPS APK/checksum fields; the website supports
an optional `iconUrl` containing an HTTPS app icon URL.

The official stores block embedding their live search pages in other sites.
The search buttons therefore open live results at Google Play or Aptoide, and
the Innoq page displays the curated entries in its own catalog. A complete,
live copy of either marketplace isn't available through this static site.

On Android TV, open the deployed page in a browser to download an APK without
installing the Innoq Store app. Open the downloaded APK on the TV to install
it. Android may require allowing installs from that browser or file manager,
and still asks the device owner to approve each installation. The webpage
cannot bypass those Android restrictions. Only distribute apps you have
permission to publish, and serve the website, catalog, and APKs over HTTPS.
