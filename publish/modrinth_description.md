# 🎵 LuckyTunes

**Your music, right inside Minecraft.** See what's playing in Spotify – **Free or Premium** – or
any other media player, control playback and sing along with **synced lyrics**, all in a clean,
modern overlay. Made for **Lunar Client** (Fabric) and every other Fabric launcher.

> *Not affiliated with Spotify or Mojang.* Lyrics are provided by [LRCLIB](https://lrclib.net) – huge thanks to the LRCLIB community!

---

## ✨ Features

- **Song HUD** – cover, title, artist and progress bar, placed wherever you like
- **Synced lyrics** – the current line is highlighted and smoothly animated, 1 or 3 lines
- **Playback controls** – play/pause, next, previous (+ volume and seeking in Advanced Mode)
- **Music menu** (press **M**) – a modern dark player with a lyrics view; in Advanced Mode also
  your **playlists**, **Liked Songs** and **search**
- **HUD editor** – drag & drop, size, transparency, colors, on/off per element
- **Privacy mode (streamer mode)** – hides your Spotify account name, playlist names/covers and device name
- **Works out of the box** on Windows – no account, no setup, also with Spotify Free
- English & German · optional **Mod Menu** support · purely **client-side** (works on any server)

## 🔀 Two modes

| | **Windows media mode** (default) | **Advanced Mode** (optional) |
|---|---|---|
| Setup | none | your own Spotify developer app (~2 min) |
| Spotify | Free or Premium | **Premium required** |
| Systems | Windows 10/11 | Windows, macOS, Linux |
| Controls | play/pause, next, previous | + volume, seek |
| Library & search | – | playlists, Liked Songs, search |
| Other players | ✔ (browser, Apple Music, …) | Spotify only |

## 📥 Installation in Lunar Client

**Requirements:** Minecraft **26.2** or **26.3**, **Fabric**, [Fabric API](https://modrinth.com/mod/fabric-api).

**Option A – Explore page**
1. Open the Lunar Client launcher and select Minecraft **26.2** or **26.3** with **Fabric**.
2. Open the mods / **Explore** section and search for **LuckyTunes**.
3. Click **Install** and launch the game.

**Option B – Drag & drop**
1. Download the file for your version from the *Versions* tab (`…+mc26.2.jar` or `…+mc26.3.jar`).
2. In the Lunar launcher select the same version with **Fabric** → version settings → **Mods**.
3. Drag the JAR into the list (or click the folder icon and copy it into the folder).
   Add Fabric API the same way if it isn't there yet.

*Other launchers:* put the JAR and Fabric API into your Fabric `mods` folder.

## 🚀 Getting started

**Windows media mode (default):** Just start Minecraft and play music. Press **M** for the menu.
LuckyTunes prefers Spotify; otherwise it shows the current media player.

**Advanced Mode (optional, Spotify Premium):** Each player uses their **own** free Spotify developer
app – LuckyTunes contains no shared client ID and no secret.
1. Open the [Spotify Developer Dashboard](https://developer.spotify.com/dashboard) → **Create app**.
2. Add the Redirect URI **`http://127.0.0.1:8765/callback`** (copy button in the settings).
3. Tick **Web API** and save.
4. Copy the **Client ID** into *LuckyTunes → Settings → Advanced Mode* (no client secret needed).
5. Click **Save & log in with Spotify** and confirm in your browser.

Logging in with another account than the app owner? Add it under **User Management** in your app.

## 🛡️ Privacy

- **No telemetry**, no analytics, no servers of our own.
- Connections only go to Spotify (Advanced Mode only, with *your* app), Spotify's image CDN
  (covers) and **lrclib.net** (title, artist, album and duration of the current song, to find lyrics).
- Spotify tokens stay on your PC (`config/luckytunes-token.json`), are never logged and never shown
  in error messages. Lyrics are kept in memory only.

## 🪟 About the PowerShell helper (Windows media mode)

The Windows media session is a WinRT API that Java can't call without a native DLL. Instead of
shipping a DLL, LuckyTunes uses the PowerShell that comes with Windows:

- A short, **readable** script (`windows-media.ps1`, included in the JAR and copied to
  `config/luckytunes/` so you can read it) is started once with
  `powershell.exe -NoLogo -NoProfile -NonInteractive -ExecutionPolicy Bypass -File …\windows-media.ps1`.
- It only **reads** title/artist/album/cover/position and sends **play/pause, next, previous**.
- **No** encoded commands, **no** downloads, **no** network access, **no** files written.
- It closes together with Minecraft and can be **turned off** in the settings.
- Source code: see the GitHub repository (link on this page).

## ❓ FAQ

**Spotify Free?** Yes – Windows media mode works with Free. Advanced Mode needs Premium (Spotify's rule for developer apps).

**Why my own Spotify app?** Spotify limits developer apps to 5 users and requires Premium for the owner, so one shared app for everyone isn't possible.

**"Account not allowed in your app"?** Add it under *User Management* in the Developer Dashboard.

**Port 8765 in use?** Pick another port in the settings and update the Redirect URI in your app.

**No lyrics?** LRCLIB is community-driven – not every song has synced lyrics yet. You can contribute on lrclib.net!

**macOS / Linux?** Use Advanced Mode.

**Servers / anticheat?** LuckyTunes is client-side only and doesn't touch gameplay.

---

## 🇩🇪 Deutsch

**LuckyTunes** zeigt in Minecraft an, was in Spotify (**Free oder Premium**) oder einem anderen
Player läuft – mit Cover, Fortschritt, Steuerung und **synchronen Lyrics**. Ideal für den
**Lunar Client** (Fabric).

- **Windows-Medienmodus (Standard):** funktioniert sofort ohne Einrichtung, auch mit Spotify Free.
- **Erweiterter Modus (optional, Premium):** eigene kostenlose Spotify-Entwickler-App verbinden →
  Playlists, Lieblingssongs, Suche, Lautstärke, Vorspulen. Redirect-URI: `http://127.0.0.1:8765/callback`.
- **Taste M** öffnet das Musik-Menü, im **HUD-Editor** platzierst du alles per Drag & Drop.
- **Privatsphäre-Modus (Streamer-Modus):** blendet Spotify-Kontonamen, Playlist-Namen/-Cover und Gerätenamen aus.
- **Installation im Lunar Client:** 26.2 oder 26.3 + Fabric wählen → Explore → „LuckyTunes“ installieren,
  oder die JAR unter Versionseinstellungen → Mods hineinziehen (Fabric API wird benötigt).
- **Datenschutz:** keine Telemetrie, keine eigenen Server; Tokens bleiben lokal, Lyrics nur im Speicher.
- **PowerShell-Helfer:** ein lesbares Skript liest nur die Windows-Media-Session; kein Download,
  kein Netzwerk, in den Einstellungen abschaltbar.

*Nicht mit Spotify oder Mojang verbunden. Danke an LRCLIB für die Lyrics!*
