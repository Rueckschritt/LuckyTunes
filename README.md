# LuckyTunes

**Your music, right inside Minecraft.** LuckyTunes shows what's playing in Spotify (Free or
Premium) or any other media player, lets you control playback and displays **synced lyrics** –
all in a clean, modern overlay. Client-side Fabric mod for **Minecraft 26.2 and 26.3**, works in
**Lunar Client** (Fabric).

https://github.com/user-attachments/assets/0a6df412-0dcc-4272-aae0-8eae43adca82

**Join the community on Discord:** https://discord.gg/r8dnhtZxzk (support, ideas and updates)

> Not affiliated with Spotify or Mojang. "Spotify" is a trademark of Spotify AB.
> Lyrics are provided by [LRCLIB](https://lrclib.net) – thank you!

## Features

- 🎵 **Song HUD** – cover, title, artist and progress bar, anywhere on the screen
- 🎤 **Synced lyrics** (from LRCLIB) – 1 or 3 lines, the current line highlighted
- ⏯️ **Controls** – play/pause, next, previous (and volume/seek in Advanced Mode)
- 📚 **Music menu** (key `M`) – player bar, lyrics view, and in Advanced Mode your
  playlists, Liked Songs and search
- 🖱️ **HUD editor** – drag & drop, size, transparency, colors, on/off per element
- 🕶️ **Privacy mode (streamer mode)** – optional switch in the settings: shows "Connected"
  instead of your Spotify account name, playlists as "Playlist 1", "Playlist 2", … with a neutral
  icon instead of names and covers, and hides the device name in the player bar
- 🌍 English and German
- 🔒 No account, no telemetry, no servers of our own

## Two modes

| | **Windows media mode** (default) | **Advanced Mode** (optional) |
|---|---|---|
| Setup | none | your own Spotify developer app (≈ 2 min) |
| Spotify account | Free or Premium | **Premium required** |
| Systems | Windows 10/11 | Windows, macOS, Linux |
| Shows | title, artist, cover, progress, lyrics | same |
| Controls | play/pause, next, previous | + volume, seek |
| Library & search | – | playlists, Liked Songs, search |
| Other players | yes (browser, Apple Music, …) | Spotify only |

### Windows media mode (default)

Works right away. LuckyTunes reads the *Windows media session* – the same information Windows
shows in its volume/media overlay. Spotify is preferred; if Spotify isn't playing, the current
media player is used (e.g. YouTube in your browser).

On macOS and Linux this mode is not available; use Advanced Mode there.

### Advanced Mode (Spotify Web API)

Every user connects their **own** Spotify app – LuckyTunes ships **no** client ID and **no**
secret. Spotify requires the owner of a developer app to have **Spotify Premium**, and one app
can be used by up to 5 Spotify accounts.

1. Open the [Spotify Developer Dashboard](https://developer.spotify.com/dashboard) and log in.
2. Click **Create app** (name and description don't matter).
3. Add this **Redirect URI** exactly: `http://127.0.0.1:8765/callback`
   (the settings screen has a copy button; change the port only if 8765 is in use).
4. Tick **Web API**, accept the terms and click **Save**.
5. Open the app → **Settings**, copy the **Client ID** and paste it into
   LuckyTunes → Settings → Advanced Mode. You do **not** need the client secret.
6. Using a different Spotify account than the app owner? Add it under **User Management**.

Click **Save & log in with Spotify**. Your browser opens, you confirm, done. LuckyTunes uses the
*Authorization Code flow with PKCE*; tokens are stored locally and refreshed automatically.

## Installation

**Requirements:** Minecraft 26.2 or 26.3 · Fabric Loader ≥ 0.20.1 · [Fabric API](https://modrinth.com/mod/fabric-api) · Java 25.
Optional: [Mod Menu](https://modrinth.com/mod/modmenu) (adds a settings button to the mod list).

### Lunar Client

- **Explore page:** In the Lunar Client launcher choose Minecraft **26.2** or **26.3** with **Fabric**,
  open the mods / Explore section, search for **LuckyTunes** and install it.
- **Drag & drop:** Download the JAR for your version (`LuckyTunes-1.0.0+mc26.2.jar` or `LuckyTunes-1.0.0+mc26.3.jar`). In the Lunar launcher select that version
  with **Fabric**, open the version settings → **Mods** and drop the JAR there (or click the
  folder icon and copy it into that folder). Add Fabric API the same way if Lunar doesn't
  provide it already.

### Other launchers (Fabric)

Install Fabric Loader for your Minecraft version and put the matching LuckyTunes JAR and Fabric API into the
`mods` folder.

## Usage

- `M` – open the music menu (change it under *Options → Controls → LuckyTunes*)
- Optional key "Open HUD editor" (unbound by default)
- In the menu: **Customize HUD**, **Settings**, space bar = play/pause
- HUD editor: drag elements, mouse wheel = size, arrow keys = 1-pixel steps, Shift = no snapping
- Scrolling (settings, HUD panel, playlists, tracks, search results, lyrics): mouse wheel, the
  scrollbar (drag the handle or click above/below it for one page), arrow keys, Page Up/Down,
  Home/End – keys work whenever no text field is focused. In the music menu the keys scroll the
  playlists while the mouse is over them, otherwise the main list. In the HUD editor, Page Up/Down
  and Home/End scroll the panel; the arrow keys scroll it only while the mouse is over the panel.
- Tab moves through all buttons and fields; the selected one is scrolled into view.

## The PowerShell helper (Windows media mode) – what it does

The Windows media session is a WinRT API that Java cannot call without a native library.
Instead of shipping a DLL, LuckyTunes uses Windows' built-in PowerShell:

- The script is plain, readable text: [`windows-media.ps1`](src/main/resources/assets/luckytunes/scripts/windows-media.ps1).
  LuckyTunes copies it to `config/luckytunes/windows-media.ps1` so you can read it.
- It is started **once** with
  `powershell.exe -NoLogo -NoProfile -NonInteractive -ExecutionPolicy Bypass -File config\luckytunes\windows-media.ps1`.
  `-ExecutionPolicy Bypass` applies to this one process only (Windows blocks local scripts by default).
  No encoded or hidden commands are used; Java starts it as a normal background process without a console window.
- It only **reads** the media session (title, artist, album, cover, position) and can send
  **play/pause, next, previous**. It does **not** download anything, write files or use the network.
- It ends when Minecraft closes (or when you turn the mode off).
- You can turn it off: *Settings → Windows media mode*.

## Privacy

- **No telemetry**, no analytics, no servers of our own.
- Network connections only go to:
  - `api.spotify.com` / `accounts.spotify.com` (Advanced Mode only, with *your* app and login),
  - `i.scdn.co` (cover images),
  - `lrclib.net` (lyrics: title, artist, album and duration of the current song are sent).
- Spotify tokens are stored locally in `config/luckytunes-token.json`, are never logged and
  never shown in error messages. Log out in the settings to delete them.
- Lyrics are only kept in memory.

## FAQ

**Does it work with Spotify Free?** Yes, in Windows media mode (default). Advanced Mode needs Premium.

**Why do I need my own Spotify app?** Spotify limits developer apps to a few users and requires
Premium for the app owner, so a shared app for everyone isn't possible. Your own app takes about
two minutes and is free.

**"This Spotify account is not allowed in your app"** – add the account under *User Management*
in your app on the Spotify Developer Dashboard.

**Port 8765 is in use** – choose another port in the settings and update the Redirect URI in
your Spotify app to match.

**No lyrics?** LRCLIB is a community database; not every song has (synced) lyrics.

**Does it work on servers?** Yes – it's purely client-side and sends nothing to servers.

**macOS / Linux?** Use Advanced Mode; Windows media mode is Windows-only.

**Buttons don't react / something is off with clicks?** Close Minecraft, open
`config/luckytunes.json` in your instance folder, set `"debugInput": true` and start again.
Every click in a LuckyTunes menu is then written to the log (`logs/latest.log`, lines with
`[debugInput]`): mouse position, GUI scale, window size and which element was hit. Please attach
these lines to a bug report. No tokens or personal data are logged. Set it back to `false` afterwards.

## Building from source

```
./gradlew build                # JAR for Minecraft 26.2 in build/libs/
./gradlew build -Pmc=26.3      # JAR for Minecraft 26.3
./gradlew runClient            # development client (with Mod Menu), add -Pmc=26.3 for 26.3
./gradlew runClientGameTest    # automated UI tests with screenshots
```

Each Minecraft version gets its own JAR, because 26.3 replaced GLFW with SDL3 (different key codes
and APIs). Version-specific settings are in `versions/<mc>.properties`, version-specific code in
`src/compat/mc<version>/`.

## License

[MIT](LICENSE) © 2026 Ente_hi
