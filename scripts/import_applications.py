import json
import re
from pathlib import Path
from urllib.parse import urlencode


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "applications.txt"
OUTPUTS = [
    ROOT / "website" / "catalog.json",
    ROOT / "app" / "src" / "main" / "assets" / "catalog.json",
]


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
    names = []
    seen = set()
    for line in SOURCE.read_text(encoding="utf-8-sig").splitlines():
        name = line.strip()
        key = name.casefold()
        if name and key not in seen:
            names.append(name)
            seen.add(key)

    used_ids = set()
    apps = []
    for name in names:
        base_id = re.sub(r"[^a-z0-9]+", "-", name.casefold()).strip("-") or "app"
        app_id = base_id
        suffix = 2
        while app_id in used_ids:
            app_id = f"{base_id}-{suffix}"
            suffix += 1
        used_ids.add(app_id)

        apps.append({
            "id": app_id,
            "name": name,
            "developer": "Aptoide",
            "description": "Open the Aptoide search result to check availability and install.",
            "category": category_for(name),
            "innoqHosted": False,
            "storeSearch": True,
            "aptoideStoreUrl": (
                "https://en.aptoide.com/search?"
                + urlencode({"query": name})
            ),
        })
    return apps


def main():
    catalog = {"apps": make_catalog()}
    content = json.dumps(catalog, ensure_ascii=False, indent=2) + "\n"
    for output in OUTPUTS:
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(content, encoding="utf-8")
    print(f"Imported {len(catalog['apps'])} unique app names from {SOURCE.name}.")


if __name__ == "__main__":
    main()
