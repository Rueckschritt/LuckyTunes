package de.luckytunes.lyrics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.luckytunes.LuckyTunesClient;
import de.luckytunes.spotify.PlaybackState;
import de.luckytunes.spotify.SpotifyService;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Holt synchrone Lyrics von LRCLIB (https://lrclib.net) – nur im Arbeitsspeicher,
 * nichts wird auf die Platte geschrieben.
 */
public final class LyricsService {
	public enum State { NONE, LOADING, READY, NOT_FOUND, ERROR }

	private static final LyricsService INSTANCE = new LyricsService();
	private static final String BASE = "https://lrclib.net/api";

	public static LyricsService get() {
		return INSTANCE;
	}

	/** Kleiner LRU-Cache im Speicher (Schlüssel = Titel|Künstler). */
	private final Map<String, Lyrics> cache = new LinkedHashMap<>(32, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Lyrics> e) {
			return size() > 40;
		}
	};

	private volatile String currentKey;
	private volatile Lyrics current;
	private volatile State state = State.NONE;
	/** Wann sich die aktive Zeile zuletzt geändert hat (für Überblendung). */
	private int lastIndex = -2;
	private long lineChangedAt;

	private LyricsService() {}

	/** Jeden Client-Tick aufrufen: erkennt Songwechsel und lädt neue Lyrics. */
	public void tick() {
		PlaybackState p = SpotifyService.get().playback();
		if (p == null || p.title().isEmpty()) {
			if (currentKey != null) {
				currentKey = null;
				current = null;
				state = State.NONE;
			}
			return;
		}
		String key = (p.title() + "|" + firstArtist(p.artists())).toLowerCase();
		if (key.equals(currentKey)) return;
		currentKey = key;
		lastIndex = -2;
		Lyrics cached;
		synchronized (cache) {
			cached = cache.get(key);
		}
		if (cached != null) {
			current = cached;
			state = cached.lines().isEmpty() && !cached.instrumental() ? State.NOT_FOUND : State.READY;
			return;
		}
		current = null;
		state = State.LOADING;
		fetch(p).whenComplete((lyrics, ex) -> {
			if (!key.equals(currentKey)) {
				if (lyrics != null) synchronized (cache) { cache.put(key, lyrics); }
				return;
			}
			if (ex != null) {
				LuckyTunesClient.LOG.debug("LRCLIB request failed: {}", de.luckytunes.spotify.SpotifyException.unwrap(ex).getClass().getSimpleName());
				state = State.ERROR;
				return;
			}
			synchronized (cache) {
				cache.put(key, lyrics == null ? new Lyrics(java.util.List.of(), false, false) : lyrics);
			}
			current = lyrics;
			state = lyrics == null ? State.NOT_FOUND : State.READY;
		});
	}

	public State state() { return state; }
	public Lyrics lyrics() { return current; }

	/** Aktuelle Zeile für die übergebene Position, merkt sich Zeilenwechsel für Animationen. */
	public int currentIndex(long positionMs) {
		Lyrics l = current;
		int idx = l == null ? -1 : l.indexAt(positionMs + 150); // minimal früher wirkt synchroner
		if (idx != lastIndex) {
			lastIndex = idx;
			lineChangedAt = System.currentTimeMillis();
		}
		return idx;
	}

	/** 0 → gerade gewechselt, 1 → Überblendung fertig. */
	public float lineTransition() {
		return Math.min(1f, (System.currentTimeMillis() - lineChangedAt) / 250f);
	}

	// ------------------------------------------------------------------ Netzwerk

	private CompletableFuture<Lyrics> fetch(PlaybackState p) {
		String artist = firstArtist(p.artists());
		long durSec = Math.round(p.durationMs() / 1000.0);
		StringBuilder url = new StringBuilder(BASE).append("/get?track_name=").append(enc(p.title()))
				.append("&artist_name=").append(enc(artist));
		if (!p.album().isEmpty()) url.append("&album_name=").append(enc(p.album()));
		if (durSec > 0) url.append("&duration=").append(durSec);
		return request(url.toString()).thenCompose(body -> {
			if (body != null) {
				Lyrics l = fromRecord(JsonParser.parseString(body).getAsJsonObject());
				if (l != null) return CompletableFuture.completedFuture(l);
			}
			// Kein exakter Treffer → mit bereinigtem Titel suchen und besten Treffer nehmen
			String q = BASE + "/search?track_name=" + enc(cleanTitle(p.title())) + "&artist_name=" + enc(artist);
			return request(q).thenApply(res -> res == null ? null : bestMatch(JsonParser.parseString(res).getAsJsonArray(), durSec));
		});
	}

	private CompletableFuture<String> request(String url) {
		HttpRequest req = HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(12))
				.header("User-Agent", LuckyTunesClient.userAgent())
				.GET().build();
		return SpotifyService.get().http().sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
				.thenApply(res -> {
					if (res.statusCode() == 404) return null;
					if (res.statusCode() != 200) throw new IllegalStateException("LRCLIB HTTP " + res.statusCode());
					return res.body();
				});
	}

	private static Lyrics bestMatch(JsonArray arr, long durSec) {
		JsonObject best = null;
		double bestScore = Double.MAX_VALUE;
		for (JsonElement e : arr) {
			if (!e.isJsonObject()) continue;
			JsonObject o = e.getAsJsonObject();
			double d = o.has("duration") && !o.get("duration").isJsonNull() ? o.get("duration").getAsDouble() : 0;
			double diff = durSec > 0 ? Math.abs(d - durSec) : 0;
			if (durSec > 0 && diff > 6) continue;
			boolean synced = o.has("syncedLyrics") && !o.get("syncedLyrics").isJsonNull();
			double score = diff + (synced ? 0 : 100);
			if (score < bestScore) {
				bestScore = score;
				best = o;
			}
		}
		return best == null ? null : fromRecord(best);
	}

	private static Lyrics fromRecord(JsonObject o) {
		if (o.has("instrumental") && o.get("instrumental").getAsBoolean()) return Lyrics.INSTRUMENTAL;
		if (o.has("syncedLyrics") && !o.get("syncedLyrics").isJsonNull()) {
			Lyrics l = Lyrics.parseLrc(o.get("syncedLyrics").getAsString());
			if (!l.lines().isEmpty()) return l;
		}
		if (o.has("plainLyrics") && !o.get("plainLyrics").isJsonNull()) {
			String plain = o.get("plainLyrics").getAsString();
			if (!plain.isBlank()) return Lyrics.plain(plain);
		}
		return null;
	}

	static String firstArtist(String artists) {
		int i = artists.indexOf(", ");
		return i > 0 ? artists.substring(0, i) : artists;
	}

	/** Entfernt Zusätze wie "- Remastered 2011", "(feat. X)", "[Live]". */
	static String cleanTitle(String t) {
		String s = t.replaceAll("(?i)\\s*[(\\[](feat\\.?|ft\\.?|with)[^)\\]]*[)\\]]", "");
		s = s.replaceAll("(?i)\\s+-\\s+.*(remaster|version|live|edit|mix|mono|stereo).*$", "");
		s = s.replaceAll("(?i)\\s*[(\\[][^)\\]]*(remaster|version|live|edit|mono|stereo)[^)\\]]*[)\\]]", "");
		return s.trim().isEmpty() ? t : s.trim();
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}
}
