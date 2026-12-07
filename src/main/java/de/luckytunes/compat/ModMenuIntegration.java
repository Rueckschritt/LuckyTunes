package de.luckytunes.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import de.luckytunes.ui.SettingsScreen;

/**
 * Optionale Mod-Menu-Integration (Einstellungs-Knopf in der Mod-Liste).
 * Diese Klasse wird nur geladen, wenn Mod Menu installiert ist.
 */
public final class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return SettingsScreen::new;
	}
}
