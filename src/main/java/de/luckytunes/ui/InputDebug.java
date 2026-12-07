package de.luckytunes.ui;

import de.luckytunes.LuckyTunesClient;
import de.luckytunes.config.LuckyTunesConfig;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.Locale;

/**
 * Optionales Klick-Protokoll zur Fehlersuche ({@code "debugInput": true} in config/luckytunes.json).
 * <p>
 * Schreibt für jeden Klick in einem LuckyTunes-Screen ins Log: Mausposition (GUI-Koordinaten),
 * GUI-Skalierung, Fenstergröße, welches Element dort liegt und was es mit dem Klick gemacht hat.
 * Es werden keine Tokens, Client IDs oder sonstigen persönlichen Daten geloggt.
 */
public final class InputDebug {
	private InputDebug() {
	}

	public static boolean enabled() {
		return LuckyTunesConfig.get().debugInput;
	}

	/**
	 * Hängt sich über die Fabric Screen API an alle LuckyTunes-Screens – unabhängig davon, ob der
	 * Client die Klick-Methoden des Screens aufruft. So sieht man im Log, ob ein Klick überhaupt ankommt.
	 */
	public static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!isOurs(screen)) return;
			ScreenMouseEvents.beforeMouseClick(screen).register((s, event) -> {
				if (enabled()) log("click", s, event, "target=" + describe(s.getChildAt(event.x(), event.y()).orElse(null)));
			});
		});
	}

	private static boolean isOurs(Screen s) {
		return s instanceof SpotifyScreen || s instanceof SettingsScreen || s instanceof WelcomeScreen || s instanceof HudEditorScreen;
	}

	/** Aus {@code Screen.mouseClicked}: Ergebnis der Vanilla-Verteilung an die Widgets. */
	public static void result(Screen s, MouseButtonEvent event, boolean handled) {
		if (enabled()) log("screen.mouseClicked", s, event, "handled=" + handled);
	}

	/** Ein Button hat einen Klick (oder Enter/Leertaste) bekommen. */
	public static void pressed(FlatButton b) {
		if (enabled()) LuckyTunesClient.LOG.info("[debugInput]   -> button pressed: '{}'", b.label);
	}

	/** Ein Bereich (Liste, Regler, HUD-Vorschau) hat einen Klick bekommen. */
	public static void area(InputArea a, MouseButtonEvent event, boolean handled) {
		if (enabled()) {
			LuckyTunesClient.LOG.info("[debugInput]   -> area '{}' at {} handled={}", a.name, xy(event.x(), event.y()), handled);
		}
	}

	/** Klick auf eine Scrollleiste (Griff ziehen oder seitenweise blättern). */
	public static void scrollBar(ScrollBar b, MouseButtonEvent event) {
		if (enabled()) {
			LuckyTunesClient.LOG.info("[debugInput]   -> scrollbar '{}' at {} value={}/{}", b.name, xy(event.x(), event.y()),
					Math.round(b.value()), Math.round(b.max()));
		}
	}

	private static void log(String phase, Screen s, MouseButtonEvent event, String extra) {
		Minecraft mc = Minecraft.getInstance();
		var win = mc.getWindow();
		LuckyTunesClient.LOG.info("[debugInput] {} in {}: button={} at {} (gui {}x{}, scale {}, window {}x{}) {}",
				phase, s.getClass().getSimpleName(), event.button(), xy(event.x(), event.y()),
				s.width, s.height, win.getGuiScale(), win.getWidth(), win.getHeight(), extra);
	}

	private static String xy(double x, double y) {
		return String.format(Locale.ROOT, "%.1f,%.1f", x, y);
	}

	private static String describe(GuiEventListener l) {
		if (l == null) return "nothing";
		if (l instanceof FlatButton b) return "button '" + b.label + "' [" + b.getX() + "," + b.getY() + " " + b.getWidth() + "x" + b.getHeight() + "]";
		if (l instanceof ScrollBar sb) return "scrollbar '" + sb.name + "' [" + sb.getX() + "," + sb.getY() + " " + sb.getWidth() + "x" + sb.getHeight() + "]";
		if (l instanceof InputArea a) return "area '" + a.name + "' [" + a.getX() + "," + a.getY() + " " + a.getWidth() + "x" + a.getHeight() + "]";
		if (l instanceof EditBox e) return "text field [" + e.getX() + "," + e.getY() + "]"; // Inhalt bewusst nicht loggen
		return l.getClass().getSimpleName();
	}
}
