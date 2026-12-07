package de.luckytunes.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.luckytunes.LuckyTunesClient;
import de.luckytunes.T;
import de.luckytunes.config.LuckyTunesConfig;
import de.luckytunes.config.TokenStore;
import de.luckytunes.media.WindowsMediaBridge;

import java.net.http.HttpClient;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Zentrale: Login, Token-Erneuerung und Hintergrund-Polling von "currently playing".
 * Alle Netzwerkaufrufe laufen auf eigenen Daemon-Threads – der Render-Thread liest
 * nur volatile Felder und blockiert nie.
 */
public final class SpotifyService {
	public enum Status {
		NOT_CONFIGURED, LOGGED_OUT, LOGGING_IN, WAITING_FOR_SPOTIFY, CONNECTED
	}

	private static final SpotifyService INSTANCE = new SpotifyService();

	public static SpotifyService get() {
		return INSTANCE;
	}

	private final HttpClient http;
	private final SpotifyAuth auth;
	private final SpotifyApi api;
	private final ScheduledExecutorService scheduler;
	private final Library library;
	private final WindowsMediaBridge windowsMedia = new WindowsMediaBridge();

	private volatile TokenStore tokens;
	private volatile Status status = Status.NOT_CONFIGURED;
	private volatile PlaybackState playback;
	private volatile String userName;
	private volatile String userId;
	private volatile PlaybackState windowsPlayback;
	private volatile long lastWindowsPoll;
	private volatile boolean windowsPollInFlight;
	private volatile T.Msg lastError;
	private volatile int networkFailures;
	private long lastPollWarnAt;
	private volatile long lastErrorAt;
	private volatile long rateLimitedUntil;
	private volatile boolean menuOpen;
	private volatile boolean spotifyProcessRunning;

	private CompletableFuture<TokenStore> refreshing;
	private ScheduledFuture<?> nextPoll;
	private long nextPollAt;

