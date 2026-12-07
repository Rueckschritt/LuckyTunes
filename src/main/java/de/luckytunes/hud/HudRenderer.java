package de.luckytunes.hud;

import de.luckytunes.config.LuckyTunesConfig;
import de.luckytunes.config.LuckyTunesConfig.LyricsHud;
import de.luckytunes.config.LuckyTunesConfig.SongHud;
import de.luckytunes.lyrics.Lyrics;
import de.luckytunes.lyrics.LyricsService;
import de.luckytunes.spotify.PlaybackState;
import de.luckytunes.spotify.SpotifyService;
import de.luckytunes.ui.CoverCache;
import de.luckytunes.ui.Draw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2fStack;

import java.util.List;

/**
 * Zeichnet Song-Anzeiger und Lyrics auf den Bildschirm. Wird über die Fabric-HUD-API
 * eingehängt (kein Mixin). Die Methoden werden auch vom HUD-Editor für die Vorschau genutzt.
 */
public final class HudRenderer {
	public static final int SONG_W = 170;
	public static final int LYRICS_W = 300;

	/** Im HUD-Editor wird das normale HUD ausgeblendet (der Editor zeichnet selbst). */
	public static volatile boolean suppressed;

	private HudRenderer() {}

	private static boolean renderFailed;

	public static void render(GuiGraphicsExtractor g) {
		if (suppressed) return;
		try {
			renderUnsafe(g);
		} catch (RuntimeException e) {
			// Ein Fehler im HUD darf das Spiel nie abstürzen lassen – einmal melden, dann still bleiben
			if (!renderFailed) {
				renderFailed = true;
				de.luckytunes.LuckyTunesClient.LOG.warn("LuckyTunes HUD error ({})", e.getClass().getSimpleName());
			}
		}
	}

	private static void renderUnsafe(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		LuckyTunesConfig cfg = LuckyTunesConfig.get();
		PlaybackState p = SpotifyService.get().playback();
		if (p == null) return;
		int sw = g.guiWidth(), sh = g.guiHeight();

		if (cfg.songHud.enabled) {
			int[] pos = position(cfg.songHud, songHeight(cfg.songHud), SONG_W, sw, sh);
			drawSong(g, mc.font, cfg.songHud, pos[0], pos[1], p);
		}
		if (cfg.lyricsHud.enabled) {
			LyricsService ls = LyricsService.get();
			Lyrics l = ls.lyrics();
			if (ls.state() == LyricsService.State.READY && l != null && l.synced() && !l.lines().isEmpty()) {
				int idx = ls.currentIndex(p.positionMs());
				int[] pos = position(cfg.lyricsHud, lyricsHeight(cfg.lyricsHud), LYRICS_W, sw, sh);
				drawLyrics(g, mc.font, cfg.lyricsHud, pos[0], pos[1],
						l.textAt(idx - 1), l.textAt(idx), l.textAt(idx + 1), idx < 0, ls.lineTransition());
			}
		}
	}

	/** Bildschirmposition (links oben, in GUI-Pixeln) eines Elements. */
	public static int[] position(LuckyTunesConfig.HudElementConfig c, int h, int w, int sw, int sh) {
		float sw2 = w * c.scale, sh2 = h * c.scale;
		return new int[]{Math.round(c.x * Math.max(0, sw - sw2)), Math.round(c.y * Math.max(0, sh - sh2))};
	}

	// ------------------------------------------------------------------ Song-Anzeiger

	public static int songHeight(SongHud c) {
		return c.showCover ? 44 : (c.showProgress ? 34 : 28);
	}

	public static void drawSong(GuiGraphicsExtractor g, Font font, SongHud c, int x, int y, PlaybackState p) {
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(c.scale, c.scale);

		int w = SONG_W, h = songHeight(c);
		int bg = argb(LuckyTunesConfig.parseColor(c.backgroundColor, 0x121212), c.opacity);
		int text = argb(LuckyTunesConfig.parseColor(c.textColor, 0xFFFFFF), 1f);
		int accent = argb(LuckyTunesConfig.parseColor(c.accentColor, 0x1DB954), 1f);
		int dim = mix(text, bg | 0xFF000000, 0.35f);
		if ((bg >>> 24) > 0) Draw.roundedRect(g, 0, 0, w, h, 8, bg);

		int tx = 6;
		if (c.showCover) {
			Draw.cover(g, font, CoverCache.coverFor(p, 128), 4, 4, 36, 0);
			tx = 46;
		}
		int tw = w - tx - 6;
		int ty = c.showCover ? 7 : 5;
		// kleiner Equalizer-Indikator, wenn läuft
		if (p.playing()) {
			long t = System.currentTimeMillis();
			for (int i = 0; i < 3; i++) {
				int bh = 2 + (int) (3 * (1 + Math.sin(t / 140.0 + i * 1.9)));
				g.fill(w - 12 + i * 3, ty + 8 - bh, w - 10 + i * 3, ty + 8, accent);
			}
			tw -= 12;
		}
		g.text(font, Draw.ellipsize(font, p.title(), tw), tx, ty, text, false);
		g.text(font, Draw.ellipsize(font, p.artists(), w - tx - 6), tx, ty + 11, dim, false);
		if (c.showProgress && p.durationMs() > 0) {
			int by = h - 8;
			int bw = w - tx - 6;
			Draw.roundedRect(g, tx, by, bw, 3, 1, argb(0x4D4D4D, 0.9f));
			Draw.roundedRect(g, tx, by, Math.max(3, (int) (bw * p.progressFraction())), 3, 1, accent);
		}
		pose.popMatrix();
	}

