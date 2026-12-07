package de.luckytunes.media;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.luckytunes.LuckyTunesClient;
import de.luckytunes.spotify.PlaybackState;
import net.fabricmc.loader.api.FabricLoader;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Windows-Medienmodus: liest die "Windows Media Session" (Titel, Künstler, Cover, Position)
 * und schickt Play/Pause/Weiter/Zurück – über ein gut lesbares PowerShell-Skript
 * (assets/luckytunes/scripts/windows-media.ps1), das als Datei in config/luckytunes/ liegt.
 * <p>
 * Warum PowerShell? Die Media-Session ist eine WinRT-API; aus Java heraus bräuchte man dafür
 * eine native DLL. PowerShell ist auf jedem Windows 10/11 vorhanden und kann WinRT direkt
 * nutzen. Das Skript lädt nichts herunter, schreibt nichts und nutzt kein Netzwerk.
 * Java startet Kindprozesse ohne Konsolenfenster – es wird also kein Fenster versteckt.
 */
public final class WindowsMediaBridge {
	public static final boolean SUPPORTED =
			System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
	private static final String SCRIPT_RESOURCE = "/assets/luckytunes/scripts/windows-media.ps1";

	private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "LuckyTunes-WinMedia");
		t.setDaemon(true);
		return t;
	});

	private Process process;
	private BufferedWriter out;
	private BufferedReader in;
	private int failures;
	private long disabledUntil;
	private boolean warned;

	/** Fragt den aktuellen Titel ab (null = nichts läuft). */
	public CompletableFuture<PlaybackState> state() {
		return CompletableFuture.supplyAsync(() -> {
			JsonObject j = command("state");
			if (j == null || j.has("none") || j.has("error")) return null;
			String title = str(j, "title");
			if (title.isEmpty()) return null;
			String artist = str(j, "artist");
			String album = str(j, "album");
			long dur = j.has("duration") ? j.get("duration").getAsLong() : 0;
			long pos = j.has("position") ? j.get("position").getAsLong() : 0;
			boolean playing = "Playing".equalsIgnoreCase(str(j, "status"));
			String key = "wms:" + title + "|" + artist;
			boolean hasThumb = j.has("hasThumb") && j.get("hasThumb").getAsBoolean();
			return new PlaybackState(key, "", title, artist, album, hasThumb ? key : null,
					Math.max(0, dur), Math.max(0, pos), playing, System.nanoTime(),
					appName(str(j, "app")), -1, false, false, "off", PlaybackState.Source.WINDOWS_MEDIA);
		}, worker);
	}

	/** Holt das Cover-Bild des aktuellen Titels (PNG/JPEG-Bytes). */
	public CompletableFuture<byte[]> thumbnail() {
		return CompletableFuture.supplyAsync(() -> {
			JsonObject j = command("thumb");
			String b64 = j != null ? str(j, "thumb") : "";
			if (b64.isEmpty()) throw new IllegalStateException("no thumbnail");
			return Base64.getDecoder().decode(b64); // Bilddaten, keine Befehle
		}, worker);
	}

	public CompletableFuture<Void> togglePlay() { return fire("toggle"); }
	public CompletableFuture<Void> next() { return fire("next"); }
	public CompletableFuture<Void> previous() { return fire("prev"); }

	private CompletableFuture<Void> fire(String cmd) {
		return CompletableFuture.runAsync(() -> command(cmd), worker);
	}

	/** Beendet den Helfer-Prozess (z. B. wenn der Modus abgeschaltet wird). */
	public void stop() {
		if (!worker.isShutdown()) worker.execute(this::stopProcess);
	}

	/** Beim Beenden von Minecraft: Prozess sauber schließen. */
	public void shutdown() {
		try {
			worker.submit(this::stopProcess).get(2, TimeUnit.SECONDS);
		} catch (Exception ignored) {
			Process p = process;
			if (p != null) p.destroyForcibly();
		}
		worker.shutdownNow();
	}

	// ------------------------------------------------------------------ intern (nur Worker-Thread)

	private JsonObject command(String cmd) {
		if (!SUPPORTED || System.currentTimeMillis() < disabledUntil) return null;
		try {
			ensureProcess();
			out.write(cmd);
			out.write("\n");
			out.flush();
			String line = readLine(8000);
			if (line == null) throw new IllegalStateException("no answer");
			failures = 0;
			return JsonParser.parseString(line).getAsJsonObject();
		} catch (Exception e) {
			stopProcess();
			if (++failures >= 3) {
				// Nicht ständig neu starten, wenn es auf diesem System nicht klappt
				disabledUntil = System.currentTimeMillis() + 60_000;
				failures = 0;
				if (!warned) {
					warned = true;
					LuckyTunesClient.LOG.warn("Windows media mode unavailable ({})", e.getClass().getSimpleName());
				}
			}
			return null;
		}
	}

	private void ensureProcess() throws Exception {
		if (process != null && process.isAlive()) return;
		Path script = writeScript();
		String sysRoot = System.getenv().getOrDefault("SystemRoot", "C:\\Windows");
		Path ps = Path.of(sysRoot, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
		String exe = Files.isRegularFile(ps) ? ps.toString() : "powershell.exe";
		ProcessBuilder pb = new ProcessBuilder(Arrays.asList(exe, "-NoLogo", "-NoProfile", "-NonInteractive",
				"-ExecutionPolicy", "Bypass", "-File", script.toString()));
		pb.redirectError(ProcessBuilder.Redirect.DISCARD);
		process = pb.start();
		out = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
		in = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
		String ready = readLine(15000);
		if (ready == null || !ready.contains("ready")) throw new IllegalStateException("helper did not start");
	}

	/** Kopiert das Skript aus der Mod-JAR nach config/luckytunes/ (immer aktuell, gut einsehbar). */
	private static Path writeScript() throws Exception {
		byte[] content;
		try (InputStream s = WindowsMediaBridge.class.getResourceAsStream(SCRIPT_RESOURCE)) {
			if (s == null) throw new IllegalStateException("script missing");
			content = s.readAllBytes();
		}
		Path dir = FabricLoader.getInstance().getConfigDir().resolve("luckytunes");
		Files.createDirectories(dir);
		Path file = dir.resolve("windows-media.ps1");
		if (!Files.exists(file) || !Arrays.equals(Files.readAllBytes(file), content)) {
			Files.write(file, content);
		}
		return file;
	}

	/** readLine mit Timeout, damit ein hängender Prozess uns nicht blockiert. */
	private String readLine(long timeoutMs) throws Exception {
		long end = System.currentTimeMillis() + timeoutMs;
		while (System.currentTimeMillis() < end) {
			if (in.ready()) return in.readLine();
			if (!process.isAlive()) return null;
			TimeUnit.MILLISECONDS.sleep(15);
		}
		return null;
	}

	private void stopProcess() {
		Process p = process;
		process = null;
		if (p == null) return;
		try {
			if (p.isAlive() && out != null) {
				out.write("quit\n");
				out.flush();
				out.close();
				if (p.waitFor(1, TimeUnit.SECONDS)) return;
			}
		} catch (Exception ignored) {
		}
		p.destroyForcibly();
	}

	private static String appName(String aumid) {
		String a = aumid.toLowerCase(Locale.ROOT);
		if (a.contains("spotify")) return "Spotify";
		if (a.contains("chrome")) return "Chrome";
		if (a.contains("msedge") || a.contains("edge")) return "Edge";
		if (a.contains("firefox")) return "Firefox";
		if (a.contains("opera")) return "Opera";
		if (a.contains("zunemusic") || a.contains("media")) return "Windows Media";
		return aumid.isEmpty() ? "Windows" : aumid;
	}

	private static String str(JsonObject o, String k) {
		return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
	}
}
