package de.luckytunes.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Kleine Zeichen-Helfer (abgerundete Rechtecke etc.) – nur Vanilla-API, keine Mixins. */
public final class Draw {
	private Draw() {}

	/** Gefülltes Rechteck mit abgerundeten Ecken (Radius in GUI-Pixeln). */
	public static void roundedRect(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, int color) {
		if (w <= 0 || h <= 0) return;
		int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
		if (r == 0) {
			g.fill(x, y, x + w, y + h, color);
			return;
		}
		// Mittelteil
		g.fill(x, y + r, x + w, y + h - r, color);
		// Ober-/Unterkante zeilenweise mit Kreis-Einzug
		for (int i = 0; i < r; i++) {
			double dy = r - i - 0.5;
			int inset = (int) Math.round(r - Math.sqrt(r * r - dy * dy));
			g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
			g.fill(x + inset, y + h - i - 1, x + w - inset, y + h - i, color);
		}
	}

	public static boolean inside(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && my >= y && mx < x + w && my < y + h;
	}

	/** Schneidet Text mit "…" ab, wenn er breiter als maxWidth ist. */
	public static String ellipsize(net.minecraft.client.gui.Font font, String text, int maxWidth) {
		if (text == null) return "";
		if (font.width(text) <= maxWidth) return text;
		String dots = "…";
		int dw = font.width(dots);
		String cut = font.plainSubstrByWidth(text, Math.max(0, maxWidth - dw));
		return cut + dots;
	}

	/** Multipliziert den Alpha-Kanal einer ARGB-Farbe. */
	public static int withAlpha(int argb, float alpha) {
		int a = (int) (((argb >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, alpha)));
		return (a << 24) | (argb & 0x00FFFFFF);
	}

	/** Dreieck nach rechts (Play-Symbol). */
	public static void triangleRight(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		for (int i = 0; i < w; i++) {
			float inset = (h / 2f) * i / w;
			g.fill(x + i, y + Math.round(inset), x + i + 1, y + h - Math.round(inset), color);
		}
	}

	/** Dreieck nach links. */
	public static void triangleLeft(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		for (int i = 0; i < w; i++) {
			float inset = (h / 2f) * (w - 1 - i) / w;
			g.fill(x + i, y + Math.round(inset), x + i + 1, y + h - Math.round(inset), color);
		}
	}

	public static void playIcon(GuiGraphicsExtractor g, int cx, int cy, int size, int color) {
		triangleRight(g, cx - size / 2 + 1, cy - size / 2, size, size, color);
	}

	public static void pauseIcon(GuiGraphicsExtractor g, int cx, int cy, int size, int color) {
		int bw = Math.max(2, size / 3);
		g.fill(cx - bw - 1, cy - size / 2, cx - 1, cy + size / 2, color);
		g.fill(cx + 1, cy - size / 2, cx + bw + 1, cy + size / 2, color);
	}

	public static void nextIcon(GuiGraphicsExtractor g, int cx, int cy, int size, int color) {
		triangleRight(g, cx - size / 2, cy - size / 2, size - 2, size, color);
		g.fill(cx + size / 2 - 2, cy - size / 2, cx + size / 2, cy + size / 2, color);
	}

	public static void prevIcon(GuiGraphicsExtractor g, int cx, int cy, int size, int color) {
		g.fill(cx - size / 2, cy - size / 2, cx - size / 2 + 2, cy + size / 2, color);
		triangleLeft(g, cx - size / 2 + 2, cy - size / 2, size - 2, size, color);
	}

	/** Kleines Lautsprecher-Symbol. */
	public static void speakerIcon(GuiGraphicsExtractor g, int x, int y, int color, int level) {
		g.fill(x, y + 3, x + 3, y + 7, color);
		triangleLeft(g, x + 2, y, 4, 10, color);
		if (level > 0) g.fill(x + 7, y + 4, x + 8, y + 6, color);
		if (level > 33) g.fill(x + 9, y + 3, x + 10, y + 7, color);
		if (level > 66) g.fill(x + 11, y + 2, x + 12, y + 8, color);
	}

	/** Zeichnet eine Textur skaliert in das Rechteck. */
	public static void texture(GuiGraphicsExtractor g, net.minecraft.resources.Identifier id, int x, int y, int w, int h) {
		g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, w, h, w, h);
	}

	/** Cover oder (falls noch nicht geladen) ein Platzhalter mit Notensymbol. */
	public static void cover(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, net.minecraft.resources.Identifier id,
							 int x, int y, int size, int bgBehind) {
		if (id != null) {
			texture(g, id, x, y, size, size);
			// Ecken leicht abrunden
			if (size >= 24 && (bgBehind >>> 24) != 0) {
				g.fill(x, y, x + 1, y + 1, bgBehind);
				g.fill(x + size - 1, y, x + size, y + 1, bgBehind);
				g.fill(x, y + size - 1, x + 1, y + size, bgBehind);
				g.fill(x + size - 1, y + size - 1, x + size, y + size, bgBehind);
			}
		} else {
			roundedRect(g, x, y, size, size, Math.min(4, size / 6), Theme.ELEVATED);
			String note = "♪";
			g.text(font, note, x + (size - font.width(note)) / 2, y + (size - 8) / 2, Theme.TEXT_MUTED, false);
		}
	}

	/** Kippschalter im Spotify-Stil (24×12). */
	public static void toggle(GuiGraphicsExtractor g, int x, int y, boolean on, boolean enabled) {
		int track = !enabled ? 0xFF3A3A3A : on ? Theme.ACCENT : 0xFF535353;
		roundedRect(g, x, y, 24, 12, 6, track);
		roundedRect(g, on ? x + 13 : x + 1, y + 1, 10, 10, 5, enabled ? Theme.TEXT : 0xFF8A8A8A);
	}

	/** Umgebrochener Absatz; gibt die y-Position nach dem Text zurück. */
	public static int paragraph(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, String text, int x, int y, int w, int color) {
		for (net.minecraft.util.FormattedCharSequence line : font.split(net.minecraft.network.chat.Component.literal(text), w)) {
			g.text(font, line, x, y, color, false);
			y += 10;
		}
		return y;
	}
}
