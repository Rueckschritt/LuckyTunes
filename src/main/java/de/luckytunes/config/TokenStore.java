package de.luckytunes.config;

import de.luckytunes.LuckyTunesClient;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Spotify-Tokens, getrennt von den Einstellungen in config/luckytunes-token.json,
 * damit man luckytunes.json gefahrlos teilen kann.
 */
public final class TokenStore {
	public String accessToken;
	public String refreshToken;
	/** Ablaufzeitpunkt des Access-Tokens (Epoch-Millisekunden). */
	public long expiresAt;
	/** Client ID, für die diese Tokens ausgestellt wurden. */
	public String clientId;

	public static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("luckytunes-token.json");
	}

	public static TokenStore load() {
		Path f = file();
		if (!Files.exists(f)) return null;
		try {
			TokenStore t = LuckyTunesConfig.gson().fromJson(Files.readString(f, StandardCharsets.UTF_8), TokenStore.class);
			return t != null && t.refreshToken != null ? t : null;
		} catch (Exception e) {
			LuckyTunesClient.LOG.warn("Token file unreadable, please log in again");
			return null;
		}
	}

	public synchronized void save() {
		LuckyTunesConfig.writeAtomic(file(), LuckyTunesConfig.gson().toJson(this));
	}

	public static void delete() {
		try {
			Files.deleteIfExists(file());
		} catch (Exception e) {
			LuckyTunesClient.LOG.warn("Could not delete token file ({})", e.getClass().getSimpleName());
		}
	}

	public boolean isExpiringSoon() {
		return accessToken == null || System.currentTimeMillis() > expiresAt - 60_000;
	}
}
