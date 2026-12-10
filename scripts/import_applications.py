import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path
from urllib.parse import quote


ROOT = Path(__file__).resolve().parents[1]
APK_DIRECTORY = ROOT / "APK"
OUTPUTS = [
    ROOT / "website" / "catalog.json",
    ROOT / "app" / "src" / "main" / "assets" / "catalog.json",
]
APK_APP_IDS = {
    "com.apple.atve.androidtv.appletv": "apple-tv",
    "com.hdeva.launcher": "leanback-launcher",
    "com.hulu.livingroomplus": "hulu",
    "com.netflix.mediaclient": "netflix",
    "org.xbmc.kodi": "kodi",
    "com.amazon.avod.thirdpartyclient": "amazon-prime-video",
    "com.plexapp.android": "plex",
    "com.spocky.projengmenu": "projectivy-launcher",
    "com.spotify.tv.android": "spotify",
    "org.videolan.vlc": "vlc",
    "com.google.android.youtube.tv": "youtube",
}
APP_ICONS = {
    "apple-tv": "Apple.webp",
    "hulu": "hulu.png",
    "kodi": "kodi.png",
    "leanback-launcher": "leanback.png",
    "netflix": "Netflix_icon.webp",
    "amazon-prime-video": "prime.jpg",
    "plex": "plex.png",
    "projectivy-launcher": "Projectivy.png",
    "spotify": "spotify.png",
    "vlc": "vlc.png",
    "youtube": "youtube.webp",
}


def find_aapt():
    candidates = []
    for variable in ("ANDROID_SDK_ROOT", "ANDROID_HOME"):
        sdk = os.environ.get(variable)
        if sdk:
            candidates.extend((Path(sdk) / "build-tools").glob("*/aapt*"))

    local_app_data = os.environ.get("LOCALAPPDATA")
    if local_app_data:
        candidates.extend(
            (Path(local_app_data) / "Android" / "Sdk" / "build-tools").glob("*/aapt.exe")
        )

    executable = shutil.which("aapt")
    if executable:
        candidates.append(Path(executable))

    candidates = [path for path in candidates if path.is_file() and path.name.lower() in ("aapt", "aapt.exe")]
    if not candidates:
        raise RuntimeError("Android SDK build-tools are required to read APK metadata (aapt).")
    return max(candidates, key=lambda path: tuple(int(part) if part.isdigit() else 0 for part in re.findall(r"\d+|\D+", str(path))))