	private SpotifyService() {
		AtomicInteger n = new AtomicInteger();
		ExecutorService httpPool = Executors.newCachedThreadPool(r -> {
			Thread t = new Thread(r, "LuckyTunes-HTTP-" + n.incrementAndGet());
			t.setDaemon(true);
			return t;
		});
		http = HttpClient.newBuilder()
				.connectTimeout(Duration.ofSeconds(10))
				.followRedirects(HttpClient.Redirect.NORMAL)
				.executor(httpPool)
				.build();
		scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
			Thread t = new Thread(r, "LuckyTunes-Poll");
			t.setDaemon(true);
			return t;
		});
		auth = new SpotifyAuth(http);
		api = new SpotifyApi(http, this);
		library = new Library(api);
	}

	public Library library() {
		return library;
	}

	public HttpClient http() {
		return http;
	}

	SpotifyApi api() {
		return api;
	}

	// ------------------------------------------------------------------ Lebenszyklus

	public void start() {
		LuckyTunesConfig cfg = LuckyTunesConfig.get();
		TokenStore stored = TokenStore.load();
		if (stored != null && cfg.hasClientId() && cfg.clientId.equals(stored.clientId)) {
			tokens = stored;
			status = Status.WAITING_FOR_SPOTIFY;
		} else {
			status = cfg.hasClientId() ? Status.LOGGED_OUT : Status.NOT_CONFIGURED;
		}
		scheduler.scheduleWithFixedDelay(this::checkSpotifyProcess, 1, 4, TimeUnit.SECONDS);
		if (WindowsMediaBridge.SUPPORTED) {
			scheduler.scheduleWithFixedDelay(this::pollWindowsMedia, 2, 1, TimeUnit.SECONDS);
		}
		pollSoon(500);
	}

	public void shutdown() {
		auth.cancelLogin();
		scheduler.shutdownNow();
		windowsMedia.shutdown();
	}

	// ------------------------------------------------------------------ Login

	public void login() {
		LuckyTunesConfig cfg = LuckyTunesConfig.get();
		if (!cfg.hasClientId()) {
			status = Status.NOT_CONFIGURED;
			return;
		}
		status = Status.LOGGING_IN;
		lastError = null;
		auth.login(cfg.clientId, cfg.redirectPort).whenComplete((t, ex) -> {
			if (ex != null) {
				if (status == Status.LOGGING_IN) status = tokens != null ? Status.WAITING_FOR_SPOTIFY : Status.LOGGED_OUT;
				setError(SpotifyException.describe(ex));
				return;
			}
			tokens = t;
			t.save();
			userName = null;
			status = Status.WAITING_FOR_SPOTIFY;
			LuckyTunesClient.LOG.info("Spotify login successful");
			pollSoon(0);
		});
	}

	public void cancelLogin() {
		auth.cancelLogin();
	}

	public void logout() {
		auth.cancelLogin();
		tokens = null;
		playback = null;
		userName = null;
		TokenStore.delete();
		status = LuckyTunesConfig.get().hasClientId() ? Status.LOGGED_OUT : Status.NOT_CONFIGURED;
	}

	/** Nach Änderung der Client ID: alte Tokens verwerfen. */
	public void onConfigChanged() {
		TokenStore t = tokens;
		if (t != null && !LuckyTunesConfig.get().clientId.equals(t.clientId)) logout();
		else if (t == null) status = LuckyTunesConfig.get().hasClientId() ? Status.LOGGED_OUT : Status.NOT_CONFIGURED;
	}

	// ------------------------------------------------------------------ Tokens

	CompletableFuture<String> accessToken() {
		TokenStore t = tokens;
		if (t == null) return CompletableFuture.failedFuture(new SpotifyException("error.not_logged_in"));
		if (!t.isExpiringSoon()) return CompletableFuture.completedFuture(t.accessToken);
		return forceRefresh();
	}

	/** Erneuert den Token – mehrere gleichzeitige Aufrufer teilen sich eine Anfrage. */
	synchronized CompletableFuture<String> forceRefresh() {
		TokenStore t = tokens;
		if (t == null) return CompletableFuture.failedFuture(new SpotifyException("error.not_logged_in"));
		if (refreshing == null) {
			CompletableFuture<TokenStore> f = auth.refresh(t);
			refreshing = f;
			f.whenComplete((nt, ex) -> {
				synchronized (SpotifyService.this) {
					if (refreshing == f) refreshing = null;
				}
				if (nt != null) {
					tokens = nt;
					nt.save();
				} else if (SpotifyException.unwrap(ex) instanceof SpotifyException.AuthExpired) {
					logout();
					setError(new T.Msg("error.auth_expired"));
				}
			});
		}
		return refreshing.thenApply(nt -> nt.accessToken);
	}

	// ------------------------------------------------------------------ Polling

	/** Nächste Abfrage spätestens in {@code delayMs} ausführen. */
	public synchronized void pollSoon(long delayMs) {
		if (scheduler.isShutdown()) return;
		long at = System.currentTimeMillis() + delayMs;
		if (nextPoll != null && !nextPoll.isDone()) {
			if (nextPollAt <= at) return;
			nextPoll.cancel(false);
		}
		nextPollAt = at;
		nextPoll = scheduler.schedule(this::pollSafe, delayMs, TimeUnit.MILLISECONDS);
	}

	private synchronized void scheduleAfterPoll(long delayMs) {
		if (scheduler.isShutdown()) return;
		long at = System.currentTimeMillis() + delayMs;
		if (nextPoll != null && !nextPoll.isDone() && nextPollAt <= at) return;
		if (nextPoll != null) nextPoll.cancel(false);
		nextPollAt = at;
		nextPoll = scheduler.schedule(this::pollSafe, delayMs, TimeUnit.MILLISECONDS);
	}

	private void pollSafe() {
		synchronized (this) {
			nextPoll = null; // diese Abfrage läuft gerade – neue dürfen eingeplant werden
		}
		try {
			long delay = poll();
			if (delay > 0) scheduleAfterPoll(delay);
		} catch (Throwable t) {
			long now = System.currentTimeMillis();
			if (now - lastPollWarnAt > 600_000) {
				lastPollWarnAt = now;
				LuckyTunesClient.LOG.warn("LuckyTunes polling failed: {}", t.getClass().getSimpleName());
			}
			scheduleAfterPoll(15_000);
		}
	}

	/** Läuft auf dem Poll-Thread (darf blockieren). Gibt die Wartezeit bis zur nächsten Abfrage zurück. */
	private long poll() {
		if (tokens == null) {
			if (status != Status.LOGGING_IN) {
				status = LuckyTunesConfig.get().hasClientId() ? Status.LOGGED_OUT : Status.NOT_CONFIGURED;
			}
			playback = null;
			return -1; // erst nach Login weiter
		}
		long limited = rateLimitRemainingMs();
		if (limited > 0) return limited + 250;

		try {
			if (userName == null) {
				JsonObject me = api.getJson("/me").get(15, TimeUnit.SECONDS);
				String name = me != null ? PlaybackState.str(me, "display_name") : "";
				userId = me != null ? PlaybackState.str(me, "id") : null;
				userName = name.isEmpty() && me != null ? PlaybackState.str(me, "id") : name;
			}
			JsonObject json = api.getJson("/me/player?additional_types=episode").get(15, TimeUnit.SECONDS);
			PlaybackState state = PlaybackState.fromPlayerJson(json);
			playback = state;
			status = state != null ? Status.CONNECTED : Status.WAITING_FOR_SPOTIFY;
			networkFailures = 0;
			if (lastError != null && System.currentTimeMillis() - lastErrorAt > 8000) lastError = null;
			return nextDelay(state);
		} catch (Exception e) {
			Throwable cause = SpotifyException.unwrap(e);
			if (cause instanceof SpotifyException.RateLimited rl) return rl.retryAfterMs + 250;
			if (cause instanceof SpotifyException.AuthExpired) {
				logout();
				setError(new T.Msg("error.auth_expired"));
				return -1;
			}
			setError(SpotifyException.describe(cause));
			LuckyTunesClient.LOG.debug("Spotify request failed: {}", cause.getClass().getSimpleName());
			if (cause instanceof SpotifyException.Forbidden) return 60_000;
			// Exponentielles Backoff bei Netzwerk-/Serverfehlern: 5 s, 10 s, 20 s, 40 s, max. 60 s
			int n = Math.min(4, networkFailures++);
			return Math.min(60_000, 5_000L << n);
		}
	}

	private long nextDelay(PlaybackState s) {
		if (s == null) {
			// Nichts aktiv: selten fragen; läuft Spotify, etwas öfter.
			return spotifyProcessRunning ? 6_000 : 20_000;
		}
		long base;
		if (s.playing()) base = menuOpen ? 1_500 : 3_000;
		else base = menuOpen ? 2_500 : 6_000;
		// Kurz nach Songende sofort nachfragen, damit der neue Titel schnell erscheint
		if (s.playing() && s.durationMs() > 0) {
			long remain = s.remainingMs() + 400;
			if (remain < base) base = Math.max(400, remain);
		}
		return base;
	}

	/** Erkennt, ob Spotify gestartet wurde, und fragt dann sofort ab. */
	private void checkSpotifyProcess() {
		try {
			boolean running = ProcessHandle.allProcesses().anyMatch(p -> p.info().command()
					.map(c -> {
						String l = c.toLowerCase(Locale.ROOT).replace('\\', '/');
						return l.endsWith("/spotify.exe") || l.endsWith("/spotify");
					}).orElse(false));
			boolean was = spotifyProcessRunning;
			spotifyProcessRunning = running;
			if (running && !was && tokens != null) {
				LuckyTunesClient.LOG.debug("Spotify process detected");
				pollSoon(2_000);
			}
		} catch (Throwable ignored) {
		}
	}

	// ------------------------------------------------------------------ Rate-Limit & Fehler

	void onRateLimited(long ms) {
		rateLimitedUntil = System.currentTimeMillis() + ms;
		LuckyTunesClient.LOG.debug("Spotify rate limit, pausing {} s", ms / 1000);
	}

	long rateLimitRemainingMs() {
		return Math.max(0, rateLimitedUntil - System.currentTimeMillis());
	}

	void setError(T.Msg msg) {
		lastError = msg;
		lastErrorAt = System.currentTimeMillis();
	}

	// ------------------------------------------------------------------ Getter für die UI

	public Status status() { return status; }
	/** Aktueller Titel – aus der Web API oder (Fallback) aus der Windows-Media-Session. */
	public PlaybackState playback() {
		PlaybackState p = playback;
		if (status == Status.CONNECTED && p != null) return p;
		return windowsPlayback;
	}

	/** true, wenn gerade die Windows-Media-Session statt der Web API angezeigt wird. */
	public boolean usingFallback() {
		return !(status == Status.CONNECTED && playback != null) && windowsPlayback != null;
	}

	public String userId() { return userId; }
	public String userName() { return userName; }
	public boolean isLoggedIn() { return tokens != null; }
	public boolean isSpotifyRunning() { return spotifyProcessRunning; }

	/** Windows-Medienmodus verfügbar (nur Windows) und in den Einstellungen aktiv. */
	public static boolean windowsModeActive() {
		return WindowsMediaBridge.SUPPORTED && LuckyTunesConfig.get().windowsMediaEnabled;
	}

	public T.Msg lastError() {
		T.Msg e = lastError;
		if (e != null && System.currentTimeMillis() - lastErrorAt > 15_000) {
			lastError = null;
			return null;
		}
		return e;
	}

	public void setMenuOpen(boolean open) {
		menuOpen = open;
		if (open) pollSoon(0);
	}

	// ------------------------------------------------------------------ Windows-Fallback

	private void pollWindowsMedia() {
		try {
			boolean apiActive = status == Status.CONNECTED && playback != null;
			if (!LuckyTunesConfig.get().windowsMediaEnabled) {
				windowsPlayback = null;
				windowsMedia.stop();
				return;
			}
			if (apiActive) {
				windowsPlayback = null;
				return;
			}
			long interval = menuOpen ? 1_000 : 2_000;
			if (System.currentTimeMillis() - lastWindowsPoll < interval) return;
			if (windowsPollInFlight) return;
			lastWindowsPoll = System.currentTimeMillis();
			windowsPollInFlight = true;
			windowsMedia.state().whenComplete((s, ex) -> {
				windowsPlayback = ex == null ? s : null;
				windowsPollInFlight = false;
			});
		} catch (Throwable t) {
			windowsPlayback = null;
			windowsPollInFlight = false;
		}
	}

	public java.util.concurrent.CompletableFuture<byte[]> windowsThumbnail() {
		return windowsMedia.thumbnail();
	}

	// ------------------------------------------------------------------ Steuerung

	public void togglePlay() {
		PlaybackState p = playback();
		if (p != null && p.source() == PlaybackState.Source.WINDOWS_MEDIA) {
			windowsPlayback = p.withPlaying(!p.playing());
			windowsMedia.togglePlay().whenComplete((v, ex) -> lastWindowsPoll = 0);
			return;
		}
		if (!isLoggedIn()) return;
		boolean play = p == null || !p.playing();
		if (p != null) playback = p.withPlaying(play);
		control("PUT", play ? "/me/player/play" : "/me/player/pause", null);
	}

	public void next() {
		PlaybackState p = playback();
		if (p != null && p.source() == PlaybackState.Source.WINDOWS_MEDIA) {
			windowsMedia.next().whenComplete((v, ex) -> lastWindowsPoll = 0);
			return;
		}
		control("POST", "/me/player/next", null);
	}

	public void previous() {
		PlaybackState p = playback();
		if (p != null && p.source() == PlaybackState.Source.WINDOWS_MEDIA) {
			windowsMedia.previous().whenComplete((v, ex) -> lastWindowsPoll = 0);
			return;
		}
		control("POST", "/me/player/previous", null);
	}

	public void setVolume(int percent) {
		int v = Math.max(0, Math.min(100, percent));
		PlaybackState p = playback;
		if (p != null) playback = p.withVolume(v);
		control("PUT", "/me/player/volume?volume_percent=" + v, null);
	}

	public void seek(long positionMs) {
		PlaybackState p = playback;
		if (p == null || p.source() != PlaybackState.Source.SPOTIFY_API) return;
		playback = new PlaybackState(p.trackId(), p.uri(), p.title(), p.artists(), p.album(), p.coverUrl(), p.durationMs(),
				positionMs, p.playing(), System.nanoTime(), p.deviceName(), p.volumePercent(), p.supportsVolume(),
				p.shuffle(), p.repeat(), p.source());
		control("PUT", "/me/player/seek?position_ms=" + Math.max(0, positionMs), null);
	}

	/** Spielt einen Song innerhalb eines Kontexts (Playlist/Lieblingssongs) – weiter geht es dann im Kontext. */
	public void playInContext(String contextUri, String trackUri) {
		JsonObject body = new JsonObject();
		body.addProperty("context_uri", contextUri);
		if (trackUri != null) {
			JsonObject offset = new JsonObject();
			offset.addProperty("uri", trackUri);
			body.add("offset", offset);
		}
		control("PUT", "/me/player/play", body.toString());
	}

	/** Spielt eine Liste von Songs, beginnend bei {@code index}. */
	public void playTracks(List<String> uris, int index) {
		JsonObject body = new JsonObject();
		JsonArray arr = new JsonArray();
		// Spotify akzeptiert max. ~100 URIs pro Anfrage
		int from = Math.max(0, Math.min(index, uris.size() - 1));
		int start = Math.max(0, from - 20);
		int end = Math.min(uris.size(), start + 100);
		for (int i = start; i < end; i++) arr.add(uris.get(i));
		body.add("uris", arr);
		JsonObject offset = new JsonObject();
		offset.addProperty("position", from - start);
		body.add("offset", offset);
		control("PUT", "/me/player/play", body.toString());
	}

	/** Lieblingssongs als Kontext (damit danach die nächsten Lieblingssongs kommen). */
	public String likedSongsContext() {
		String id = userId;
		return id == null || id.isEmpty() ? null : "spotify:user:" + id + ":collection";
	}

	private void control(String method, String path, String body) {
		if (!isLoggedIn()) {
			setError(new T.Msg("error.not_logged_in"));
			return;
		}
		api.send(method, path, body).whenComplete((v, ex) -> {
			if (ex == null) {
				pollSoon(350);
				return;
			}
			Throwable c = SpotifyException.unwrap(ex);
			if (c instanceof SpotifyException.NoDevice && !path.contains("device_id=")) {
				// Kein aktives Gerät → erstes verfügbares Spotify-Gerät wählen und erneut versuchen
				pickDevice().whenComplete((deviceId, ex2) -> {
					if (deviceId == null) {
						setError(new T.Msg("error.no_device_found"));
						return;
					}
					String sep = path.contains("?") ? "&" : "?";
					control(method, path + sep + "device_id=" + URLEncoder.encode(deviceId, StandardCharsets.UTF_8), body);
				});
				return;
			}
			setError(SpotifyException.describe(c));
			pollSoon(350);
		});
	}

	private CompletableFuture<String> pickDevice() {
		return api.getJson("/me/player/devices").thenApply(json -> {
			if (json == null || !json.has("devices")) return null;
			String best = null;
			int bestScore = -1;
			for (JsonElement e : json.getAsJsonArray("devices")) {
				JsonObject d = e.getAsJsonObject();
				if (d.has("is_restricted") && d.get("is_restricted").getAsBoolean()) continue;
				int score = 0;
				if (d.has("is_active") && d.get("is_active").getAsBoolean()) score += 10;
				if ("Computer".equalsIgnoreCase(PlaybackState.str(d, "type"))) score += 5;
				if (score > bestScore) {
					bestScore = score;
					best = PlaybackState.str(d, "id");
				}
			}
			return best;
		});
	}
}
