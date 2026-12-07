package de.luckytunes.ui;

import de.luckytunes.T;
import de.luckytunes.config.LuckyTunesConfig;
import de.luckytunes.media.WindowsMediaBridge;
import de.luckytunes.spotify.SpotifyService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import de.luckytunes.compat.Platform;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * Einstellungen: HUD-Editor, Windows-Medienmodus (Standard) und der optionale
 * Erweiterte Modus (Spotify Web API mit eigener Client ID).
 */
public class SettingsScreen extends Screen {
	private static final String DASHBOARD = "https://developer.spotify.com/dashboard";

	private final Screen parent;
	private final List<FlatButton> buttons = new ArrayList<>();
	private ClippedEditBox clientIdBox;
	private ClippedEditBox portBox;
	private ScrollBar scrollBar;
	private int viewTop, viewBottom;
	private FlatButton hudBtn, dashBtn, copyBtn, saveLoginBtn, saveBtn, logoutBtn, backBtn, toggleBtn, privacyBtn;
	private InputArea scrollArea;
	private T.Msg info;
	private int infoColor = Theme.TEXT_DIM;
	private double scroll;
	private int contentHeight;

	public SettingsScreen(Screen parent) {
		super(Component.translatable("luckytunes.settings.title"));
		this.parent = parent;
	}

	private int panelW() { return Math.min(480, width - 16); }
	private int panelX() { return (width - panelW()) / 2; }
	private int panelY() { return 8; }
	private int panelH() { return height - 16; }

	@Override
	protected void init() {
		LuckyTunesConfig cfg = LuckyTunesConfig.get();
		buttons.clear();

		// Erstellen …
		clientIdBox = new ClippedEditBox(font, 200, 18, Component.translatable("luckytunes.settings.client_id"));
		clientIdBox.setMaxLength(64);
		clientIdBox.setHint(Component.translatable("luckytunes.settings.client_id.hint").withColor(Theme.TEXT_MUTED));
		clientIdBox.setValue(cfg.clientId);
		portBox = new ClippedEditBox(font, 60, 18, Component.translatable("luckytunes.settings.port"));
		portBox.setMaxLength(5);
		portBox.setValue(String.valueOf(cfg.redirectPort));

		// … und in der Reihenfolge hinzufügen, in der sie von oben nach unten im Bild stehen:
		// das ist die Tab-Reihenfolge, und der erste Fokus (bei Tastatur-Bedienung) ist kein Textfeld.
		hudBtn = add(new FlatButton(T.tr("settings.hud.button"), FlatButton.Style.PRIMARY,
				() -> minecraft.gui.setScreen(new HudEditorScreen(this))));
		// Ganze Zeile "Windows-Medienmodus verwenden" ist klickbar (Schalter wird vom Screen gezeichnet)
		toggleBtn = add(new FlatButton(T.tr("settings.windows.toggle"), FlatButton.Style.HITBOX, this::toggleWindowsMode));
		privacyBtn = add(new FlatButton(T.tr("settings.privacy.toggle"), FlatButton.Style.HITBOX, () -> {
			LuckyTunesConfig c = LuckyTunesConfig.get();
			c.privacyMode = !c.privacyMode;
			LuckyTunesConfig.save();
		}));
		logoutBtn = add(new FlatButton(T.tr("menu.logout"), FlatButton.Style.SECONDARY, () -> {
			SpotifyService.get().logout();
			setInfo(new T.Msg("settings.advanced.logged_out"), Theme.TEXT_DIM);
		}));
		dashBtn = add(new FlatButton(T.tr("settings.advanced.open_dashboard"), FlatButton.Style.SECONDARY,
				() -> Platform.openUri(URI.create(DASHBOARD))));
		copyBtn = add(new FlatButton(T.tr("settings.advanced.copy"), FlatButton.Style.SECONDARY, () -> {
			minecraft.keyboardHandler.setClipboard(currentRedirectUri());
			setInfo(new T.Msg("settings.advanced.copied"), Theme.ACCENT);
		}));
		addRenderableWidget(clientIdBox);
		addRenderableWidget(portBox);
		saveLoginBtn = add(new FlatButton(T.tr("settings.advanced.save_login"), FlatButton.Style.PRIMARY, this::saveAndLogin));
		saveBtn = add(new FlatButton(T.tr("settings.advanced.save"), FlatButton.Style.SECONDARY, () -> {
			if (save()) setInfo(new T.Msg("settings.advanced.saved"), Theme.ACCENT);
		}));
		backBtn = add(new FlatButton(T.tr("settings.back"), FlatButton.Style.GHOST, this::onClose));
		scrollBar = addRenderableWidget(new ScrollBar("settings", 20, 20, () -> scroll, v -> scroll = v));
		// Mausrad im Panel (zuletzt hinzugefügt → Buttons und Textfelder haben Vorrang)
		scrollArea = addRenderableWidget(new InputArea("settings", new InputArea.Handler() {
			@Override
			public boolean click(double mx, double my, MouseButtonEvent event) {
				return false;
			}

			@Override
			public boolean scroll(double mx, double my, double amount) {
				scrollBy(amount);
				return true;
			}
		}));
		for (FlatButton b : buttons) b.scrollParent = scrollArea;
	}

