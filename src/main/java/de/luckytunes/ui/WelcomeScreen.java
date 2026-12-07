package de.luckytunes.ui;

import de.luckytunes.LuckyTunesClient;
import de.luckytunes.T;
import de.luckytunes.config.LuckyTunesConfig;
import de.luckytunes.media.WindowsMediaBridge;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Einmaliger Willkommensbildschirm beim ersten Start. */
public class WelcomeScreen extends Screen {
	private final Screen parent;
	private final List<FlatButton> buttons = new ArrayList<>();
	private FlatButton startBtn, advancedBtn, hudBtn;

	public WelcomeScreen(Screen parent) {
		super(Component.translatable("luckytunes.welcome.title"));
		this.parent = parent;
	}

	private int pw() { return Math.min(380, width - 16); }

	@Override
	protected void init() {
		LuckyTunesConfig.get().welcomeShown = true;
		LuckyTunesConfig.save();
		buttons.clear();
		startBtn = add(new FlatButton(T.tr("welcome.start"), FlatButton.Style.PRIMARY, this::onClose));
		advancedBtn = add(new FlatButton(T.tr("welcome.advanced"), FlatButton.Style.SECONDARY,
				() -> minecraft.gui.setScreen(new SettingsScreen(parent))));
		hudBtn = add(new FlatButton(T.tr("welcome.hud"), FlatButton.Style.GHOST,
				() -> minecraft.gui.setScreen(new HudEditorScreen(parent))));
	}

	private FlatButton add(FlatButton b) {
		buttons.add(b);
		return b;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		for (FlatButton b : buttons) b.render(g, font, mouseX, mouseY);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractBackground(g, mouseX, mouseY, delta);
		int w = pw(), x = (width - w) / 2;
		int textW = w - 32;
		boolean win = WindowsMediaBridge.SUPPORTED;
		String key = LuckyTunesClient.openMenuKey.getTranslatedKeyMessage().getString();

		List<String> paras = new ArrayList<>();
		paras.add(win ? T.tr("welcome.text.windows") : T.tr("welcome.text.other"));
		paras.add(T.tr("welcome.text.key", key));
		paras.add(T.tr("welcome.text.advanced"));
		paras.add(T.tr("welcome.text.privacy"));

		int textH = 0;
		for (String p : paras) textH += font.split(Component.literal(p), textW).size() * 10 + 6;
		int h = 40 + textH + 58;
		int y = Math.max(6, (height - h) / 2);

		Draw.roundedRect(g, x, y, w, h, 12, Theme.BACKGROUND);
		Draw.roundedRect(g, x + 16, y + 14, 12, 12, 6, Theme.ACCENT);
		g.text(font, "♪", x + 19, y + 16, 0xFF000000, false);
		g.text(font, T.tr("welcome.title"), x + 34, y + 16, Theme.TEXT, false);
		int cy = y + 38;
		int[] colors = {Theme.TEXT, Theme.ACCENT, Theme.TEXT_DIM, Theme.TEXT_MUTED};
		for (int i = 0; i < paras.size(); i++) {
			cy = Draw.paragraph(g, font, paras.get(i), x + 16, cy, textW, colors[i]) + 6;
		}
		cy += 4;
		int bw = (textW - 6) / 2;
		startBtn.at(x + 16, cy, bw, 20);
		advancedBtn.at(x + 16 + bw + 6, cy, bw, 20);
		hudBtn.at(x + w / 2 - 70, cy + 24, 140, 16);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == 0) {
			for (FlatButton b : buttons) {
				if (b.click(event.x(), event.y())) return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
