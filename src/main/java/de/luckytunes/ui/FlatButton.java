package de.luckytunes.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/**
 * Flacher, abgerundeter Button im Spotify-Look.
 * <p>
 * Ein echtes Vanilla-{@link Button}: wird mit {@code addRenderableWidget} registriert, Minecraft
 * (bzw. der Client) verteilt Klicks, Hover, Tastatur-Fokus und Narration selbst. Eigen ist nur
 * das Aussehen ({@link #extractContents}), es gibt keine eigene Klick-Erkennung.
 */
public class FlatButton extends Button {
	public enum Style {
		PRIMARY, SECONDARY, GHOST,
		/** Unsichtbar: das Aussehen zeichnet der Screen selbst (z. B. Play-Knopf, Seitenleisten-Einträge). */
		HITBOX
	}

	public String label;
	public Style style;
	/** Optional: Scrollen über dem Button an diesen Bereich weitergeben (z. B. "Mehr laden" in der Liste). */
	public InputArea scrollParent;
	private String shownLabel;

	public FlatButton(String label, Style style, Runnable action) {
		super(0, 0, 0, 0, Component.literal(label), b -> {
			if (action != null) action.run();
		}, DEFAULT_NARRATION);
		this.label = label;
		this.shownLabel = label;
		this.style = style;
	}

	/** Position und Größe für diesen Frame setzen (Layout passiert beim Zeichnen). */
	public FlatButton at(int x, int y, int w, int h) {
		setX(x);
		setY(y);
		setWidth(w);
		setHeight(h);
		return this;
	}

	@Override
	public void onPress(InputWithModifiers input) {
		InputDebug.pressed(this);
		super.onPress(input);
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		if (!label.equals(shownLabel)) {
			shownLabel = label;
			setMessage(Component.literal(label));
		}
		if (style == Style.HITBOX) return;
		Font font = Minecraft.getInstance().font;
		boolean hover = active && isHovered();
		int bg;
		int fg;
		switch (style) {
			case PRIMARY -> {
				bg = !active ? 0xFF2A5E3B : hover ? Theme.ACCENT_HOVER : Theme.ACCENT;
				fg = 0xFF000000;
			}
			case SECONDARY -> {
				bg = hover ? 0xFF3E3E3E : Theme.ELEVATED;
				fg = active ? Theme.TEXT : Theme.TEXT_MUTED;
			}
			default -> {
				bg = hover ? 0x33FFFFFF : 0x00000000;
				fg = hover ? Theme.TEXT : Theme.TEXT_DIM;
			}
		}
		int x = getX(), y = getY(), w = getWidth(), h = getHeight();
		if ((bg >>> 24) != 0) Draw.roundedRect(g, x, y, w, h, Math.min(h / 2, 10), bg);
		if (isFocused() && !hover) g.outline(x, y, w, h, 0x88FFFFFF); // Tastatur-Fokus sichtbar machen
		String text = Draw.ellipsize(font, label, w - 8);
		g.text(font, text, x + (w - font.width(text)) / 2, y + (h - 8) / 2, fg, false);
	}

	/** Wie bisher ohne Klick-Geräusch. */
	@Override
	public void playDownSound(SoundManager soundManager) {
	}

	/** Ein Klick nimmt einem Textfeld nicht den Fokus weg (wie bisher). */
	@Override
	public boolean shouldTakeFocusAfterInteraction() {
		return false;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		return scrollParent != null && scrollParent.visible && scrollParent.scroll(mx, my, sy);
	}
}
