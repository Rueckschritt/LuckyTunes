package de.luckytunes.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import de.luckytunes.LuckyTunesClient;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Alle Einstellungen, gespeichert in config/luckytunes.json. */
public final class LuckyTunesConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static LuckyTunesConfig instance;

	/** Willkommensbildschirm wurde schon gezeigt. */
	public boolean welcomeShown = false;
	/**
	 * Windows-Medienmodus (Standard): liest über einen kleinen PowerShell-Helfer die
	 * Windows-Media-Session aus. Funktioniert ohne Einrichtung, auch mit Spotify Free.
	 */
	public boolean windowsMediaEnabled = true;
	/** Fehlersuche: jeden Klick in LuckyTunes-Menüs mit Koordinaten und getroffenem Element ins Log schreiben. */
	public boolean debugInput = false;
	/**
	 * Privatsphäre-Modus (Streamer-Modus): statt Kontoname nur "Verbunden", Playlists als
	 * "Playlist 1, 2, …" mit neutralem Symbol, kein Gerätename in der Player-Leiste.
	 */
	public boolean privacyMode = false;

	/** Erweiterter Modus: eigene Client ID aus dem Spotify Developer Dashboard (kein Secret – PKCE). */
	public String clientId = "";
	/** Port für den lokalen Login-Redirect http://127.0.0.1:PORT/callback */
	public int redirectPort = 8765;

	/** Song-Anzeiger auf dem Bildschirm. */
	public SongHud songHud = new SongHud();
	/** Lyrics-Overlay auf dem Bildschirm. */
	public LyricsHud lyricsHud = new LyricsHud();

	/**
	 * Gemeinsame HUD-Einstellungen. Position x/y: 0 = linker/oberer Rand, 1 = rechter/unterer Rand
	 * (bezogen auf den freien Platz) – so bleibt das Element bei jeder Fenstergröße sichtbar.
	 */
	public static class HudElementConfig {
		public boolean enabled = true;
		public float x;
		public float y;
		public float scale = 1.0f;
		/** Deckkraft des Hintergrunds 0..1 */
		public float opacity = 0.7f;
		public String backgroundColor = "#121212";
		public String textColor = "#FFFFFF";

		void sanitize() {
			x = clamp(x, 0, 1);
			y = clamp(y, 0, 1);
			scale = clamp(scale, 0.5f, 2.5f);
			opacity = clamp(opacity, 0, 1);
			if (parseColor(backgroundColor, -1) == -1) backgroundColor = "#121212";
			if (parseColor(textColor, -1) == -1) textColor = "#FFFFFF";
		}
	}

	public static final class SongHud extends HudElementConfig {
		public String accentColor = "#1DB954";
		public boolean showCover = true;
		public boolean showProgress = true;

		public SongHud() {
			x = 0.01f;
			y = 0.02f;
		}

		@Override
		void sanitize() {
			super.sanitize();
			if (parseColor(accentColor, -1) == -1) accentColor = "#1DB954";
		}
	}

	public static final class LyricsHud extends HudElementConfig {
		/** 1 = nur aktuelle Zeile, 3 = vorherige + aktuelle + nächste */
		public int lines = 3;
		public String highlightColor = "#1DB954";

		public LyricsHud() {
			x = 0.5f;
			y = 0.78f;
			opacity = 0.45f;
			backgroundColor = "#000000";
			textColor = "#D0D0D0";
		}

		@Override
		void sanitize() {
			super.sanitize();
			lines = lines <= 1 ? 1 : 3;
			if (parseColor(highlightColor, -1) == -1) highlightColor = "#1DB954";
		}
	}

	/** "#RRGGBB" → 0xRRGGBB (ohne Alpha) */
	public static int parseColor(String hex, int fallback) {
		if (hex == null) return fallback;
		String h = hex.trim();
		if (h.startsWith("#")) h = h.substring(1);
		if (h.length() != 6) return fallback;
		try {
			return Integer.parseInt(h, 16);
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	public static String toHex(int rgb) {
		return String.format("#%06X", rgb & 0xFFFFFF);
	}

	static float clamp(float v, float min, float max) {
		return Float.isNaN(v) ? min : Math.max(min, Math.min(max, v));
	}

	public static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("luckytunes.json");
	}

	public static LuckyTunesConfig get() {
		if (instance == null) load();
		return instance;
	}

	public static synchronized void load() {
		Path f = file();
		LuckyTunesConfig cfg = null;
		if (Files.exists(f)) {
			try {
				cfg = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), LuckyTunesConfig.class);
			} catch (Exception e) {
				LuckyTunesClient.LOG.warn("Could not read {}, using defaults ({})", f.getFileName(), e.getClass().getSimpleName());
			}
		}
		instance = cfg != null ? cfg : new LuckyTunesConfig();
		instance.sanitize();
		save();
	}

	public static synchronized void save() {
		writeAtomic(file(), GSON.toJson(get()));
	}

	public String redirectUri() {
		return "http://127.0.0.1:" + redirectPort + "/callback";
	}

	public boolean hasClientId() {
		return clientId != null && !clientId.isBlank();
	}

	private void sanitize() {
		if (clientId == null) clientId = "";
		clientId = clientId.trim();
		if (redirectPort < 1024 || redirectPort > 65535) redirectPort = 8765;
		if (songHud == null) songHud = new SongHud();
		if (lyricsHud == null) lyricsHud = new LyricsHud();
		songHud.sanitize();
		lyricsHud.sanitize();
	}

	static void writeAtomic(Path target, String content) {
		try {
			Files.createDirectories(target.getParent());
			Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
			Files.writeString(tmp, content, StandardCharsets.UTF_8);
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			LuckyTunesClient.LOG.warn("Could not save {} ({})", target.getFileName(), e.getClass().getSimpleName());
		}
	}

	static Gson gson() {
		return GSON;
	}
}
