# Cloud Video Player

An Android TV & mobile Jetpack Compose video player powered by **Media3 / ExoPlayer** that loads a movie catalog from a configurable JSON URL.

## Feed JSON Format

Host a JSON document matching this schema and enter its URL in **Settings**:

```json
{
  "movies": [
    {
      "title": "Big Buck Bunny",
      "url": "https://example.com/big-buck-bunny.mp4",
      "poster": "https://example.com/poster.jpg",
      "description": "Optional short synopsis shown when focused on TV."
    }
  ]
}
```

- `title` and `url` are required.
- `poster` and `description` are optional.
- Supports direct files (`.mp4`, `.mkv`, etc.) as well as adaptive **HLS** (`.m3u8`) and **DASH** (`.mpd`) streams via Media3 ExoPlayer.
- Unknown JSON fields are ignored.
- On Android 9+ (`targetSdk = 35`), HTTPS is required by default. If you stream from a local HTTP LAN server, configure a `network_security_config.xml`.

## Easier URL Entry on TV

- **QR Code / Local Web Setup**: Open **Settings** on the TV, scan the displayed QR code with your phone on the same Wi-Fi, paste your JSON feed URL, and tap **Send to TV**. The embedded HTTP server runs only while Settings is open and requires a one-time session token.
- **Clipboard Paste**: Tap **Paste** inside Settings to fill the field directly from the clipboard.
- **Deep Link**: Set the feed URL directly via:
  ```powershell
  adb shell am start -a android.intent.action.VIEW -d "cloudvideoplayer://set-url?url=https://example.com/movies.json"
  ```

## Controls (Android TV / D-pad)

- **Default focus**: Focuses the first movie when videos are loaded; focuses **Refresh** when loading, empty, unconfigured, or on error.
- **D-pad navigation**:
  - **Right** on the last item of a row wraps to the first item of that row; **Left** wraps symmetrically.
  - **Up** from the top movie row goes to the **Refresh** row; pressing **Up** again jumps to the **last video item**.
  - **Down** from the bottom movie row (or an item with nothing below it) goes to the **Refresh** row; pressing **Down** again jumps to the **first video item**.
  - **Left / Right** in the top bar toggles between **Refresh** and **Settings**.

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
