package de.luckytunes.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import de.luckytunes.config.LuckyTunesConfig;
import de.luckytunes.ui.ClippedEditBox;
import de.luckytunes.ui.FlatButton;
import de.luckytunes.ui.ScrollBar;
import de.luckytunes.ui.HudEditorScreen;
import de.luckytunes.ui.SettingsScreen;
import de.luckytunes.ui.SpotifyScreen;
import de.luckytunes.ui.WelcomeScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.language.I18n;

import java.util.function.Supplier;

/**
 * Öffnet alle LuckyTunes-Bildschirme in verschiedenen GUI-Skalierungen und Fenstergrößen,
 * im Hauptmenü, in einer Einzelspieler-Welt und auf einem Server. Ein Absturz oder eine
 * Exception lässt den Test fehlschlagen; die Screenshots liegen danach im Ordner
 * build/run/clientGameTest/screenshots zur Sichtkontrolle.
 */
public class LuckyTunesClientGameTest implements FabricClientGameTest {
	private static final int[][] WINDOWS = {{854, 480}, {1280, 720}, {1920, 1080}};
	private static final int[] SCALES = {1, 2, 3, 4, 0}; // 0 = Auto

	@Override
	public void runTest(ClientGameTestContext ctx) {
		// Beim allerersten Start ersetzt der Willkommensbildschirm automatisch den Titelbildschirm
		ctx.waitFor(mc -> mc.gui.screen() instanceof WelcomeScreen, 1200);
		ctx.waitTicks(10);
		ctx.takeScreenshot("luckytunes-welcome-auto");
		ctx.setScreen(TitleScreen::new);
		ctx.waitTicks(10);
		ctx.takeScreenshot("luckytunes-title");

		// --- Echte Mausklicks (über Minecrafts normalen Eingabeweg) in mehreren GUI-Skalierungen
		ctx.runOnClient(mc -> LuckyTunesConfig.get().debugInput = true);
		ctx.getInput().resizeWindow(1280, 720);
		for (int scale : new int[]{2, 3, 1}) {
			setScale(ctx, scale);
			clickTests(ctx);
		}
		// --- Privatsphäre-Modus
		privacyTests(ctx);

		// --- Scrollen (Tasten, Scrollleiste, Tab) – auch im kleinen Fenster
		ctx.getInput().resizeWindow(854, 480);
		setScale(ctx, 4);
		scrollTests(ctx);
		ctx.getInput().resizeWindow(1280, 720);
		setScale(ctx, 3);
		scrollTests(ctx);
		ctx.runOnClient(mc -> LuckyTunesConfig.get().debugInput = false);

		// --- Hauptmenü: alle Bildschirme in allen Größen
		for (int[] win : WINDOWS) {
			ctx.getInput().resizeWindow(win[0], win[1]);
			for (int scale : SCALES) {
				setScale(ctx, scale);
				String tag = win[0] + "x" + win[1] + "-gui" + (scale == 0 ? "auto" : scale);
				shot(ctx, () -> new SpotifyScreen(), "menu-" + tag);
				shot(ctx, () -> new SettingsScreen(null), "settings-" + tag);
				shot(ctx, () -> new HudEditorScreen(null), "hudeditor-" + tag);
				shot(ctx, () -> new WelcomeScreen(null), "welcome-" + tag);
			}
		}

		// --- Deutsch
		ctx.getInput().resizeWindow(1280, 720);
		setScale(ctx, 2);
		setLanguage(ctx, "de_de");
		shot(ctx, () -> new SpotifyScreen(), "de-menu");
		shot(ctx, () -> new SettingsScreen(null), "de-settings");
		shot(ctx, () -> new HudEditorScreen(null), "de-hudeditor");
		shot(ctx, () -> new WelcomeScreen(null), "de-welcome");
		setLanguage(ctx, "en_us");
		ctx.setScreen(() -> null);

		// --- Einzelspieler-Welt: HUD + Menü im Spiel
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getServer().runCommand("time set day");
			ctx.waitTicks(60);
			ctx.takeScreenshot("luckytunes-world-hud");
			shot(ctx, () -> new SpotifyScreen(), "world-menu");
			shot(ctx, () -> new HudEditorScreen(null), "world-hudeditor");
			// Taste M im Spiel
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.getInput().pressKey(de.luckytunes.LuckyTunesClient.openMenuKey);
			ctx.waitFor(mc -> mc.gui.screen() instanceof SpotifyScreen, 100);
			ctx.takeScreenshot("luckytunes-world-key-m");
			ctx.setScreen(() -> null);
		}