	private FlatButton add(FlatButton b) {
		buttons.add(b);
		return addRenderableWidget(b); // echtes Widget: Minecraft verteilt die Klicks
	}

	private void scrollBy(double amount) {
		scroll = Math.max(0, scroll - amount * 20);
	}

	private String currentRedirectUri() {
		return "http://127.0.0.1:" + portBox.getValue().trim() + "/callback";
	}

	private boolean save() {
		String id = clientIdBox.getValue().trim();
		int port;
		try {
			port = Integer.parseInt(portBox.getValue().trim());
		} catch (NumberFormatException e) {
			port = -1;
		}
		if (port < 1024 || port > 65535) {
			setInfo(new T.Msg("settings.advanced.error.port"), Theme.ERROR);
			return false;
		}
		if (!id.isEmpty() && !id.matches("[0-9a-fA-F]{32}")) {
			setInfo(new T.Msg("settings.advanced.error.client_id"), Theme.ERROR);
			return false;
		}
		LuckyTunesConfig cfg = LuckyTunesConfig.get();
		cfg.clientId = id;
		cfg.redirectPort = port;
		LuckyTunesConfig.save();
		SpotifyService.get().onConfigChanged();
		return true;
	}

	private void saveAndLogin() {
		if (!save()) return;
		if (!LuckyTunesConfig.get().hasClientId()) {
			setInfo(new T.Msg("settings.advanced.error.need_id"), Theme.ERROR);
			return;
		}
		SpotifyService.get().login();
		minecraft.gui.setScreen(new SpotifyScreen());
	}

	private void setInfo(T.Msg msg, int color) {
		info = msg;
		infoColor = color;
	}

	private void toggleWindowsMode() {
		if (!WindowsMediaBridge.SUPPORTED) return;
		LuckyTunesConfig cfg = LuckyTunesConfig.get();
		cfg.windowsMediaEnabled = !cfg.windowsMediaEnabled;
		LuckyTunesConfig.save();
	}

	// ------------------------------------------------------------------ Zeichnen

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractBackground(g, mouseX, mouseY, delta);
		LuckyTunesConfig cfg = LuckyTunesConfig.get();
		SpotifyService svc = SpotifyService.get();
		int x = panelX(), y = panelY(), w = panelW(), h = panelH();
		Draw.roundedRect(g, x, y, w, h, 10, Theme.BACKGROUND);
		for (FlatButton b : buttons) b.visible = false;
		scrollArea.at(x, y, w, h);

		int left = x + 16, textW = w - 32;
		int top = y + 4, bottom = y + h - 26;
		viewTop = top;
		viewBottom = bottom;
		g.enableScissor(x, top, x + w, bottom);
		int cy = y + 14 - (int) scroll;

		// Titel
		Draw.roundedRect(g, left, cy, 9, 9, 4, Theme.ACCENT);
		g.text(font, T.tr("settings.title"), left + 14, cy + 1, Theme.TEXT, false);
		cy += 20;

		// --- Bildschirm-Anzeigen
		cy = section(g, T.tr("settings.hud.title"), left, cy, textW);
		cy = Draw.paragraph(g, font, T.tr("settings.hud.text"), left, cy, textW, Theme.TEXT_DIM) + 4;
		show(hudBtn, left, cy, Math.min(240, textW), 20);
		cy += 32;

		// --- Windows-Medienmodus
		cy = section(g, T.tr("settings.windows.title"), left, cy, textW);
		boolean supported = WindowsMediaBridge.SUPPORTED;
		boolean on = supported && cfg.windowsMediaEnabled;
		g.text(font, T.tr("settings.windows.toggle"), left, cy + 2, supported ? Theme.TEXT : Theme.TEXT_MUTED, false);
		Draw.toggle(g, left + textW - 24, cy, on, supported);
		show(toggleBtn, left, cy - 2, textW, 16);
		toggleBtn.active = supported;
		cy += 18;
		if (supported) {
			cy = Draw.paragraph(g, font, T.tr("settings.windows.text"), left, cy, textW, Theme.TEXT_DIM);
			cy = Draw.paragraph(g, font, T.tr("settings.windows.helper"), left, cy + 2, textW, Theme.TEXT_MUTED);
		} else {
			cy = Draw.paragraph(g, font, T.tr("settings.windows.unsupported"), left, cy, textW, 0xFFE8A33D);
		}
		cy += 12;

		// --- Privatsphäre-Modus (Streamer-Modus)
		cy = section(g, T.tr("settings.privacy.title"), left, cy, textW);
		g.text(font, T.tr("settings.privacy.toggle"), left, cy + 2, Theme.TEXT, false);
		Draw.toggle(g, left + textW - 24, cy, cfg.privacyMode, true);
		show(privacyBtn, left, cy - 2, textW, 16);
		cy += 18;
		cy = Draw.paragraph(g, font, T.tr("settings.privacy.text"), left, cy, textW, Theme.TEXT_DIM);
		cy += 12;

