package de.luckytunes.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Bibliotheks-Abfragen: Playlists, Lieblingssongs, Playlist-Titel, Suche. Alles asynchron. */
public final class Library {
	/** Ergebnis einer Seite + ob es weitere gibt. */
	public record Page<T>(List<T> items, int nextOffset, int total) {
		public boolean hasMore() { return nextOffset >= 0; }
	}

	/** Titel einer Playlist – {@code available=false}, wenn Spotify sie nicht herausgibt (fremde Playlist). */
	public record PlaylistTracks(Page<TrackItem> page, boolean available) {}

	private final SpotifyApi api;

	Library(SpotifyApi api) {
		this.api = api;
	}

	public CompletableFuture<Page<PlaylistItem>> playlists(int offset) {
		return api.getJson("/me/playlists?limit=50&offset=" + offset).thenApply(json -> {
			List<PlaylistItem> list = new ArrayList<>();
			for (JsonElement e : items(json)) {
				if (e.isJsonObject()) {
					PlaylistItem p = PlaylistItem.fromJson(e.getAsJsonObject());
					if (p != null) list.add(p);
				}
			}
			return new Page<>(list, next(json, offset, 50), total(json));
		});
	}

	public CompletableFuture<Page<TrackItem>> savedTracks(int offset) {
		return api.getJson("/me/tracks?limit=50&offset=" + offset).thenApply(json -> {
			List<TrackItem> list = new ArrayList<>();
			for (JsonElement e : items(json)) {
				if (e.isJsonObject()) add(list, e.getAsJsonObject(), "track");
			}
			return new Page<>(list, next(json, offset, 50), total(json));
		});
	}

	public CompletableFuture<PlaylistTracks> playlistTracks(String playlistId, int offset) {
		return api.getJson("/playlists/" + playlistId + "/items?limit=50&offset=" + offset)
				.thenApply(json -> {
					List<TrackItem> list = new ArrayList<>();
					for (JsonElement e : items(json)) {
						if (e.isJsonObject()) {
							JsonObject o = e.getAsJsonObject();
							if (!add(list, o, "item")) add(list, o, "track");
						}
					}
					return new PlaylistTracks(new Page<>(list, next(json, offset, 50), total(json)), true);
				})
				.exceptionally(ex -> {
					Throwable c = SpotifyException.unwrap(ex);
					if (c instanceof SpotifyException.Forbidden || c instanceof SpotifyException.NotFound) {
						return new PlaylistTracks(new Page<>(List.of(), -1, 0), false);
					}
					throw ex instanceof RuntimeException re ? re : new RuntimeException(ex);
				});
	}

	/** Suche nach Songs (Spotify erlaubt im Development Mode max. 10 pro Anfrage). */
	public CompletableFuture<Page<TrackItem>> search(String query, int offset) {
		String q = URLEncoder.encode(query, StandardCharsets.UTF_8);
		return api.getJson("/search?type=track&limit=10&offset=" + offset + "&q=" + q).thenApply(json -> {
			JsonObject tracks = json != null && json.has("tracks") ? json.getAsJsonObject("tracks") : null;
			List<TrackItem> list = new ArrayList<>();
			for (JsonElement e : items(tracks)) {
				if (e.isJsonObject()) {
					TrackItem t = TrackItem.fromJson(e.getAsJsonObject());
					if (t != null) list.add(t);
				}
			}
			return new Page<>(list, next(tracks, offset, 10), total(tracks));
		});
	}

	private static boolean add(List<TrackItem> list, JsonObject wrapper, String key) {
		if (!wrapper.has(key) || !wrapper.get(key).isJsonObject()) return false;
		TrackItem t = TrackItem.fromJson(wrapper.getAsJsonObject(key));
		if (t != null && !t.uri().startsWith("spotify:local:")) list.add(t);
		return true;
	}

	private static JsonArray items(JsonObject json) {
		return json != null && json.has("items") && json.get("items").isJsonArray() ? json.getAsJsonArray("items") : new JsonArray();
	}

	private static int total(JsonObject json) {
		return json != null && json.has("total") ? json.get("total").getAsInt() : 0;
	}

	private static int next(JsonObject json, int offset, int limit) {
		if (json == null || !json.has("next") || json.get("next").isJsonNull()) return -1;
		return offset + limit;
	}
}
