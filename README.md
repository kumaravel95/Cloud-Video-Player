# Cloud Video Player

An Android TV & mobile Jetpack Compose video player powered by **Media3 / ExoPlayer** supporting two data sources: a hosted **Cloud JSON URL** or an in-app **Local Library** with automatic **LAN peer-to-peer sync**.

## Data Sources

Switch anytime inside **Settings → Data Source**:

### 1. Cloud JSON URL (unchanged)
Host a JSON document matching this schema and enter its URL in **Settings**:

```json
{
  "movies": [
    {
      "title": "Big Buck Bunny",
      "url": "https://example.com/big-buck-bunny.mp4",
      "poster": "https://example.com/poster.jpg",
      "description": "Optional short synopsis shown when focused on TV.",
      "playlist": "Movies / Animation"
    },
    {
      "title": "News HD",
      "url": "https://example.com/news.m3u8",
      "playlist": "Live TV / News"
    }
  ]
}
```

- `title` and `url` are required; `poster`, `description`, and `playlist` are optional.
- **LIVE badge**: `.m3u8` streams automatically display a red **`● LIVE`** badge and skip `RESUME`/progress saving.
- **External `.m3u` IPTV playlists**: Adding a `.m3u` URL (such as `https://iptv-org.github.io/iptv/languages/tam.m3u`) shows a **`● LIVE · PLAYLIST`** card. Opening it fetches and parses `#EXTINF:` channels, channel logos (`tvg-logo`), and category folders (`group-title`).
- **Playlist Split-Panel Layout**: Opening any playlist folder or `.m3u` IPTV playlist opens a split view with **sub-lists / categories** on the left side panel (`All`, `News`, `Movies`, etc.) and all **channels / movies** in a list view on the right (horizontal chips on narrow phones).
- **Global Search**: Tap the **Search** icon in the top bar to search across all movies, nested playlists, and external `.m3u` IPTV channels (including category names and descriptions). Results support **`● LIVE`** / **`RESUME`** badges, show the source playlist, and allow **Up / Down** zapping right inside the player.
- **Channel / Movie Zapping in Player**: While watching, press **Up / Down** (or **CH+ / CH−**) on your remote to jump directly to the previous / next channel or movie in the list (wrapping at both ends). A sleek **Channel Info** banner displays the current channel name, **`● LIVE`** badge, category, and position (`e.g. 5 / 21`). Pressing **Back** returns straight to the last played item inside your active sub-list.
- **Nested playlists (Option A — folder cards)**: Use `/` in `playlist` (e.g. `"Live TV / News"`) to group channels/videos into folder cards right in the grid. Folder cards automatically show their sub-playlist names, counts, and **`LIVE`** status. Press **Back** inside a playlist folder to return up one level.
- Supports direct files (`.mp4`, `.mkv`, etc.) as well as adaptive **HLS** (`.m3u8`) and **DASH** (`.mpd`) streams via Media3 ExoPlayer.
- Unknown JSON fields are ignored.
- On Android 9+ (`targetSdk = 35`), HTTPS is required by default for cloud URLs and streams.

### 2. Local Library (LAN Auto-Sync)
Store movies directly inside the app and auto-sync them between your **Mobile** and **TV** on the same Wi-Fi/Ethernet (no cloud server needed).

**How to set up:**
1. Open **Settings → Data Source** and select **2. Local Library (LAN Sync)** on both Mobile and TV.
2. Enter the **same Sync Key** on both devices (or scan the TV's QR code from your phone to view the Sync Key and add movies directly).
3. Keep the app open on both devices on the same Wi-Fi/Ethernet — additions, edits, and deletions sync both ways automatically via mDNS (`NsdManager`) using Last-Write-Wins merging.
4. You can also tap **Import from Cloud URL** inside Settings to copy movies from Data Source 1 into your Local Library.

**Notes:**
- Guest Wi-Fi with **AP/Client Isolation** blocks device-to-device sync.
- Sync shares movie metadata only; stream URLs must still be reachable from both devices (cloud link, NAS, or LAN server).
- Sync traffic only connects to private LAN IPv4 addresses and is authenticated with the SHA-256 hash of your Sync Key.

## Continue Watching / Resume
- Playback progress is saved automatically in DataStore while playing and on pause/exit.
- Reopening a partially watched movie resumes **5 seconds earlier** with a brief `"Resumed from MM:SS"` indicator.
- In-progress movies float to the top with a **`RESUME`** badge and progress bar, and clear automatically once finished (≤10s left or ≥95% watched).

## Easier URL & Movie Entry on TV
- **QR Code / Local Web Setup**: Open **Settings** on the TV and scan the QR code with your phone on the same Wi-Fi to view the **Sync Key**, paste a **Cloud JSON URL**, or **add a movie directly to Local Library**.
- **Clipboard Paste**: Tap **Paste** inside Settings to fill the Cloud URL field from the clipboard.
- **Deep Link**: Set the Cloud URL directly via:
  ```powershell
  adb shell am start -a android.intent.action.VIEW -d "cloudvideoplayer://set-url?url=https://example.com/movies.json"
  ```

## Controls (Android TV / D-pad)
- **Default focus**: Focuses the first movie when videos are loaded; focuses **Refresh / Sync Now** when loading, empty, unconfigured, or on error.
- **D-pad navigation**:
  - **Right** on the last item of a row wraps to the first item of that row; **Left** wraps symmetrically.
  - **Up** from the top movie row goes to the **Refresh / Sync Now** row; pressing **Up** again jumps to the **last video item**.
  - **Down** from the bottom movie row (or an item with nothing below it) goes to the **Refresh / Sync Now** row; pressing **Down** again jumps to the **first video item**.
  - **Left / Right** in the top bar toggles between **Refresh / Sync Now** and **Settings**.

## Build & Test

Ensure `local.properties` points to your Android SDK (`sdk.dir=...`), then run:

```powershell
# Run unit tests
.\gradlew.bat testDebugUnitTest --no-daemon

# Build debug APK
.\gradlew.bat assembleDebug --no-daemon

# Install & launch on a connected device/emulator
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n me.kumaravel.cloudvideoplayer/.MainActivity
```
