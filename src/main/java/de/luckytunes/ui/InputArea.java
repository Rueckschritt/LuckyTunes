package de.luckytunes.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/**
 * Unsichtbares Vanilla-Widget für Bereiche, die keine einzelnen Buttons sind:
 * Listen (Playlists, Titel, Songtext-Zeilen), Schieberegler (Lautstärke, Fortschritt, HUD-Regler)
 * und die HUD-Vorschau zum Verschieben.
 * <p>
 * Minecraft stellt Klicks, Ziehen, Loslassen und Mausrad über den normalen Widget-Weg zu
 * (wie bei Vanilla-Listen und -Reglern); der Bereich sagt nur, welche Zeile bzw. welcher Wert
 * an der Mausposition liegt. Gezeichnet wird er nicht – das übernimmt der Screen.
 */
public final class InputArea extends AbstractWidget {
	public interface Handler {
		/** Linksklick im Bereich. {@code true} = verarbeitet (dann folgen Ziehen/Loslassen). */
		boolean click(double mx, double my, MouseButtonEvent event);

		default void drag(double mx, double my, MouseButtonEvent event) {
		}

		default void release(double mx, double my) {
		}

		default boolean scroll(double mx, double my, double amount) {
			return false;
		}
	}

	public final String name;
	private final Handler handler;
	private boolean pressed;

	public InputArea(String name, Handler handler) {
		super(0, 0, 0, 0, Component.literal(name));
		this.name = name;
		this.handler = handler;
		this.visible = false;
	}

	/** Position für diesen Frame setzen und aktivieren. */
	public InputArea at(int x, int y, int w, int h) {
		setX(x);
		setY(y);
		setWidth(Math.max(0, w));
		setHeight(Math.max(0, h));
		visible = w > 0 && h > 0;
		return this;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		// Linke Maustaste: 26.2 (GLFW) = 0, 26.3 (SDL3) = 1 → Konstante der jeweiligen Version verwenden
		if (!isMouseOver(event.x(), event.y()) || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		pressed = handler.click(event.x(), event.y(), event);
		InputDebug.area(this, event, pressed);
		return pressed;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (!pressed) return false;
		handler.drag(event.x(), event.y(), event);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (!pressed) return false;
		pressed = false;
		handler.release(event.x(), event.y());
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		return scroll(mx, my, sy);
	}

	boolean scroll(double mx, double my, double amount) {
		return handler.scroll(mx, my, amount);
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// unsichtbar – der Screen zeichnet den Inhalt
	}

	/** Nicht per Tab erreichbar (die Bereiche haben eigene Buttons bzw. Tasten). */
	@Override
	public ComponentPath nextFocusPath(FocusNavigationEvent event) {
		return null;
	}

	@Override
	public void playDownSound(SoundManager soundManager) {
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
	}
}
