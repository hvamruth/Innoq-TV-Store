# Innoq TV Store

An Android TV app store and companion website. The store lists only APKs
included in the repository's `APK/` directory. The Android app checks the APK
catalog for newer versions and verifies each download's SHA-256 checksum
before opening Android's package installer.

## Build

Install JDK 17 or newer, Android SDK Platform 35, and Gradle 8.9 or newer. From
the repository root, run:

```shell
gradle assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Install it
on an Android TV device or emulator running Android 5.0 or newer. Android 8
and newer also require allowing Innoq TV Store to install unknown apps in
system settings; the app opens that settings screen when needed.
This build is version 1.2.0 (version code 3). Android requires a matching
signing key to update an existing Store installation.

## APK catalog

The catalog is generated exclusively from APK files in [`APK/`](APK/). To add
or update an app, place its APK there and run:

```shell
python scripts/import_applications.py
```

The script uses Android SDK `aapt` to read package/version information and
computes the SHA-256 checksum. It updates both `website/catalog.json` and
`app/src/main/assets/catalog.json`. The Android app loads the bundled catalog
immediately, checks the online catalog when it starts, and caches the latest
successful copy. It offers **Update** when an APK's `versionCode` is newer
than the installed app; Android then confirms the update. Updates must use the
same signing key as the installed app and a higher `versionCode`.

Only add APKs you have permission to redistribute. The generated catalog
stores paths relative to the website and APK directory. Entries include the
APK package, version, supported Android API range and native ABIs, HTTPS
download URL, and SHA-256 checksum. APKs must be signed and compatible with
Android TV.
App icons can be placed in the repository's `icons/` directory using the
filenames mapped in `scripts/import_applications.py`, or in
`APK/icons/<catalog-id>.png`. The generator adds the matching icon URL to both
catalogs.

The client uses Android's DownloadManager and package installer. It cannot
install apps silently, bypass Android's unknown-app settings, or guarantee an
APK will run on a particular TV; those decisions remain with Android and the
app publisher.

## Host the website

The standalone web store is in [`website/`](website/). The repository-root
[`index.html`](index.html) redirects to it, so GitHub Pages can publish from
the repository root. Deploy the repository root, or configure the static host
to preserve both the `/website/` and `/APK/` paths. Rerun the catalog script
after adding or replacing APKs. The website provides search, categories,
sorting, APK details, and direct APK downloads. The Innoq Store icon is also
available as an installable web-app icon.

On Android TV, open the deployed page in a browser to browse the collection
without installing the Innoq Store app. Website APK links download an APK;
the Android app can launch installation and check for catalog updates.
GitHub Pages is the Android app's online catalog source. Android requires the
device owner to approve installations. Only distribute apps you have
permission to publish, and serve the website and APKs over HTTPS.
