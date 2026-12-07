package de.luckytunes.compat;

import net.minecraft.util.Util;

import java.net.URI;

/**
 * Version-specific helpers for Minecraft 26.2.
 * The matching file for other versions lives in src/compat/mc&lt;version&gt;/.
 */
public final class Platform {
	private Platform() {
	}

	/** Opens a link in the system browser (asynchronously, never blocks the render thread). */
	public static void openUri(URI uri) {
		Util.getPlatform().openUri(uri);
	}
}
