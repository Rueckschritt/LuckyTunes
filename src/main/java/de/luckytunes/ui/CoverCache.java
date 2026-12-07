package de.luckytunes.ui;

import com.mojang.blaze3d.platform.NativeImage;
import de.luckytunes.LuckyTunesClient;
import de.luckytunes.spotify.SpotifyService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.time.Duration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Lädt Cover-Bilder (JPEG/PNG) asynchron, dekodiert sie mit stb_image (in Minecraft
 * enthalten) und registriert sie als dynamische Texturen. Kleiner LRU-Cache.
 */
public final class CoverCache {
	private static final int MAX_ENTRIES = 48;
	private static final Map<String, Identifier> LOADED = new LinkedHashMap<>(64, 0.75f, true);
	private static final Map<String, Boolean> PENDING = new ConcurrentHashMap<>();
	private static final Map<String, Long> FAILED = new ConcurrentHashMap<>();
	private static int counter;

	private CoverCache() {}

	/** Liefert die Textur zu einer Bild-URL oder null (lädt dann im Hintergrund). Nur auf dem Render-Thread aufrufen. */
	public static Identifier get(String url, int maxSize) {
		if (url == null || url.isEmpty()) return null;
		return get(url, maxSize, () -> download(url));
	}

	/** Wie {@link #get(String, int)}, aber mit eigener Bytequelle (z. B. Windows-Thumbnail). */
	public static Identifier get(String key, int maxSize, Supplier<CompletableFuture<byte[]>> source) {
		Identifier id = LOADED.get(key);
		if (id != null) return id;
		Long failedAt = FAILED.get(key);
		if (failedAt != null && System.currentTimeMillis() - failedAt < 60_000) return null;
		if (PENDING.putIfAbsent(key, Boolean.TRUE) == null) {
			source.get()
					.thenApplyAsync(bytes -> decode(bytes, maxSize))
					.whenComplete((img, ex) -> {
						if (img == null || ex != null) {
							PENDING.remove(key);
							FAILED.put(key, System.currentTimeMillis());
							if (ex != null) LuckyTunesClient.LOG.debug("Cover could not be loaded ({})", ex.getClass().getSimpleName());
							return;
						}
						Minecraft.getInstance().execute(() -> register(key, img));
					});
		}
		return null;
	}

	private static CompletableFuture<byte[]> download(String url) {
		HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15)).GET().build();
		return SpotifyService.get().http().sendAsync(req, HttpResponse.BodyHandlers.ofByteArray()).thenApply(res -> {
			if (res.statusCode() != 200) throw new IllegalStateException("HTTP " + res.statusCode());
			return res.body();
		});
	}

	private static void register(String key, NativeImage img) {
		PENDING.remove(key);
		Identifier id = LuckyTunesClient.id("cover/" + (counter++));
		Minecraft mc = Minecraft.getInstance();
		mc.getTextureManager().register(id, new DynamicTexture(() -> "LuckyTunes Cover", img));
		LOADED.put(key, id);
		while (LOADED.size() > MAX_ENTRIES) {
			Iterator<Map.Entry<String, Identifier>> it = LOADED.entrySet().iterator();
			Map.Entry<String, Identifier> eldest = it.next();
			it.remove();
			mc.getTextureManager().release(eldest.getValue());
		}
	}

	/** Dekodiert JPEG/PNG und verkleinert auf höchstens maxSize Pixel (Box-Filter). */
	private static NativeImage decode(byte[] bytes, int maxSize) {
		if (bytes == null || bytes.length == 0) return null;
		ByteBuffer in = MemoryUtil.memAlloc(bytes.length);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			in.put(bytes).flip();
			IntBuffer w = stack.mallocInt(1), h = stack.mallocInt(1), c = stack.mallocInt(1);
			ByteBuffer px = STBImage.stbi_load_from_memory(in, w, h, c, 4);
			if (px == null) throw new IllegalStateException("Bild unlesbar: " + STBImage.stbi_failure_reason());
			try {
				int sw = w.get(0), sh = h.get(0);
				int factor = Math.max(1, Math.max(sw, sh) / Math.max(1, maxSize));
				int dw = Math.max(1, sw / factor), dh = Math.max(1, sh / factor);
				NativeImage img = new NativeImage(dw, dh, false);
				for (int y = 0; y < dh; y++) {
					for (int x = 0; x < dw; x++) {
						int r = 0, g = 0, b = 0, a = 0;
						for (int yy = 0; yy < factor; yy++) {
							for (int xx = 0; xx < factor; xx++) {
								int i = ((y * factor + yy) * sw + (x * factor + xx)) * 4;
								r += px.get(i) & 0xFF;
								g += px.get(i + 1) & 0xFF;
								b += px.get(i + 2) & 0xFF;
								a += px.get(i + 3) & 0xFF;
							}
						}
						int n = factor * factor;
						img.setPixelABGR(x, y, ((a / n) << 24) | ((b / n) << 16) | ((g / n) << 8) | (r / n));
					}
				}
				return img;
			} finally {
				STBImage.stbi_image_free(px);
			}
		} finally {
			MemoryUtil.memFree(in);
		}
	}

	/** Cover zum aktuellen Titel (Web API → URL, Windows-Fallback → Thumbnail). */
	public static Identifier coverFor(de.luckytunes.spotify.PlaybackState p, int maxSize) {
		if (p == null || p.coverUrl() == null) return null;
		if (p.source() == de.luckytunes.spotify.PlaybackState.Source.WINDOWS_MEDIA) {
			return get(p.coverUrl(), maxSize, () -> SpotifyService.get().windowsThumbnail());
		}
		return get(p.coverUrl(), maxSize);
	}
}
