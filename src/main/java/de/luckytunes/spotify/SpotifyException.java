package de.luckytunes.spotify;

import de.luckytunes.T;

/**
 * Fehler mit einem Übersetzungsschlüssel statt eines festen Textes. {@link #getMessage()}
 * liefert nur den Schlüssel – so landen nie Tokens oder Server-Antworten in Logs.
 */
public class SpotifyException extends RuntimeException {
	private final String key;
	private final transient Object[] args;

	public SpotifyException(String key, Object... args) {
		super(key, null, false, false);
		this.key = key;
		this.args = args;
	}

	public T.Msg msg() {
		return new T.Msg(key, args);
	}

	/** Refresh-Token ungültig → neu anmelden. */
	public static final class AuthExpired extends SpotifyException {
		public AuthExpired() { super("error.auth_expired"); }
	}

	/** HTTP 429 – Spotify bremst uns aus. */
	public static final class RateLimited extends SpotifyException {
		public final long retryAfterMs;
		public RateLimited(long retryAfterMs) {
			super("error.rate_limited", Math.max(1, retryAfterMs / 1000));
			this.retryAfterMs = retryAfterMs;
		}
	}

	/** HTTP 403 (z. B. kein Premium oder Nutzer nicht in der App freigeschaltet). */
	public static final class Forbidden extends SpotifyException {
		public Forbidden(String key) { super(key); }
	}

	/** Kein aktives Gerät (HTTP 404 NO_ACTIVE_DEVICE). */
	public static final class NoDevice extends SpotifyException {
		public NoDevice() { super("error.no_device"); }
	}

	/** HTTP 404 bei Ressourcen (z. B. Playlist nicht abrufbar). */
	public static final class NotFound extends SpotifyException {
		public NotFound() { super("error.not_found"); }
	}

	/** Verständliche Meldung zu einem beliebigen Fehler. */
	public static T.Msg describe(Throwable t) {
		t = unwrap(t);
		if (t instanceof SpotifyException se) return se.msg();
		if (t instanceof java.net.http.HttpTimeoutException) return new T.Msg("error.timeout");
		if (t instanceof java.net.ConnectException || t instanceof java.nio.channels.UnresolvedAddressException
				|| t instanceof java.net.UnknownHostException || t instanceof java.io.IOException) {
			return new T.Msg("error.offline");
		}
		return new T.Msg("error.unknown");
	}

	public static Throwable unwrap(Throwable t) {
		while ((t instanceof java.util.concurrent.CompletionException || t instanceof java.util.concurrent.ExecutionException)
				&& t.getCause() != null) t = t.getCause();
		return t;
	}
}
