package de.luckytunes.spotify;

import com.google.gson.JsonObject;

/** Ein Song in einer Liste (Playlist, Lieblingssongs, Suche). */
public record TrackItem(String id, String uri, String title, String artists, long durationMs, String imageUrl) {
	static TrackItem fromJson(JsonObject t) {
		if (t == null || !t.has("uri")) return null;
		String type = PlaybackState.str(t, "type");
		String artists;
		String image;
		if ("episode".equals(type)) {
			JsonObject show = t.has("show") && t.get("show").isJsonObject() ? t.getAsJsonObject("show") : null;
			artists = show != null ? PlaybackState.str(show, "name") : "";
			image = PlaybackState.pickImage(t.has("images") ? t.getAsJsonArray("images") : null, 64);
		} else {
			artists = PlaybackState.joinArtists(t.has("artists") ? t.getAsJsonArray("artists") : null);
			JsonObject album = t.has("album") && t.get("album").isJsonObject() ? t.getAsJsonObject("album") : null;
			image = album != null && album.has("images") ? PlaybackState.pickImage(album.getAsJsonArray("images"), 64) : null;
		}
		return new TrackItem(PlaybackState.str(t, "id"), PlaybackState.str(t, "uri"), PlaybackState.str(t, "name"),
				artists, t.has("duration_ms") ? t.get("duration_ms").getAsLong() : 0, image);
	}
}