		// --- Erweiterter Modus
		cy = section(g, T.tr("settings.advanced.title"), left, cy, textW);
		if (svc.isLoggedIn()) {
			String who = svc.userName() != null ? svc.userName() : "…";
			String status = Privacy.on() ? T.tr("settings.advanced.logged_in") : T.tr("settings.advanced.logged_in_as", who);
			g.text(font, Draw.ellipsize(font, status, textW - 90), left, cy, Theme.ACCENT, false);
			show(logoutBtn, left + textW - 80, cy - 4, 80, 16);
			cy += 18;
		}
		cy = Draw.paragraph(g, font, T.tr("settings.advanced.intro"), left, cy, textW, Theme.TEXT_DIM) + 4;
		cy = Draw.paragraph(g, font, T.tr("settings.advanced.requirements"), left, cy, textW, 0xFFE8C07D) + 6;

		for (int i = 1; i <= 6; i++) {
			String num = String.valueOf(i);
			Draw.roundedRect(g, left, cy - 2, 12, 12, 6, Theme.ACCENT);
			g.text(font, num, left + 6 - font.width(num) / 2, cy, 0xFF000000, false);
			int after = Draw.paragraph(g, font, T.tr("settings.advanced.step" + i), left + 18, cy, textW - 18, Theme.TEXT_DIM);
			if (i == 1) {
				show(dashBtn, left + 18, after + 2, Math.min(170, textW - 18), 16);
				after += 20;
			}
			if (i == 3) {
				String uri = currentRedirectUri();
				Draw.roundedRect(g, left + 18, after + 1, textW - 18 - 84, 16, 4, Theme.ELEVATED);
				g.text(font, Draw.ellipsize(font, uri, textW - 18 - 96), left + 24, after + 5, Theme.ACCENT, false);
				show(copyBtn, left + textW - 80, after + 1, 80, 16);
				after += 20;
			}
			cy = after + 5;
		}

		cy += 2;
		g.text(font, T.tr("settings.client_id"), left, cy, Theme.TEXT, false);
		cy += 11;
		clientIdBox.setPosition(left, cy);
		clientIdBox.setWidth(textW);
		cy += 24;
		int portLabelEnd = Draw.paragraph(g, font, T.tr("settings.port.label"), left, cy + 5, textW - 70, Theme.TEXT_DIM);
		portBox.setPosition(left + textW - 60, cy);
		cy = Math.max(cy + 24, portLabelEnd + 6);

		show(saveLoginBtn, left, cy, Math.min(230, textW - 110), 20);
		show(saveBtn, left + textW - 100, cy, 100, 20);
		cy += 26;
		if (info != null) cy = Draw.paragraph(g, font, info.text(), left, cy, textW, infoColor) + 4;
		cy += 6;
		g.disableScissor();

		contentHeight = cy + (int) scroll - (y + 14);
		int maxScroll = Math.max(0, contentHeight - (bottom - top) + 10);
		scroll = Math.max(0, Math.min(maxScroll, scroll));

		// Footer
		g.fill(x + 8, bottom, x + w - 8, bottom + 1, Theme.PANEL_HOVER);
		show(backBtn, left - 6, bottom + 5, 80, 16);
		scrollBar.update(x + w - 3, top, bottom - top, contentHeight + 10, bottom - top);

		// Elemente im scrollbaren Bereich nur im Sichtfenster zeichnen/anklicken, aber per Tab erreichbar lassen
		clientIdBox.clip(top, bottom);
		portBox.clip(top, bottom);
		for (FlatButton b : buttons) {
			if (b != backBtn) b.clip(top, bottom);
		}
	}

	private int section(GuiGraphicsExtractor g, String title, int left, int y, int w) {
		g.fill(left, y, left + w, y + 1, Theme.PANEL_HOVER);
		g.text(font, title, left, y + 6, Theme.TEXT, false);
		return y + 20;
	}

	private static void show(FlatButton b, int x, int y, int w, int h) {
		b.at(x, y, w, h);
		b.visible = true;
	}

	// ------------------------------------------------------------------ Eingabe

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (super.mouseScrolled(mx, my, sx, sy)) return true;
		scrollBy(sy); // z. B. über einem Textfeld
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// Pfeile, Bild auf/ab, Pos1/Ende scrollen – außer ein Textfeld hat den Fokus
		if (!(getFocused() instanceof EditBox e && e.isFocused()) && scrollBar.handleKey(event, true)) return true;
		return super.keyPressed(event);
	}

	/** Mit Tab (oder Klick) fokussierte Elemente ins Bild scrollen. */
	@Override
	public void setFocused(GuiEventListener listener) {
		super.setFocused(listener);
		if (listener instanceof AbstractWidget w && listener != backBtn && listener != scrollBar && listener != scrollArea) {
			scrollBar.ensureVisible(w.getY(), w.getBottom(), viewTop, viewBottom);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		boolean handled = super.mouseClicked(event, doubleClick);
		InputDebug.result(this, event, handled);
		return handled;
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
