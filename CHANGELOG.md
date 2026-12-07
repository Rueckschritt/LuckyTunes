# Changelog

All notable changes to LuckyTunes are documented here.
This project follows [Semantic Versioning](https://semver.org/).

## [1.0.0] – 2026-12-07 (Minecraft 26.2 and 26.3, Fabric)

First public release. Separate files for Minecraft 26.2 and 26.3.

### Added
- **Windows media mode (default):** works without any setup, also with Spotify Free.
  Shows title, artist, cover and progress of the current media player and controls
  play/pause, next and previous (Windows 10/11).
- **Advanced Mode (optional):** connect your own Spotify developer app (Spotify Premium,
  Authorization Code with PKCE – no client secret). Adds playlists, Liked Songs, search,
  volume and seeking. Tokens are refreshed automatically.
- **Music menu** (default key `M`): modern dark UI with player bar, library and lyrics view.
- **Synced lyrics** from [LRCLIB](https://lrclib.net), kept in memory only.
- **HUD editor:** drag & drop song display and lyrics, size, transparency, colors,
  on/off per element and 1 or 3 lyric lines.
- Welcome screen on first start, settings screen, optional **Mod Menu** integration.
- English and German translations.
- All buttons, lists and sliders are vanilla widgets, so Minecraft (and clients like Lunar)
  deliver clicks themselves; works with the different mouse button numbers of 26.2 (GLFW)
  and 26.3 (SDL3).
- Scrolling everywhere with mouse wheel, a draggable scrollbar (click the track to page),
  arrow keys, Page Up/Down and Home/End; Tab-focused buttons and fields scroll into view.
- **Privacy mode (streamer mode)**, off by default: shows "Connected" instead of the Spotify
  account name, playlists as "Playlist 1", "Playlist 2", … with a neutral icon (also in the
  playlist header, without owner), and no device name in the player bar.
- Optional click log for troubleshooting: `"debugInput": true` in `config/luckytunes.json`.
- Robust error handling for expired logins, missing permissions (403), rate limits (429)
  with backoff, missing internet and closed Spotify.
