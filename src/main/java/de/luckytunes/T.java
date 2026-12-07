package de.luckytunes;

import net.minecraft.client.resources.language.I18n;

/** Übersetzungs-Helfer: alle sichtbaren Texte kommen aus assets/luckytunes/lang/*.json. */
public final class T {
	private T() {}

	/** Übersetzt {@code luckytunes.<key>} in die aktuelle Spielsprache. */
	public static String tr(String key, Object... args) {
		return I18n.get("luckytunes." + key, args);
	}

	/** Eine (noch nicht übersetzte) Meldung – wird erst beim Anzeigen übersetzt. */
	public record Msg(String key, Object... args) {
		public String text() {
			return tr(key, args);
		}
	}
}
