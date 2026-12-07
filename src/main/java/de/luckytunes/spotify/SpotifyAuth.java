package de.luckytunes.spotify;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.luckytunes.T;
import de.luckytunes.config.TokenStore;
import net.minecraft.util.Util;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * OAuth "Authorization Code mit PKCE" – nur Client ID, kein Client Secret.
 * Der Redirect landet auf einem winzigen lokalen HTTP-Server (127.0.0.1), der nur
 * für die Dauer des Logins läuft.
 */
public final class SpotifyAuth {
	private static final String AUTHORIZE_URL = "https://accounts.spotify.com/authorize";
	private static final String TOKEN_URL = "https://accounts.spotify.com/api/token";
	static final String SCOPES = String.join(" ",
			"user-read-playback-state",
			"user-modify-playback-state",
			"user-read-currently-playing",
			"playlist-read-private",
			"playlist-read-collaborative",
			"user-library-read");
	private static final int LOGIN_TIMEOUT_MS = 5 * 60 * 1000;
	private static final SecureRandom RANDOM = new SecureRandom();

	private final HttpClient http;
	private volatile ServerSocket activeServer;

	SpotifyAuth(HttpClient http) {
		this.http = http;
	}

	/** Startet den Login im Browser. Läuft komplett im Hintergrund. */
	CompletableFuture<TokenStore> login(String clientId, int port) {
		cancelLogin();
		String verifier = randomUrlSafe(64);
		String challenge = base64Url(sha256(verifier));
		String state = randomUrlSafe(16);
		String redirectUri = "http://127.0.0.1:" + port + "/callback";

		ServerSocket server;
		try {
			server = new ServerSocket();
			server.setReuseAddress(true);
			server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port));
			server.setSoTimeout(LOGIN_TIMEOUT_MS);
		} catch (IOException e) {
			return CompletableFuture.failedFuture(new SpotifyException("error.port_in_use", port));
		}
		activeServer = server;

		String url = AUTHORIZE_URL + "?" + form(Map.of(
				"client_id", clientId,
				"response_type", "code",
				"redirect_uri", redirectUri,
				"code_challenge_method", "S256",
				"code_challenge", challenge,
				"state", state,
				"scope", SCOPES));

		CompletableFuture<String> codeFuture = CompletableFuture.supplyAsync(() -> waitForCode(server, state), r -> {
			Thread t = new Thread(r, "LuckyTunes-Login");
			t.setDaemon(true);
			t.start();
		});
		Util.getPlatform().openUri(URI.create(url));

		return codeFuture.thenCompose(code -> postToken(Map.of(
				"grant_type", "authorization_code",
				"code", code,
				"redirect_uri", redirectUri,
				"client_id", clientId,
				"code_verifier", verifier), clientId, null));
	}

	void cancelLogin() {
		ServerSocket s = activeServer;
		activeServer = null;
		if (s != null) {
			try { s.close(); } catch (IOException ignored) {}
		}
	}

	/** Holt mit dem Refresh-Token einen neuen Access-Token. */
	CompletableFuture<TokenStore> refresh(TokenStore old) {
		return postToken(Map.of(
				"grant_type", "refresh_token",
				"refresh_token", old.refreshToken,
				"client_id", old.clientId), old.clientId, old.refreshToken);
	}

	private CompletableFuture<TokenStore> postToken(Map<String, String> params, String clientId, String oldRefresh) {
		HttpRequest req = HttpRequest.newBuilder(URI.create(TOKEN_URL))
				.timeout(Duration.ofSeconds(15))
				.header("Content-Type", "application/x-www-form-urlencoded")
				.POST(HttpRequest.BodyPublishers.ofString(form(params)))
				.build();
		return http.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenApply(res -> {
			JsonObject json;
			try {
				json = JsonParser.parseString(res.body()).getAsJsonObject();
			} catch (Exception e) {
				throw new SpotifyException("error.invalid_response", res.statusCode());
			}
			if (res.statusCode() != 200) {
				String err = json.has("error") ? json.get("error").getAsString() : "unbekannt";
				if ("invalid_grant".equals(err)) throw new SpotifyException.AuthExpired();
				if ("invalid_client".equals(err)) throw new SpotifyException("error.invalid_client");
				throw new SpotifyException("error.login_failed", err.replaceAll("[^a-zA-Z0-9_ -]", ""));
			}
			TokenStore t = new TokenStore();
			t.clientId = clientId;
			t.accessToken = json.get("access_token").getAsString();
			t.refreshToken = json.has("refresh_token") ? json.get("refresh_token").getAsString() : oldRefresh;
			t.expiresAt = System.currentTimeMillis() + json.get("expires_in").getAsLong() * 1000L;
			return t;
		});
	}

	/** Blockiert (im Login-Thread!) bis der Browser auf /callback umleitet. */
	private String waitForCode(ServerSocket server, String expectedState) {
		try (server) {
			while (true) {
				try (Socket socket = server.accept()) {
					socket.setSoTimeout(5000);
					BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
					String requestLine = in.readLine();
					if (requestLine == null) continue;
					String[] parts = requestLine.split(" ");
					if (parts.length < 2 || !parts[1].startsWith("/callback")) {
						respond(socket, 404, T.tr("callback.not_found.title"), T.tr("callback.not_found.text"));
						continue;
					}
					Map<String, String> q = parseQuery(parts[1]);
					if (q.containsKey("error")) {
						String reason = q.get("error").replaceAll("[^a-zA-Z0-9_ -]", "");
						respond(socket, 200, T.tr("callback.cancelled.title"), T.tr("callback.cancelled.text", reason));
						throw new SpotifyException("error.login_cancelled", reason);
					}
					if (!expectedState.equals(q.get("state")) || !q.containsKey("code")) {
						respond(socket, 400, T.tr("callback.invalid.title"), T.tr("callback.invalid.text"));
						throw new SpotifyException("error.login_state");
					}
					respond(socket, 200, T.tr("callback.success.title"), T.tr("callback.success.text"));
					return q.get("code");
				}
			}
		} catch (SocketTimeoutException e) {
			throw new CompletionException(new SpotifyException("error.login_timeout"));
		} catch (SpotifyException e) {
			throw new CompletionException(e);
		} catch (IOException e) {
			throw new CompletionException(new SpotifyException("error.login_aborted"));
		} finally {
			if (activeServer == server) activeServer = null;
		}
	}

	private static void respond(Socket socket, int status, String title, String text) throws IOException {
		String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>LuckyTunes</title>"
				+ "<style>body{background:#121212;color:#fff;font-family:Segoe UI,Arial,sans-serif;display:flex;"
				+ "align-items:center;justify-content:center;height:100vh;margin:0}"
				+ ".c{background:#181818;padding:40px 48px;border-radius:16px;text-align:center;max-width:460px}"
				+ "h1{color:#1DB954;margin-top:0}p{color:#b3b3b3;line-height:1.5}</style></head>"
				+ "<body><div class=\"c\"><h1>" + escape(title) + "</h1><p>" + escape(text) + "</p></div></body></html>";
		byte[] body = html.getBytes(StandardCharsets.UTF_8);
		String head = "HTTP/1.1 " + status + " OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
				+ body.length + "\r\nConnection: close\r\n\r\n";
		OutputStream out = socket.getOutputStream();
		out.write(head.getBytes(StandardCharsets.US_ASCII));
		out.write(body);
		out.flush();
	}

	private static Map<String, String> parseQuery(String path) {
		Map<String, String> map = new HashMap<>();
		int i = path.indexOf('?');
		if (i < 0) return map;
		for (String pair : path.substring(i + 1).split("&")) {
			int eq = pair.indexOf('=');
			if (eq <= 0) continue;
			map.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
					URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
		}
		return map;
	}

	static String form(Map<String, String> params) {
		StringBuilder sb = new StringBuilder();
		for (var e : params.entrySet()) {
			if (!sb.isEmpty()) sb.append('&');
			sb.append(URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)).append('=')
					.append(URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8));
		}
		return sb.toString();
	}

	private static String randomUrlSafe(int bytes) {
		byte[] b = new byte[bytes];
		RANDOM.nextBytes(b);
		return base64Url(b);
	}

	private static String base64Url(byte[] b) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
	}

	private static byte[] sha256(String s) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.US_ASCII));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private static String escape(String s) {
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
	}
}
