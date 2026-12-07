package de.luckytunes.spotify;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** Dünner, asynchroner Wrapper um die Spotify Web API. */
final class SpotifyApi {
	static final String BASE = "https://api.spotify.com/v1";

	private final HttpClient http;
	private final SpotifyService service;

	SpotifyApi(HttpClient http, SpotifyService service) {
		this.http = http;
		this.service = service;
	}

	/** GET und als JSON parsen. Liefert null bei 204 (z. B. "nichts spielt"). */
	CompletableFuture<JsonObject> getJson(String path) {
		return call("GET", path, null).thenApply(body ->
				body == null || body.isBlank() ? null : JsonParser.parseString(body).getAsJsonObject());
	}

	CompletableFuture<Void> send(String method, String path, String jsonBody) {
		return call(method, path, jsonBody).thenApply(b -> null);
	}

	private CompletableFuture<String> call(String method, String path, String jsonBody) {
		long wait = service.rateLimitRemainingMs();
		if (wait > 0) return CompletableFuture.failedFuture(new SpotifyException.RateLimited(wait));
		return service.accessToken()
				.thenCompose(token -> sendRaw(method, path, jsonBody, token))
				.thenCompose(res -> {
					if (res.statusCode() == 401) {
						// Token abgelaufen/zurückgezogen → einmal erneuern und wiederholen
						return service.forceRefresh()
								.thenCompose(token -> sendRaw(method, path, jsonBody, token))
								.thenApply(this::handle);
					}
					return CompletableFuture.completedFuture(handle(res));
				});
	}

	private CompletableFuture<HttpResponse<String>> sendRaw(String method, String path, String jsonBody, String token) {
		Supplier<HttpRequest.BodyPublisher> body = () -> jsonBody == null
				? ("GET".equals(method) ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(""))
				: HttpRequest.BodyPublishers.ofString(jsonBody);
		HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(path.startsWith("http") ? path : BASE + path))
				.timeout(Duration.ofSeconds(10))
				.header("Authorization", "Bearer " + token)
				.method(method, body.get());
		if (jsonBody != null) b.header("Content-Type", "application/json");
		return http.sendAsync(b.build(), HttpResponse.BodyHandlers.ofString());
	}

	private String handle(HttpResponse<String> res) {
		int code = res.statusCode();
		if (code >= 200 && code < 300) return res.body();
		if (code == 429) {
			long seconds = res.headers().firstValue("Retry-After").map(s -> {
				try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) { return 5L; }
			}).orElse(5L);
			long ms = Math.max(1, seconds) * 1000L;
			service.onRateLimited(ms);
			throw new SpotifyException.RateLimited(ms);
		}
		String reason = "";
		String message = "";
		try {
			JsonObject err = JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonObject("error");
			reason = PlaybackState.str(err, "reason");
			message = PlaybackState.str(err, "message");
		} catch (Exception ignored) {
		}
		String lower = message.toLowerCase(java.util.Locale.ROOT);
		if (code == 401) throw new SpotifyException.AuthExpired();
		if (code == 403) {
			if ("PREMIUM_REQUIRED".equals(reason) || lower.contains("premium")) {
				throw new SpotifyException.Forbidden("error.premium_required");
			}
			// Development Mode: Konto ist nicht unter "User Management" der App eingetragen
			if (lower.contains("registered") || lower.contains("developer.spotify.com") || lower.contains("user management")) {
				throw new SpotifyException.Forbidden("error.user_not_registered");
			}
			throw new SpotifyException.Forbidden("error.forbidden");
		}
		if (code == 404 && ("NO_ACTIVE_DEVICE".equals(reason) || lower.contains("device"))) {
			throw new SpotifyException.NoDevice();
		}
		if (code == 404) throw new SpotifyException.NotFound();
		if (code >= 500) throw new SpotifyException("error.spotify_down", code);
		throw new SpotifyException("error.http", code);
	}
}
