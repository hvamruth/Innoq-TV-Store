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
store app, enter that document's URL and choose **Load store**. Each entry
must provide the app metadata and a direct HTTPS APK URL with its SHA-256
checksum:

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

Generate the checksum from the exact APK you publish (for example,
`certutil -hashfile sample-player.apk SHA256` on Windows). Only include apps
you have permission to distribute, and verify that each APK targets Android
TV and supports the declared API range. Entries with `tvSupported` set to
`false`, or API ranges that do not include the device, are not shown.

The client uses Android's DownloadManager and package installer. It cannot
install apps silently, bypass Android's unknown-app settings, or guarantee an
APK will run on a particular TV; those decisions remain with Android and the
app publisher.
