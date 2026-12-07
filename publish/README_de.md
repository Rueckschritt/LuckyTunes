# LuckyTunes

**Deine Musik direkt in Minecraft.** LuckyTunes zeigt, was in Spotify (Free oder Premium) oder
einem anderen Player läuft, steuert die Wiedergabe und zeigt **synchrone Lyrics** – in einem
modernen Overlay. Client-seitige Fabric-Mod für **Minecraft 26.2 und 26.3**, läuft im **Lunar Client** (Fabric).

> Nicht mit Spotify oder Mojang verbunden. „Spotify“ ist eine Marke von Spotify AB.
> Die Lyrics stammen von [LRCLIB](https://lrclib.net) – vielen Dank!

## Funktionen

- 🎵 **Song-Anzeige** – Cover, Titel, Künstler und Fortschritt, frei platzierbar
- 🎤 **Synchrone Lyrics** (LRCLIB) – 1 oder 3 Zeilen, aktuelle Zeile hervorgehoben
- ⏯️ **Steuerung** – Play/Pause, Weiter, Zurück (im Erweiterten Modus auch Lautstärke/Vorspulen)
- 📚 **Musik-Menü** (Taste `M`) – Player-Leiste, Songtext-Ansicht, im Erweiterten Modus auch
  Playlists, Lieblingssongs und Suche
- 🖱️ **HUD-Editor** – Drag & Drop, Größe, Transparenz, Farben, ein/aus pro Element
- 🕶️ **Privatsphäre-Modus (Streamer-Modus)** – optional in den Einstellungen: „Verbunden“ statt
  deines Spotify-Kontonamens, Playlists als „Playlist 1“, „Playlist 2“, … mit neutralem Symbol statt
  Namen und Cover, kein Gerätename in der Player-Leiste
- 🌍 Deutsch und Englisch
- 🔒 Kein Konto, keine Telemetrie, keine eigenen Server

## Zwei Modi

| | **Windows-Medienmodus** (Standard) | **Erweiterter Modus** (optional) |
|---|---|---|
| Einrichtung | keine | eigene Spotify-Entwickler-App (≈ 2 Min.) |
| Spotify-Konto | Free oder Premium | **Premium nötig** |
| Systeme | Windows 10/11 | Windows, macOS, Linux |
| Anzeige | Titel, Künstler, Cover, Fortschritt, Lyrics | gleich |
| Steuerung | Play/Pause, Weiter, Zurück | + Lautstärke, Vorspulen |
| Bibliothek & Suche | – | Playlists, Lieblingssongs, Suche |
| Andere Player | ja (Browser, Apple Music, …) | nur Spotify |

### Windows-Medienmodus (Standard)

Funktioniert sofort. LuckyTunes liest die *Windows-Media-Session* – dieselben Infos, die Windows
im Lautstärke-/Medien-Overlay zeigt. Spotify wird bevorzugt, sonst der aktuelle Player
(z. B. YouTube im Browser). Unter macOS/Linux gibt es diesen Modus nicht – dort den Erweiterten Modus nutzen.

### Erweiterter Modus (Spotify Web API)

Jeder verbindet seine **eigene** Spotify-App – LuckyTunes enthält **keine** Client ID und **kein**
Secret. Spotify verlangt für den Besitzer einer Entwickler-App **Premium**; eine App können bis zu
5 Spotify-Konten nutzen.

1. [Spotify Developer Dashboard](https://developer.spotify.com/dashboard) öffnen und anmelden.
2. **Create app** klicken (Name/Beschreibung egal).
3. Genau diese **Redirect URI** eintragen: `http://127.0.0.1:8765/callback`
   (in den Einstellungen gibt es einen Kopier-Knopf; Port nur ändern, wenn 8765 belegt ist).
4. Haken bei **Web API** setzen, Bedingungen akzeptieren, **Save**.
5. App öffnen → **Settings**, **Client ID** kopieren und in LuckyTunes → Einstellungen →
   Erweiterter Modus einfügen. Das Client Secret brauchst du **nicht**.
6. Anderes Spotify-Konto als der App-Besitzer? Unter **User Management** eintragen.

**Speichern & mit Spotify anmelden** klicken, im Browser bestätigen – fertig. LuckyTunes nutzt
*Authorization Code mit PKCE*; Tokens werden lokal gespeichert und automatisch erneuert.

## Installation

**Voraussetzungen:** Minecraft 26.2 oder 26.3 · Fabric Loader ≥ 0.20.1 · [Fabric API](https://modrinth.com/mod/fabric-api) · Java 25.
Optional: [Mod Menu](https://modrinth.com/mod/modmenu) (Einstellungs-Knopf in der Mod-Liste).

### Lunar Client

- **Explore-Seite:** Im Lunar-Launcher Minecraft **26.2** oder **26.3** mit **Fabric** wählen, den Mods-/Explore-Bereich
  öffnen, nach **LuckyTunes** suchen und installieren.
- **Drag & Drop:** Die JAR für deine Version herunterladen (`LuckyTunes-1.0.0+mc26.2.jar` oder `LuckyTunes-1.0.0+mc26.3.jar`). Im Lunar-Launcher diese Version mit
  **Fabric** wählen, Versionseinstellungen → **Mods** öffnen und die JAR hineinziehen (oder über
  das Ordner-Symbol in den Ordner kopieren). Fabric API genauso hinzufügen, falls Lunar sie nicht mitbringt.

### Andere Launcher (Fabric)

Fabric Loader für deine Minecraft-Version installieren, die passende LuckyTunes-JAR und Fabric API in den `mods`-Ordner legen.

## Bedienung

- `M` – Musik-Menü (änderbar unter *Optionen → Steuerung → LuckyTunes*)
- Optionale Taste „HUD-Editor öffnen“ (standardmäßig nicht belegt)
- Im Menü: **HUD anpassen**, **Einstellungen**, Leertaste = Play/Pause
- HUD-Editor: Elemente ziehen, Mausrad = Größe, Pfeiltasten = 1 Pixel, Shift = ohne Einrasten
- Scrollen (Einstellungen, HUD-Panel, Playlists, Titel, Suchergebnisse, Lyrics): Mausrad, die
  Scrollleiste (Griff ziehen oder ober-/unterhalb klicken = eine Seite), Pfeiltasten, Bild auf/ab,
  Pos1/Ende – die Tasten gehen, solange kein Textfeld den Fokus hat. Im Musik-Menü scrollen sie die
  Playlists, wenn die Maus darüber ist, sonst die Hauptliste. Im HUD-Editor scrollen Bild auf/ab und
  Pos1/Ende das Panel, die Pfeiltasten nur mit der Maus über dem Panel.
- Tab springt durch alle Knöpfe und Felder; das gewählte Element wird ins Bild gescrollt.

## Der PowerShell-Helfer (Windows-Medienmodus) – was er macht

Die Windows-Media-Session ist eine WinRT-Schnittstelle, die Java ohne native Bibliothek nicht
aufrufen kann. Statt eine DLL mitzuliefern, nutzt LuckyTunes das in Windows eingebaute PowerShell:

- Das Skript ist lesbarer Klartext: [`windows-media.ps1`](../src/main/resources/assets/luckytunes/scripts/windows-media.ps1).
  LuckyTunes kopiert es nach `config/luckytunes/windows-media.ps1`, damit du es ansehen kannst.
- Es wird **einmal** gestartet mit
  `powershell.exe -NoLogo -NoProfile -NonInteractive -ExecutionPolicy Bypass -File config\luckytunes\windows-media.ps1`.
  `-ExecutionPolicy Bypass` gilt nur für diesen einen Prozess (Windows blockiert lokale Skripte standardmäßig).
  Es gibt keine verschlüsselten oder versteckten Befehle; Java startet den Prozess ganz normal im Hintergrund ohne Konsolenfenster.
- Es **liest** nur die Media-Session (Titel, Künstler, Album, Cover, Position) und kann
  **Play/Pause, Weiter, Zurück** senden. Es lädt **nichts** herunter, schreibt keine Dateien und nutzt kein Netzwerk.
- Es endet, wenn Minecraft geschlossen wird (oder du den Modus ausschaltest).
- Abschaltbar: *Einstellungen → Windows-Medienmodus*.

## Datenschutz

- **Keine Telemetrie**, keine Statistiken, keine eigenen Server.
- Verbindungen gehen nur zu:
  - `api.spotify.com` / `accounts.spotify.com` (nur Erweiterter Modus, mit *deiner* App und deinem Login),
  - `i.scdn.co` (Cover-Bilder),
  - `lrclib.net` (Lyrics: Titel, Künstler, Album und Dauer des aktuellen Songs werden gesendet).
- Spotify-Tokens liegen lokal in `config/luckytunes-token.json`, werden nie geloggt und nie in
  Fehlermeldungen angezeigt. Abmelden in den Einstellungen löscht sie.
- Lyrics werden nur im Arbeitsspeicher gehalten.

## FAQ

**Geht es mit Spotify Free?** Ja, im Windows-Medienmodus (Standard). Der Erweiterte Modus braucht Premium.

**Warum eine eigene Spotify-App?** Spotify begrenzt Entwickler-Apps auf wenige Nutzer und verlangt
Premium für den Besitzer – eine gemeinsame App für alle ist nicht möglich. Die eigene App ist in
zwei Minuten erstellt und kostenlos.

**„Dieses Spotify-Konto ist in deiner App nicht freigeschaltet“** – Konto im Developer Dashboard
unter *User Management* eintragen.

**Port 8765 ist belegt** – anderen Port in den Einstellungen wählen und die Redirect URI in der App anpassen.

**Keine Lyrics?** LRCLIB ist eine Community-Datenbank; nicht jeder Song hat (synchrone) Lyrics.

**Funktioniert es auf Servern?** Ja – rein client-seitig, es wird nichts an Server gesendet.

**macOS / Linux?** Erweiterten Modus nutzen; der Windows-Medienmodus geht nur unter Windows.

**Knöpfe reagieren nicht / etwas stimmt mit Klicks nicht?** Minecraft schließen, im Instanz-Ordner
`config/luckytunes.json` öffnen, `"debugInput": true` setzen und neu starten. Dann wird jeder Klick
in einem LuckyTunes-Menü ins Log geschrieben (`logs/latest.log`, Zeilen mit `[debugInput]`):
Mausposition, GUI-Skalierung, Fenstergröße und welches Element getroffen wurde. Diese Zeilen bitte
einem Fehlerbericht anhängen. Es werden keine Tokens oder persönlichen Daten geloggt. Danach wieder
auf `false` stellen.

## Selbst bauen

```
./gradlew build                # JAR für Minecraft 26.2 in build/libs/
./gradlew build -Pmc=26.3      # JAR für Minecraft 26.3
./gradlew runClient            # Testclient (mit Mod Menu), mit -Pmc=26.3 für 26.3
./gradlew runClientGameTest    # automatische UI-Tests mit Screenshots
```

Jede Minecraft-Version bekommt eine eigene JAR, weil 26.3 GLFW durch SDL3 ersetzt hat (andere
Tastencodes und APIs). Versionsabhängige Einstellungen stehen in `versions/<mc>.properties`,
versionsabhängiger Code in `src/compat/mc<version>/`.

## Lizenz

[MIT](../LICENSE) © 2026 Ente_hi
