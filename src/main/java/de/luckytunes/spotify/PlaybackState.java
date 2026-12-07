package de.luckytunes.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Unveränderlicher Schnappschuss des Spotify-Players. Die Position wird lokal
 * interpoliert, damit Fortschrittsbalken und Lyrics flüssig laufen, obwohl nur
 * alle paar Sekunden abgefragt wird.
 */
public record PlaybackState(
		String trackId,
		String uri,
		String title,
		String artists,
		String album,
		String coverUrl,
		long durationMs,
		long progressMs,
		boolean playing,
		long fetchedAtNanos,
		String deviceName,
		int volumePercent,
		boolean supportsVolume,
		boolean shuffle,
		String repeat,
		Source source) {

	public enum Source { SPOTIFY_API, WINDOWS_MEDIA }

	/** Aktuelle Position in ms (interpoliert). */
	public long positionMs() {
		if (!playing) return progressMs;
		long elapsed = (System.nanoTime() - fetchedAtNanos) / 1_000_000L;
		long pos = progressMs + elapsed;
		return durationMs > 0 ? Math.min(pos, durationMs) : pos;
	}

	public float progressFraction() {
		return durationMs <= 0 ? 0f : Math.min(1f, positionMs() / (float) durationMs);
	}

	public long remainingMs() {
		return Math.max(0, durationMs - positionMs());
	}

	public PlaybackState withPlaying(boolean nowPlaying) {
		return new PlaybackState(trackId, uri, title, artists, album, coverUrl, durationMs, positionMs(), nowPlaying,
				System.nanoTime(), deviceName, volumePercent, supportsVolume, shuffle, repeat, source);
	}

	public PlaybackState withVolume(int vol) {
		return new PlaybackState(trackId, uri, title, artists, album, coverUrl, durationMs, positionMs(), playing,
				System.nanoTime(), deviceName, vol, supportsVolume, shuffle, repeat, source);
	}

	/** Parst die Antwort von GET /v1/me/player. Gibt null zurück, wenn kein Titel läuft. */
	public static PlaybackState fromPlayerJson(JsonObject json) {
		if (json == null || !json.has("item") || json.get("item").isJsonNull()) return null;
		JsonObject item = json.getAsJsonObject("item");
		String type = str(item, "type");
		String artists;
		String album;
		JsonArray images;
		if ("episode".equals(type) && item.has("show")) {
			JsonObject show = item.getAsJsonObject("show");
			artists = str(show, "name");
			album = str(show, "name");
			images = item.has("images") ? item.getAsJsonArray("images") : show.getAsJsonArray("images");
		} else {
			artists = joinArtists(item.getAsJsonArray("artists"));
			JsonObject alb = item.has("album") && item.get("album").isJsonObject() ? item.getAsJsonObject("album") : null;
			album = alb != null ? str(alb, "name") : "";
			images = alb != null && alb.has("images") ? alb.getAsJsonArray("images") : null;
		}
		JsonObject device = json.has("device") && json.get("device").isJsonObject() ? json.getAsJsonObject("device") : null;
		return new PlaybackState(
				str(item, "id"),
				str(item, "uri"),
				str(item, "name"),
				artists,
				album,
				pickImage(images, 300),
				item.has("duration_ms") ? item.get("duration_ms").getAsLong() : 0,
				json.has("progress_ms") && !json.get("progress_ms").isJsonNull() ? json.get("progress_ms").getAsLong() : 0,
				json.has("is_playing") && json.get("is_playing").getAsBoolean(),
				System.nanoTime(),
				device != null ? str(device, "name") : "",
				device != null && device.has("volume_percent") && !device.get("volume_percent").isJsonNull()
						? device.get("volume_percent").getAsInt() : -1,
				device != null && device.has("supports_volume") && device.get("supports_volume").getAsBoolean(),
				json.has("shuffle_state") && json.get("shuffle_state").getAsBoolean(),
				str(json, "repeat_state"),
				Source.SPOTIFY_API);
	}

	public static String joinArtists(JsonArray arr) {
		if (arr == null) return "";
		List<String> names = new ArrayList<>();
		for (JsonElement e : arr) {
			if (e.isJsonObject()) names.add(str(e.getAsJsonObject(), "name"));
		}
		return String.join(", ", names);
	}

	/** Wählt das Bild, dessen Breite am nächsten an {@code target} liegt. */
	public static String pickImage(JsonArray images, int target) {
		if (images == null || images.isEmpty()) return null;
		String best = null;
		int bestDiff = Integer.MAX_VALUE;
		for (JsonElement e : images) {
			if (!e.isJsonObject()) continue;
			JsonObject img = e.getAsJsonObject();
			int w = img.has("width") && !img.get("width").isJsonNull() ? img.get("width").getAsInt() : target;
			int diff = Math.abs(w - target);
			if (diff < bestDiff) {
				bestDiff = diff;
				best = str(img, "url");
			}
		}
		return best;
	}

	static String str(JsonObject o, String key) {
		if (o == null || !o.has(key) || o.get(key).isJsonNull()) return "";
		JsonElement e = o.get(key);
		return e.isJsonPrimitive() ? e.getAsString() : "";
	}
}
