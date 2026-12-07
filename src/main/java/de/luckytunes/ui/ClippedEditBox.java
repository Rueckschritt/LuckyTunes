package de.luckytunes.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/**
 * Vanilla-Textfeld in einem scrollbaren Bereich: bleibt per Tab erreichbar, auch wenn es gerade
 * aus dem Bild gescrollt ist, wird aber nur im Sichtfenster gezeichnet und angeklickt.
 */
public class ClippedEditBox extends EditBox {
	private int clipTop = Integer.MIN_VALUE, clipBottom = Integer.MAX_VALUE;

	public ClippedEditBox(Font font, int width, int height, Component message) {
		super(font, 0, 0, width, height, message);
	}

	/** Sichtfenster (Bildschirm-Y) für diesen Frame. */
	public void clip(int top, int bottom) {
		clipTop = top;
		clipBottom = bottom;
	}

	@Override
	public boolean isMouseOver(double mx, double my) {
		return my >= clipTop && my < clipBottom && super.isMouseOver(mx, my);
	}

	@Override
	public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		if (clipTop == Integer.MIN_VALUE) {
			super.extractWidgetRenderState(g, mouseX, mouseY, delta);
			return;
		}
		if (getBottom() <= clipTop || getY() >= clipBottom) return; // ganz außerhalb
		if (isHovered && (mouseY < clipTop || mouseY >= clipBottom)) isHovered = false;
		g.enableScissor(getX() - 2, clipTop, getRight() + 2, clipBottom);
		super.extractWidgetRenderState(g, mouseX, mouseY, delta);
		g.disableScissor();
	}
}