		// --- Dedizierter Server
		try (TestDedicatedServerContext server = ctx.worldBuilder().createServer()) {
			TestDedicatedServerConnection connection = server.connect();
			try {
				ctx.waitTicks(60);
				ctx.takeScreenshot("luckytunes-server-hud");
				shot(ctx, () -> new SpotifyScreen(), "server-menu");
				ctx.setScreen(() -> null);
			} finally {
				connection.close();
			}
		}
	}

	/** Klickt Buttons wie ein Spieler und prüft, dass sie reagieren. */
	private static void clickTests(ClientGameTestContext ctx) {
		// Willkommensbildschirm: "Los geht's" schließt ihn
		ctx.setScreen(() -> new WelcomeScreen(new TitleScreen()));
		ctx.waitTicks(5);
		clickButton(ctx, "luckytunes.welcome.start");
		ctx.waitFor(mc -> mc.gui.screen() instanceof TitleScreen, 40);

		// Willkommen → "HUD anpassen" → "Fertig"
		ctx.setScreen(() -> new WelcomeScreen(new TitleScreen()));
		ctx.waitTicks(5);
		clickButton(ctx, "luckytunes.welcome.hud");
		ctx.waitFor(mc -> mc.gui.screen() instanceof HudEditorScreen, 40);
		ctx.waitTicks(3);

		// HUD-Editor: Song-Anzeige mit der Maus verschieben (Ziehen über das Vorschau-Widget)
		float before = ctx.computeOnClient(mc -> LuckyTunesConfig.get().songHud.x);
		double[] song = ctx.computeOnClient(mc -> {
			LuckyTunesConfig.SongHud c = LuckyTunesConfig.get().songHud;
			int[] p = de.luckytunes.hud.HudRenderer.position(c, de.luckytunes.hud.HudRenderer.songHeight(c),
					de.luckytunes.hud.HudRenderer.SONG_W, mc.gui.screen().width, mc.gui.screen().height);
			double sc = mc.getWindow().getGuiScale();
			return new double[]{(p[0] + 20) * sc, (p[1] + 10) * sc};
		});
		ctx.getInput().setCursorPos(song[0], song[1]);
		ctx.waitTick();
		ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTick();
		for (int i = 1; i <= 10; i++) {
			ctx.getInput().setCursorPos(song[0] + i * 25, song[1] + i * 10);
			ctx.waitTick();
		}
		ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTick();
		float after = ctx.computeOnClient(mc -> LuckyTunesConfig.get().songHud.x);
		if (Math.abs(after - before) < 0.01f) throw new AssertionError("HUD element did not move by dragging (" + before + " -> " + after + ")");
		clickButton(ctx, "luckytunes.menu.cancel"); // Änderung verwerfen
		ctx.waitFor(mc -> mc.gui.screen() instanceof TitleScreen, 40);
		float restored = ctx.computeOnClient(mc -> LuckyTunesConfig.get().songHud.x);
		if (Math.abs(restored - before) > 0.0001f) throw new AssertionError("Cancel did not restore the HUD position");

		// Einstellungen: Schalter "Windows-Medienmodus" umschalten und zurück, dann "Zurück"
		ctx.setScreen(() -> new SettingsScreen(new TitleScreen()));
		ctx.waitTicks(5);
		if (de.luckytunes.media.WindowsMediaBridge.SUPPORTED) {
			boolean on = ctx.computeOnClient(mc -> LuckyTunesConfig.get().windowsMediaEnabled);
			clickButton(ctx, "luckytunes.settings.windows.toggle");
			if (ctx.computeOnClient(mc -> LuckyTunesConfig.get().windowsMediaEnabled) == on) throw new AssertionError("Windows mode toggle did not react");
			clickButton(ctx, "luckytunes.settings.windows.toggle");
			if (ctx.computeOnClient(mc -> LuckyTunesConfig.get().windowsMediaEnabled) != on) throw new AssertionError("Windows mode toggle did not switch back");
		}
		clickButton(ctx, "luckytunes.settings.back");
		ctx.waitFor(mc -> mc.gui.screen() instanceof TitleScreen, 40);

		// Musik-Menü: Kopfzeile "Einstellungen" öffnet die Einstellungen
		ctx.setScreen(SpotifyScreen::new);
		ctx.waitTicks(5);
		clickButton(ctx, "luckytunes.menu.settings");
		ctx.waitFor(mc -> mc.gui.screen() instanceof SettingsScreen, 40);
		ctx.setScreen(() -> null);
		ctx.waitTicks(2);
	}

	/** Schalter in den Einstellungen und was im Privatsphäre-Modus angezeigt wird. */
	private static void privacyTests(ClientGameTestContext ctx) {
		check(!ctx.computeOnClient(mc -> LuckyTunesConfig.get().privacyMode), "privacy mode must be off by default");
		ctx.setScreen(() -> new SettingsScreen(new TitleScreen()));
		ctx.waitTicks(5);
		// Schalter ggf. ins Bild holen (Tab) und anklicken
		String label = ctx.computeOnClient(mc -> I18n.get("luckytunes.settings.privacy.toggle"));
		tabUntil(ctx, mc -> mc.gui.screen().getFocused() instanceof FlatButton b && b.label.equals(label), "privacy toggle");
		clickButton(ctx, "luckytunes.settings.privacy.toggle");
		check(ctx.computeOnClient(mc -> LuckyTunesConfig.get().privacyMode), "privacy toggle did not switch on");
		ctx.takeScreenshot("luckytunes-privacy-settings");

		ctx.runOnClient(mc -> {
			var list = java.util.List.of(
					new de.luckytunes.spotify.PlaylistItem("a", "spotify:playlist:a", "My secret mix", "SecretUser", "https://i.scdn.co/x", 3),
					new de.luckytunes.spotify.PlaylistItem("b", "spotify:playlist:b", "Diary songs", "SecretUser", "https://i.scdn.co/y", 5));
			var playback = new de.luckytunes.spotify.PlaybackState("t", "", "Song", "Artist", "", null, 1000, 0, true,
					System.nanoTime(), "Living Room PC", 50, true, false, "off", de.luckytunes.spotify.PlaybackState.Source.SPOTIFY_API);
			String connected = I18n.get("luckytunes.menu.status.connected");
			// an
			check(de.luckytunes.ui.Privacy.accountName("SecretUser").equals(connected), "account name visible in privacy mode");
			check(de.luckytunes.ui.Privacy.playlistName(list.get(1), list).equals(I18n.get("luckytunes.menu.playlist.numbered", 2)), "playlist name visible in privacy mode");
			check(de.luckytunes.ui.Privacy.playlistImage(list.get(0)) == null, "playlist cover visible in privacy mode");
			check(de.luckytunes.ui.Privacy.playlistOwner(list.get(0)).isEmpty(), "playlist owner visible in privacy mode");
			check(de.luckytunes.ui.Privacy.deviceLine(playback, true).isEmpty(), "device name visible in privacy mode");
			// aus
			LuckyTunesConfig.get().privacyMode = false;
			check(de.luckytunes.ui.Privacy.accountName("SecretUser").equals("SecretUser"), "account name missing without privacy mode");
			check(de.luckytunes.ui.Privacy.playlistName(list.get(1), list).equals("Diary songs"), "playlist name missing without privacy mode");
			check(de.luckytunes.ui.Privacy.deviceLine(playback, true).contains("Living Room PC"), "device name missing without privacy mode");
			LuckyTunesConfig.get().privacyMode = true;
		});

		clickButton(ctx, "luckytunes.settings.privacy.toggle");
		check(!ctx.computeOnClient(mc -> LuckyTunesConfig.get().privacyMode), "privacy toggle did not switch off");
		ctx.setScreen(() -> null);
		ctx.waitTicks(2);
	}

	/** Scrollen in Einstellungen und HUD-Editor-Panel per Tastatur, Scrollleiste, Mausrad und Tab. */
	private static void scrollTests(ClientGameTestContext ctx) {
		// Einstellungen (inkl. Einrichtung Erweiterter Modus)
		ctx.setScreen(() -> new SettingsScreen(new TitleScreen()));
		ctx.waitTicks(5);
		String bar = "settings";
		check(ctx.computeOnClient(mc -> scrollBar(mc, bar).visible), "settings scrollbar not visible");
		double max = ctx.computeOnClient(mc -> scrollBar(mc, bar).max());
		key(ctx, InputConstants.KEY_END);
		expect(ctx, bar, max, "End");
		key(ctx, InputConstants.KEY_HOME);
		expect(ctx, bar, 0, "Home");
		key(ctx, InputConstants.KEY_DOWN);
		expect(ctx, bar, Math.min(max, 20), "Arrow down");
		key(ctx, InputConstants.KEY_UP);
		expect(ctx, bar, 0, "Arrow up");
		key(ctx, InputConstants.KEY_PAGEDOWN);
		check(value(ctx, bar) > 20, "Page down did not scroll a page");
		key(ctx, InputConstants.KEY_PAGEUP);
		expect(ctx, bar, 0, "Page up");
		// Mausrad
		ctx.getInput().setCursorPos(guiToWindow(ctx, 100), guiToWindow(ctx, 100));
		ctx.getInput().scroll(-1);
		ctx.waitTicks(2);
		check(value(ctx, bar) > 0, "Mouse wheel did not scroll");
		key(ctx, InputConstants.KEY_HOME);
		// Scrollleiste: Klick unterhalb des Griffs = eine Seite, Griff ziehen bis ganz unten
		clickBarTrack(ctx, bar);
		check(value(ctx, bar) > 20, "Click on track below thumb did not page");
		key(ctx, InputConstants.KEY_HOME);
		dragThumb(ctx, bar);
		check(value(ctx, bar) > max * 0.9, "Dragging the thumb did not scroll to the end (" + value(ctx, bar) + "/" + max + ")");
		key(ctx, InputConstants.KEY_HOME);
		// Kein Textfeld darf beim Öffnen den Fokus haben (sonst gingen die Tasten ins Textfeld)
		check(!ctx.computeOnClient(mc -> mc.gui.screen().getFocused() instanceof ClippedEditBox), "a text field has the initial focus");
		// Tab bis zum Client-ID-Feld weit unten → muss ins Bild scrollen
		tabUntil(ctx, mc -> mc.gui.screen().getFocused() instanceof ClippedEditBox, "Client ID field");
		check(ctx.computeOnClient(mc -> focusedInView(mc, bar, 0)), "Tab-focused text field was not scrolled into view");
		// Textfeld hat den Fokus → Pos1/Bild ab gehören dem Textfeld, nicht dem Scrollen
		double before = value(ctx, bar);
		key(ctx, InputConstants.KEY_HOME);
		key(ctx, InputConstants.KEY_PAGEDOWN);
		expect(ctx, bar, before, "Keys while typing");
		// Weiter mit Tab (rundum) zum "HUD anpassen"-Button oben → zurück nach oben scrollen
		String hudLabel = ctx.computeOnClient(mc -> I18n.get("luckytunes.settings.hud.button"));
		tabUntil(ctx, mc -> mc.gui.screen().getFocused() instanceof FlatButton b && b.label.equals(hudLabel), "HUD button");
		check(ctx.computeOnClient(mc -> focusedInView(mc, bar, 0)), "Tab-focused button was not scrolled into view");
		check(value(ctx, bar) < before, "Tab back to the top did not scroll up");
		ctx.takeScreenshot("luckytunes-scroll-settings-" + ctx.computeOnClient(mc -> mc.getWindow().getWidth() + "-" + mc.getWindow().getGuiScale()));

		// HUD-Editor-Panel (scrollt nur, wenn das Fenster zu klein ist)
		ctx.setScreen(() -> new HudEditorScreen(new TitleScreen()));
		ctx.waitTicks(5);
		String panel = "hud.panel";
		if (ctx.computeOnClient(mc -> scrollBar(mc, panel).visible)) {
			double pmax = ctx.computeOnClient(mc -> scrollBar(mc, panel).max());
			key(ctx, InputConstants.KEY_PAGEDOWN);
			check(value(ctx, panel) > 0, "HUD panel: page down did not scroll");
			key(ctx, InputConstants.KEY_END);
			expect(ctx, panel, pmax, "HUD panel End");
			key(ctx, InputConstants.KEY_HOME);
			expect(ctx, panel, 0, "HUD panel Home");
			dragThumb(ctx, panel);
			check(value(ctx, panel) > pmax * 0.9, "HUD panel: dragging the thumb did not scroll");
			key(ctx, InputConstants.KEY_HOME);
			// Tab bis zum Hex-Feld (unten im Panel) → ins Bild scrollen
			tabUntil(ctx, mc -> mc.gui.screen().getFocused() instanceof ClippedEditBox, "hex field");
			check(ctx.computeOnClient(mc -> focusedInView(mc, panel, 6)), "Hex field was not scrolled into view");
			ctx.takeScreenshot("luckytunes-scroll-hudpanel-" + ctx.computeOnClient(mc -> mc.getWindow().getWidth() + "-" + mc.getWindow().getGuiScale()));
		}
		ctx.setScreen(() -> null);
		ctx.waitTicks(2);
	}

	private static void tabUntil(ClientGameTestContext ctx, java.util.function.Predicate<Minecraft> done, String what) {
		for (int i = 0; i < 16; i++) {
			if (ctx.computeOnClient(done::test)) return;
			key(ctx, InputConstants.KEY_TAB);
		}
		if (!ctx.computeOnClient(done::test)) throw new AssertionError("Tab did not reach the " + what);
	}

	private static ScrollBar scrollBar(Minecraft mc, String name) {
		for (var c : mc.gui.screen().children()) {
			if (c instanceof ScrollBar b && b.name.equals(name)) return b;
		}
		throw new AssertionError("Scrollbar '" + name + "' not found");
	}

	private static double value(ClientGameTestContext ctx, String bar) {
		return ctx.computeOnClient(mc -> scrollBar(mc, bar).value());
	}

	private static void expect(ClientGameTestContext ctx, String bar, double expected, String what) {
		double v = value(ctx, bar);
		if (Math.abs(v - expected) > 0.5) throw new AssertionError(what + ": scroll is " + v + ", expected " + expected);
	}

	private static void check(boolean ok, String message) {
		if (!ok) throw new AssertionError(message);
	}

	private static void key(ClientGameTestContext ctx, int key) {
		ctx.getInput().pressKey(key);
		ctx.waitTicks(2); // ein Frame zum Neu-Layouten
	}

	private static double guiToWindow(ClientGameTestContext ctx, double gui) {
		return ctx.computeOnClient(mc -> gui * mc.getWindow().getGuiScale());
	}

	/** Liegt das fokussierte Widget im Sichtfenster der Leiste (± Rand)? */
	private static boolean focusedInView(Minecraft mc, String bar, int margin) {
		ScrollBar b = scrollBar(mc, bar);
		if (!(mc.gui.screen().getFocused() instanceof net.minecraft.client.gui.components.AbstractWidget w)) return false;
		return w.getY() >= b.getY() - margin && w.getBottom() <= b.getBottom() + margin;
	}

	private static void clickBarTrack(ClientGameTestContext ctx, String bar) {
		double[] p = ctx.computeOnClient(mc -> {
			ScrollBar b = scrollBar(mc, bar);
			double sc = mc.getWindow().getGuiScale();
			return new double[]{(b.getX() + b.getWidth() / 2.0) * sc, (b.getBottom() - 3) * sc};
		});
		ctx.getInput().setCursorPos(p[0], p[1]);
		ctx.waitTick();
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(2);
	}

	/** Griff (steht oben, Wert 0) packen und bis ans untere Ende ziehen. */
	private static void dragThumb(ClientGameTestContext ctx, String bar) {
		double[] p = ctx.computeOnClient(mc -> {
			ScrollBar b = scrollBar(mc, bar);
			double sc = mc.getWindow().getGuiScale();
			return new double[]{(b.getX() + b.getWidth() / 2.0) * sc, (b.getY() + 3) * sc, (b.getBottom() + 20) * sc};
		});
		ctx.getInput().setCursorPos(p[0], p[1]);
		ctx.waitTick();
		ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTick();
		for (int i = 1; i <= 8; i++) {
			ctx.getInput().setCursorPos(p[0], p[1] + (p[2] - p[1]) * i / 8);
			ctx.waitTick();
		}
		ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(2);
	}

	/** Sucht den sichtbaren LuckyTunes-Button mit diesem Text und klickt ihn mit der linken Maustaste. */
	private static void clickButton(ClientGameTestContext ctx, String key) {
		double[] pos = ctx.computeOnClient(mc -> {
			String label = I18n.get(key);
			Screen s = mc.gui.screen();
			for (var child : s.children()) {
				if (child instanceof FlatButton b && b.visible && b.active && b.label.equals(label)) {
					double sc = mc.getWindow().getGuiScale();
					return new double[]{(b.getX() + b.getWidth() / 2.0) * sc, (b.getY() + b.getHeight() / 2.0) * sc};
				}
			}
			throw new AssertionError("Button '" + label + "' not found on " + s.getClass().getSimpleName());
		});
		ctx.getInput().setCursorPos(pos[0], pos[1]);
		ctx.waitTick();
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(2);
	}

	private static void shot(ClientGameTestContext ctx, Supplier<Screen> screen, String name) {
		ctx.setScreen(screen);
		ctx.waitTicks(8);
		ctx.takeScreenshot("luckytunes-" + name);
	}

	private static void setScale(ClientGameTestContext ctx, int scale) {
		ctx.runOnClient(mc -> {
			mc.options.guiScale().set(scale);
			mc.resizeGui();
		});
		ctx.waitTicks(2);
	}

	private static void setLanguage(ClientGameTestContext ctx, String code) {
		ctx.runOnClient(mc -> {
			mc.getLanguageManager().setSelected(code);
			mc.options.languageCode = code;
		});
		ctx.runOnClient(Minecraft::reloadResourcePacks);
		ctx.waitTicks(100);
	}
}
