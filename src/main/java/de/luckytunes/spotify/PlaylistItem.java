package de.luckytunes.spotify;

import com.google.gson.JsonObject;

/** Eine Playlist aus "Meine Playlists". */
public record PlaylistItem(String id, String uri, String name, String owner, String imageUrl, int trackCount) {
	static PlaylistItem fromJson(JsonObject p) {
		if (p == null || !p.has("id")) return null;
		String owner = p.has("owner") && p.get("owner").isJsonObject()
				? PlaybackState.str(p.getAsJsonObject("owner"), "display_name") : "";
		int count = 0;
		// Seit Feb. 2026 heißt das Feld "items" (früher "tracks")
		for (String key : new String[]{"items", "tracks"}) {
			if (p.has(key) && p.get(key).isJsonObject() && p.getAsJsonObject(key).has("total")) {
				count = p.getAsJsonObject(key).get("total").getAsInt();
				break;
			}
		}
		return new PlaylistItem(PlaybackState.str(p, "id"), PlaybackState.str(p, "uri"), PlaybackState.str(p, "name"),
				owner, PlaybackState.pickImage(p.has("images") && p.get("images").isJsonArray() ? p.getAsJsonArray("images") : null, 64),
				count);
	}
}
