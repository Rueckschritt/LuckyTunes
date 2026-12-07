package de.luckytunes.ui;

import de.luckytunes.T;
import de.luckytunes.config.LuckyTunesConfig;
import de.luckytunes.spotify.PlaybackState;
import de.luckytunes.spotify.PlaylistItem;

import java.util.List;

/**
 * Privatsphäre-Modus (Streamer-Modus): ersetzt persönliche Spotify-Angaben in der Anzeige.
 * Alle Stellen, die Kontoname, Playlist-Namen/-Cover/-Besitzer oder Gerätename zeigen, holen
 * den Text hier ab – so kann keine Stelle den Schalter "vergessen".
 */
public final class Privacy {
	private Privacy() {
	}

	public static boolean on() {
		return LuckyTunesConfig.get().privacyMode;
	}

	/** Kontoname oben im Menü – im Privatsphäre-Modus nur "Verbunden". */
	public static String accountName(String userName) {
		return on() || userName == null ? T.tr("menu.status.connected") : userName;
	}

	/** Playlist-Name – im Privatsphäre-Modus "Playlist 1", "Playlist 2", … (Position in der Liste). */
	public static String playlistName(PlaylistItem p, List<PlaylistItem> all) {
		if (!on()) return p.name();
		int index = all == null ? -1 : indexOf(all, p);
		return index >= 0 ? T.tr("menu.playlist.numbered", index + 1) : T.tr("menu.playlist");
	}

	/** Cover-URL der Playlist – im Privatsphäre-Modus keine (dann neutrales Symbol). */
	public static String playlistImage(PlaylistItem p) {
		return on() ? null : p.imageUrl();
	}

	/** Besitzer der Playlist – im Privatsphäre-Modus leer. */
	public static String playlistOwner(PlaylistItem p) {
		return on() ? "" : p.owner();
	}

	/** Zeile unter dem Titel in der Player-Leiste: "auf Gerät" (Web API) bzw. "über App" (Windows). */
	public static String deviceLine(PlaybackState p, boolean api) {
		if (p.deviceName().isEmpty()) return "";
		if (api && on()) return ""; // Gerätename ausblenden
		return T.tr(api ? "player.on" : "player.via", p.deviceName());
	}

	private static int indexOf(List<PlaylistItem> all, PlaylistItem p) {
		for (int i = 0; i < all.size(); i++) {
			if (all.get(i).id().equals(p.id())) return i;
		}
		return -1;
	}
}