def read_apk_metadata(aapt, apk_path):
    result = subprocess.run(
        [str(aapt), "dump", "badging", str(apk_path)],
        check=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    output = result.stdout.decode("utf-8", errors="replace")
    package = re.search(
        r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']*)'",
        output,
        re.MULTILINE,
    )
    label = re.search(r"^application-label:'([^']*)'", output, re.MULTILINE)
    min_api = re.search(r"^sdkVersion:'(\d+)'", output, re.MULTILINE)
    if not package or not label or not min_api:
        raise RuntimeError(f"Could not read package metadata from {apk_path.name}.")
    native_code = re.search(r"^native-code:(.*)$", output, re.MULTILINE)

    return {
        "packageName": package.group(1),
        "versionCode": int(package.group(2)),
        "version": package.group(3),
        "name": label.group(1),
        "minApi": int(min_api.group(1)),
        "supportedAbis": re.findall(r"'([^']+)'", native_code.group(1)) if native_code else [],
    }


def sha256_file(path):
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def category_for(name):
    value = name.casefold()
    rules = [
        ("Launchers", ("launcher",)),
        ("Browsers", ("browser", "firefox", "chrome", "edge", "silk", "puffin")),
        ("Music", ("spotify", "music", "plexamp", "tunein", "iheartradio", "soundcloud", "tidal", "deezer", "pandora", "siriusxm")),
        ("Live TV & IPTV", ("iptv", "live tv", "jiotv", "tata play", "yupptv", "watcho", "tv plus", "tv freeplay", "tv channels", "tv remote service")),
        ("Video & Streaming", ("netflix", "youtube", "video", "movie", "stream", "disney", "hotstar", "sony liv", "zee5", "lionsgate", "crunchyroll", "twitch", "pluto", "tubi", "rakuten", "stremio", "smarttube", "cloudstream", "cinema")),
        ("Media Players", ("vlc", "kodi", "jellyfin", "emby", "plex", "mpv", "nova player", "vimu", "mx player", "just (video)", "next player")),
        ("Games", ("game", "gaming", "arcade", "crossy", "asphalt", "badland", "orbia", "machinarium", "retroarch", "lemuroid", "ppsspp", "dolphin emulator", "mupen", "jackbox", "airconsole", "stadia")),
        ("News", ("news", "cnn", "reuters", "al jazeera", "ndtv", "aaj tak", "abp", "the hindu", "dw", "bbc")),
        ("Sports", ("sport", "espn", "dazn", "fifa", "nba", "nfl", "mlb", "wwe", "fancode")),
        ("Learning", ("duolingo", "ted", "khan academy", "coursera", "udemy", "wikipedia", "nasa", "national geographic")),
        ("Photos & Screensavers", ("photo", "gallery", "screensaver", "yowindow", "unsplash", "immich", "aves", "photoprism", "ente photos")),
        ("Smart Home & Casting", ("google home", "home assistant", "openhab", "smartthings", "thinQ", "airscreen", "airpin", "airreceiver", "miracast", "mirror", "cast", "bubbleupnp")),
        ("File & Device Tools", ("file", "share", "syncthing", "ftp", "adb", "terminal", "termux", "ssh", "vnc", "anydesk", "teamviewer", "rustdesk", "launcher", "manager", "device info")),
        ("VPN & Networking", ("vpn", "speedtest", "wiFiman", "fing", "analiti", "pcapdroid")),
        ("Business & Signage", ("signage", "yodeck", "optisigns", "xibo", "posterbooking", "telemetrytv", "rise vision", "screencloud", "kiosk")),
        ("Utilities", ("utility", "clean", "mapper", "rotation", "wake", "caffeine", "stayfree", "tvusage", "adguard", "app manager", "activity launcher", "f-droid", "store")),
    ]
    for category, keywords in rules:
        if any(keyword.casefold() in value for keyword in keywords):
            return category
    return "Entertainment"


def make_catalog():
    apk_paths = sorted(APK_DIRECTORY.glob("*.apk"))
    if not apk_paths:
        raise RuntimeError(f"No APK files found in {APK_DIRECTORY}.")

    aapt = find_aapt()
    apps = []
    for apk_path in apk_paths:
        metadata = read_apk_metadata(aapt, apk_path)
        app_id = APK_APP_IDS.get(
            metadata["packageName"],
            re.sub(r"[^a-z0-9]+", "-", metadata["name"].casefold()).strip("-") or "app",
        )
        app = {
            "id": app_id,
            "name": metadata["name"],
            "developer": "App publisher",
            "description": "Install or update this Android TV app from the Innoq APK collection.",
            "category": category_for(metadata["name"]),
            "packageName": metadata["packageName"],
            "version": metadata["version"],
            "versionCode": metadata["versionCode"],
            "tvSupported": True,
            "minApi": metadata["minApi"],
            "maxApi": 10000,
            "supportedAbis": metadata["supportedAbis"],
            "innoqHosted": True,
            "apkUrl": "../APK/" + quote(apk_path.name),
            "sha256": sha256_file(apk_path),
        }
        icon_path = APK_DIRECTORY / "icons" / f"{app_id}.png"
        if not icon_path.is_file():
            filename = APP_ICONS.get(app_id)
            icon_path = ROOT / "icons" / filename if filename else icon_path
        if icon_path.is_file():
            relative_icon_path = os.path.relpath(icon_path, ROOT / "website")
            app["iconUrl"] = quote(relative_icon_path.replace(os.sep, "/"), safe="/")
        apps.append(app)

    return apps


def main():
    try:
        catalog = {"apps": make_catalog()}
    except (OSError, RuntimeError, subprocess.CalledProcessError) as error:
        print(f"Could not build the app catalog: {error}", file=sys.stderr)
        return 1
    content = json.dumps(catalog, ensure_ascii=False, indent=2) + "\n"
    for output in OUTPUTS:
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(content, encoding="utf-8")
    print(f"Imported {len(catalog['apps'])} apps from {APK_DIRECTORY.name}.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
