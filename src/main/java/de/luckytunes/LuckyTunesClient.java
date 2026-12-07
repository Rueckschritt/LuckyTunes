package de.luckytunes;

import com.mojang.blaze3d.platform.InputConstants;
import de.luckytunes.ui.SpotifyScreen;
import de.luckytunes.ui.WelcomeScreen;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.fabricmc.api.ClientModInitializer;
import de.luckytunes.config.LuckyTunesConfig;
import de.luckytunes.hud.HudRenderer;
import de.luckytunes.lyrics.LyricsService;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import de.luckytunes.spotify.SpotifyService;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LuckyTunesClient implements ClientModInitializer {
	public static final String MOD_ID = "luckytunes";
	public static final Logger LOG = LoggerFactory.getLogger("LuckyTunes");

	public static final KeyMapping.Category CATEGORY =
			KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	/** Standard: M – änderbar unter Optionen > Steuerung > Tastenbelegung. */
	public static KeyMapping openMenuKey;
	/** Optional (standardmäßig nicht belegt): HUD-Editor direkt öffnen. */
	public static KeyMapping hudEditorKey;

	@Override
	public void onInitializeClient() {
		openMenuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.luckytunes.open_menu",
				InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_M,
				CATEGORY));

		LuckyTunesConfig.load();
		SpotifyService.get().start();

		hudEditorKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.luckytunes.hud_editor",
				InputConstants.Type.KEYSYM,
				InputConstants.UNKNOWN.getValue(),
				CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(LuckyTunesClient::onClientTick);
		HudElementRegistry.addLast(id("hud"), (graphics, deltaTracker) -> HudRenderer.render(graphics));
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> SpotifyService.get().shutdown());
		LOG.info("LuckyTunes loaded");
	}

	private static void onClientTick(Minecraft mc) {
		LyricsService.get().tick();
		while (openMenuKey.consumeClick()) {
			if (mc.gui.screen() == null) {
				LuckyTunesConfig cfg = LuckyTunesConfig.get();
				mc.gui.setScreen(cfg.welcomeShown ? new SpotifyScreen() : new WelcomeScreen(null));
			}
		}
		// Willkommensbildschirm einmalig auf dem Titelbildschirm zeigen
		if (!LuckyTunesConfig.get().welcomeShown && mc.gui.screen() instanceof TitleScreen title) {
			mc.gui.setScreen(new WelcomeScreen(title));
		}
		// Falls der Titelbildschirm ersetzt wurde (z. B. Lunar Client): einmal einen Hinweis in der Welt zeigen
		if (!LuckyTunesConfig.get().welcomeShown && !hintShown && mc.level != null && mc.gui.screen() == null) {
			hintShown = true;
			SystemToast.add(mc.gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
					Component.literal("LuckyTunes"),
					Component.translatable("luckytunes.toast.hint", openMenuKey.getTranslatedKeyMessage()));
		}
		while (hudEditorKey.consumeClick()) {
			if (mc.gui.screen() == null) {
				mc.gui.setScreen(new de.luckytunes.ui.HudEditorScreen(null));
			}
		}
	}

	private static boolean hintShown;

	/** User-Agent für LRCLIB (Name, Version, Projektseite aus fabric.mod.json). */
	public static String userAgent() {
		return FabricLoader.getInstance().getModContainer(MOD_ID).map(c -> {
			String home = c.getMetadata().getContact().get("homepage").orElse("");
			return "LuckyTunes/" + c.getMetadata().getVersion().getFriendlyString() + (home.isEmpty() ? "" : " (" + home + ")");
		}).orElse("LuckyTunes");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
