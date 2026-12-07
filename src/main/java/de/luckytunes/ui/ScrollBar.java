package de.luckytunes.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

/**
 * Sichtbare Scrollleiste als Vanilla-Widget: Griff ziehen, Klick auf die Leiste ober-/unterhalb
 * des Griffs blättert eine Seite, Mausrad über der Leiste scrollt. Dazu Tastatur-Scrollen
 * ({@link #handleKey}) und "ins Bild scrollen" ({@link #ensureVisible}).
 * <p>
 * Der Scrollwert selbst gehört dem Screen (Getter/Setter); der Screen meldet in jedem Frame
 * Position, Inhaltshöhe und sichtbare Höhe über {@link #update}.
 */
public final class ScrollBar extends AbstractWidget {
	private static final int WIDTH = 8;

	public final String name;
	private final int lineStep;
	private final int wheelStep;
	private final DoubleSupplier getter;
	private final DoubleConsumer setter;
	private int contentH, viewH;
	private double max;
	private boolean dragging;
	private double grab;

	/**
	 * @param lineStep  Pixel pro Pfeiltaste
	 * @param wheelStep Pixel pro Mausrad-Raste
	 */
	public ScrollBar(String name, int lineStep, int wheelStep, DoubleSupplier getter, DoubleConsumer setter) {
		super(0, 0, WIDTH, 0, Component.literal(name));
		this.name = name;
		this.lineStep = lineStep;
		this.wheelStep = wheelStep;
		this.getter = getter;
		this.setter = setter;
		this.visible = false;
	}

	/**
	 * Lage für diesen Frame. {@code right} = rechte Kante des scrollbaren Bereichs.
	 * Sichtbar nur, wenn es etwas zu scrollen gibt.
	 */
	public void update(int right, int top, int height, int contentH, int viewH) {
		setX(right - WIDTH);
		setY(top);
		setWidth(WIDTH);
		setHeight(Math.max(0, height));
		this.contentH = contentH;
		this.viewH = viewH;
		this.max = Math.max(0, contentH - viewH);
		visible = max > 0 && height > 12;
		if (!visible) dragging = false;
	}

	public void hide() {
		// Wird von den Screens zu Beginn jedes Frames aufgerufen und danach per update() neu gesetzt –
		// ein laufendes Ziehen deshalb hier nicht abbrechen.
		visible = false;
		max = 0;
	}

	public double max() {
		return max;
	}

	public double value() {
		return getter.getAsDouble();
	}

	public void setValue(double v) {
		setter.accept(Math.max(0, Math.min(max, v)));
	}

	public void scrollBy(double delta) {
		setValue(value() + delta);
	}

	private int page() {
		return Math.max(lineStep, viewH - lineStep);
	}

	private int thumbH() {
		int h = getHeight();
		if (contentH <= 0) return h;
		return Math.max(12, Math.min(h, (int) ((long) h * viewH / contentH)));
	}

	private int thumbY() {
		int track = getHeight() - thumbH();
		return getY() + (max <= 0 ? 0 : (int) Math.round(track * (Math.max(0, Math.min(max, value())) / max)));
	}

	// ------------------------------------------------------------------ Tastatur

	/**
	 * Pfeiltasten (wenn {@code arrows}), Bild auf/ab, Pos1/Ende. Gibt nur dann {@code true} zurück,
	 * wenn die Leiste etwas zu scrollen hat – sonst bleibt die Taste für Minecraft (z. B. Fokus-Navigation).
	 */
	public boolean handleKey(KeyEvent event, boolean arrows) {
		if (!visible) return false;
		if (arrows && event.isUp()) { scrollBy(-lineStep); return true; }
		if (arrows && event.isDown()) { scrollBy(lineStep); return true; }
		int key = event.key();
		if (key == InputConstants.KEY_PAGEUP) { scrollBy(-page()); return true; }
		if (key == InputConstants.KEY_PAGEDOWN) { scrollBy(page()); return true; }
		if (key == InputConstants.KEY_HOME) { setValue(0); return true; }
		if (key == InputConstants.KEY_END) { setValue(max); return true; }
		return false;
	}

	/** Scrollt so, dass der Bereich {@code top..bottom} (Bildschirm-Koordinaten dieses Frames) im Sichtfenster liegt. */
	public void ensureVisible(int top, int bottom, int viewTop, int viewBottom) {
		if (max <= 0) return;
		if (top < viewTop) scrollBy(top - viewTop - 4);
		else if (bottom > viewBottom) scrollBy(bottom - viewBottom + 4);
	}

	// ------------------------------------------------------------------ Maus (über Minecrafts Widget-Verteilung)

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (!isMouseOver(event.x(), event.y()) || !isValidClickButton(event.buttonInfo())) return false;
		int ty = thumbY(), th = thumbH();
		double my = event.y();
		if (my >= ty && my < ty + th) {
			dragging = true;
			grab = my - ty;
		} else {
			scrollBy(my < ty ? -page() : page()); // eine Seite weiter
		}
		InputDebug.scrollBar(this, event);
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (!dragging) return false;
		int track = getHeight() - thumbH();
		if (track > 0) setValue((event.y() - grab - getY()) / track * max);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		boolean was = dragging;
		dragging = false;
		return was;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (!visible) return false;
		scrollBy(-sy * wheelStep);
		return true;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		int x = getX(), y = getY(), h = getHeight();
		boolean active = dragging || isHovered();
		Draw.roundedRect(g, x + 3, y, 2, h, 1, active ? 0x33FFFFFF : 0x1AFFFFFF);
		int ty = thumbY(), th = thumbH();
		if (active) {
			Draw.roundedRect(g, x + 2, ty, 4, th, 2, dragging ? 0xDDFFFFFF : 0xAAFFFFFF);
			g.requestCursor(CursorTypes.POINTING_HAND);
		} else {
			Draw.roundedRect(g, x + 3, ty, 2, th, 1, 0x77FFFFFF);
		}
	}

	/** Nicht per Tab erreichbar – dafür gibt es die Tasten. */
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
