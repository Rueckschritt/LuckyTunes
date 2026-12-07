package de.luckytunes.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import de.luckytunes.config.LuckyTunesConfig;
import de.luckytunes.ui.FlatButton;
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
