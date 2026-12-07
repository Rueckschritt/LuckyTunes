package de.luckytunes.compat;

import com.mojang.blaze3d.Blaze3D;

import java.net.URI;

/**
 * Version-specific helpers for Minecraft 26.3 (SDL3 instead of GLFW).
 * The matching file for other versions lives in src/compat/mc&lt;version&gt;/.
 */
public final class Platform {
	private Platform() {
	}

	/** Opens a link in the system browser (asynchronously, never blocks the render thread). */
	public static void openUri(URI uri) {
		Blaze3D.openUri(uri);
	}
}