	// ------------------------------------------------------------------ Lyrics

	public static int lyricsHeight(LyricsHud c) {
		return c.lines == 1 ? 30 : 54;
	}

	public static void drawLyrics(GuiGraphicsExtractor g, Font font, LyricsHud c, int x, int y,
								  String prev, String cur, String next, boolean beforeStart, float transition) {
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(c.scale, c.scale);

		int w = LYRICS_W, h = lyricsHeight(c);
		int bgRgb = LuckyTunesConfig.parseColor(c.backgroundColor, 0);
		int text = LuckyTunesConfig.parseColor(c.textColor, 0xD0D0D0);
		int hl = LuckyTunesConfig.parseColor(c.highlightColor, 0x1DB954);
		float ease = 1f - (1f - transition) * (1f - transition);

		if (beforeStart) {
			cur = "♪";
			next = next.isEmpty() ? "" : next;
		}
		if (cur.isEmpty()) cur = "♪";

		// aktuelle Zeile (max. 2 Zeilen umbrechen)
		List<FormattedCharSequence> rows = font.split(Component.literal(cur), w - 16);
		if (rows.size() > 2) rows = rows.subList(0, 2);
		int curH = rows.size() * 10;
		int cy = c.lines == 1 ? (h - curH) / 2 : 16 + (22 - curH) / 2;
		int slide = Math.round((1f - ease) * 5);

		if (c.lines == 3) {
			pill(g, font, prev, w / 2, 3, 0.8f, argb(text, 0.55f), argb(bgRgb, c.opacity * 0.7f), w - 30);
			pill(g, font, next, w / 2, h - 12, 0.8f, argb(text, 0.55f + 0.25f * (1 - ease)), argb(bgRgb, c.opacity * 0.7f), w - 30);
		}
		int maxRow = 0;
		for (FormattedCharSequence r : rows) maxRow = Math.max(maxRow, font.width(r));
		int bg = argb(bgRgb, c.opacity);
		if ((bg >>> 24) > 0) Draw.roundedRect(g, (w - maxRow) / 2 - 6, cy - 4 + slide, maxRow + 12, curH + 6, 5, bg);
		int color = argb(mix(hl | 0xFF000000, text | 0xFF000000, 1f - ease), 0.6f + 0.4f * ease);
		int ry = cy + slide;
		for (FormattedCharSequence r : rows) {
			g.text(font, r, (w - font.width(r)) / 2, ry, color, true);
			ry += 10;
		}
		pose.popMatrix();
	}

	private static void pill(GuiGraphicsExtractor g, Font font, String s, int cx, int y, float scale, int color, int bg, int maxW) {
		if (s == null || s.isEmpty()) return;
		String t = Draw.ellipsize(font, s, (int) (maxW / scale));
		Matrix3x2fStack pose = g.pose();
		pose.pushMatrix();
		pose.translate(cx, y);
		pose.scale(scale, scale);
		int tw = font.width(t);
		if ((bg >>> 24) > 0) Draw.roundedRect(g, -tw / 2 - 5, -3, tw + 10, 13, 4, bg);
		g.text(font, t, -tw / 2, 0, color, false);
		pose.popMatrix();
	}

	// ------------------------------------------------------------------ Farben

	public static int argb(int rgb, float alpha) {
		int a = Math.round(Math.max(0, Math.min(1, alpha)) * 255);
		return (a << 24) | (rgb & 0xFFFFFF);
	}

	/** Mischt zwei ARGB-Farben (t=0 → a, t=1 → b). */
	public static int mix(int a, int b, float t) {
		int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF, aa = (a >>> 24);
		int br = (b >> 16) & 0xFF, bgc = (b >> 8) & 0xFF, bb = b & 0xFF, ba = (b >>> 24);
		return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
				| ((int) (ag + (bgc - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
	}
}
