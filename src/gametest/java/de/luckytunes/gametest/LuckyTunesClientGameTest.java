package de.luckytunes.gametest;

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
