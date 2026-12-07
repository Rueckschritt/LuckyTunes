package de.luckytunes.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Flacher, abgerundeter Button im Spotify-Look (kein Vanilla-Widget, kein Mixin). */
public final class FlatButton {
	public enum Style { PRIMARY, SECONDARY, GHOST }

	public int x, y, w, h;
	public String label;
	public Runnable action;
	public Style style;
	public boolean visible = true;
	public boolean enabled = true;

	public FlatButton(String label, Style style, Runnable action) {
		this.label = label;
		this.style = style;
		this.action = action;
	}

	public FlatButton at(int x, int y, int w, int h) {
		this.x = x; this.y = y; this.w = w; this.h = h;
		return this;
	}

	public boolean hovered(double mx, double my) {
		return visible && Draw.inside(mx, my, x, y, w, h);
	}

	public void render(GuiGraphicsExtractor g, Font font, int mx, int my) {
		if (!visible) return;
		boolean hover = enabled && hovered(mx, my);
		int bg;
		int fg;
		switch (style) {
			case PRIMARY -> {
				bg = !enabled ? 0xFF2A5E3B : hover ? Theme.ACCENT_HOVER : Theme.ACCENT;
				fg = 0xFF000000;
			}
			case SECONDARY -> {
				bg = hover ? 0xFF3E3E3E : Theme.ELEVATED;
				fg = enabled ? Theme.TEXT : Theme.TEXT_MUTED;
			}
			default -> {
				bg = hover ? 0x33FFFFFF : 0x00000000;
				fg = hover ? Theme.TEXT : Theme.TEXT_DIM;
			}
		}
		if (hover) g.requestCursor(com.mojang.blaze3d.platform.cursor.CursorTypes.POINTING_HAND);
		if ((bg >>> 24) != 0) Draw.roundedRect(g, x, y, w, h, Math.min(h / 2, 10), bg);
		String text = Draw.ellipsize(font, label, w - 8);
		g.text(font, text, x + (w - font.width(text)) / 2, y + (h - 8) / 2, fg, false);
	}

	public boolean click(double mx, double my) {
		if (visible && enabled && hovered(mx, my)) {
			if (action != null) action.run();
			return true;
		}
		return false;
	}
}
