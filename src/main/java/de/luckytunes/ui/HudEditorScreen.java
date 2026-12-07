package de.luckytunes.ui;

import com.google.gson.Gson;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import de.luckytunes.T;
import de.luckytunes.config.LuckyTunesConfig;
import de.luckytunes.config.LuckyTunesConfig.HudElementConfig;
import de.luckytunes.config.LuckyTunesConfig.LyricsHud;
import de.luckytunes.config.LuckyTunesConfig.SongHud;
import de.luckytunes.hud.HudRenderer;
import de.luckytunes.lyrics.Lyrics;
import de.luckytunes.lyrics.LyricsService;
import de.luckytunes.spotify.PlaybackState;
import de.luckytunes.spotify.SpotifyService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * HUD-Editor: Song-Anzeiger und Lyrics per Drag & Drop platzieren und im
 * Eigenschaften-Panel Größe, Transparenz, Farben, ein/aus und Zeilenzahl einstellen.
 */
public class HudEditorScreen extends Screen {
	private static final Gson GSON = new Gson();
	private static final String[] PALETTE = {
			"#1DB954", "#1ED760", "#FFFFFF", "#D0D0D0", "#B3B3B3", "#535353",
			"#121212", "#000000", "#E91429", "#FF8A00", "#FFD400", "#2D9CDB",
			"#9B51E0", "#FF4FA3", "#00C2A8", "#7CFFCB", "#1E3264", "#8C1932"
	};
	private static final int PANEL_W = 176;
	private static final int SNAP = 5;

	private final Screen parent;
	private final SongHud songBackup;
	private final LyricsHud lyricsBackup;
	private final List<Element> elements = new ArrayList<>();
	private final List<FlatButton> buttons = new ArrayList<>();

	private Element selected;
	private Element dragging;
	private double grabDx, grabDy;
	private boolean snapX, snapY;
	private int colorProp;
	private ClippedEditBox hexBox;
	private ScrollBar panelBar;
	private int lastMouseX, lastMouseY;
	private boolean updatingHex;
	private Slider activeSlider;

	// Panel-Layout dieses Frames (für Klicks)
	private int panelX, panelY, panelH;
	private int panelContentH;
	private double panelScroll;
	private final List<Hit> hits = new ArrayList<>();
	private final List<Slider> sliders = new ArrayList<>();
	// Vanilla-Widgets, über die Minecraft Klicks/Ziehen/Mausrad zustellt
	private InputArea panelArea, previewArea;

	public HudEditorScreen(Screen parent) {
		super(Component.translatable("luckytunes.hud.title"));
		this.parent = parent;
		LuckyTunesConfig cfg = LuckyTunesConfig.get();
		songBackup = GSON.fromJson(GSON.toJson(cfg.songHud), SongHud.class);
		lyricsBackup = GSON.fromJson(GSON.toJson(cfg.lyricsHud), LyricsHud.class);
	}

	// ------------------------------------------------------------------ Elemente

	private abstract static class Element {
		final String nameKey;

		Element(String nameKey) { this.nameKey = nameKey; }

		String name() { return T.tr(nameKey); }

		abstract HudElementConfig cfg();
		abstract int baseW();
		abstract int baseH();
		abstract void draw(GuiGraphicsExtractor g, int x, int y);
		abstract List<String> colorNames();
		abstract List<Supplier<String>> colorGetters();
		abstract List<Consumer<String>> colorSetters();
		abstract void reset();

		int w() { return Math.round(baseW() * cfg().scale); }
		int h() { return Math.round(baseH() * cfg().scale); }
	}

	private final class SongElement extends Element {
		SongElement() { super("hud.element.song"); }
		SongHud c() { return LuckyTunesConfig.get().songHud; }
		@Override HudElementConfig cfg() { return c(); }
		@Override int baseW() { return HudRenderer.SONG_W; }
		@Override int baseH() { return HudRenderer.songHeight(c()); }
		@Override void draw(GuiGraphicsExtractor g, int x, int y) { HudRenderer.drawSong(g, font, c(), x, y, previewPlayback()); }
		@Override List<String> colorNames() { return List.of(T.tr("hud.color.background"), T.tr("hud.color.text"), T.tr("hud.color.accent")); }
		@Override List<Supplier<String>> colorGetters() {
			return List.of(() -> c().backgroundColor, () -> c().textColor, () -> c().accentColor);
		}
		@Override List<Consumer<String>> colorSetters() {
			return List.of(v -> c().backgroundColor = v, v -> c().textColor = v, v -> c().accentColor = v);
		}
		@Override void reset() { LuckyTunesConfig.get().songHud = new SongHud(); }
	}

	private final class LyricsElement extends Element {
		LyricsElement() { super("hud.element.lyrics"); }
		LyricsHud c() { return LuckyTunesConfig.get().lyricsHud; }
		@Override HudElementConfig cfg() { return c(); }
		@Override int baseW() { return HudRenderer.LYRICS_W; }
		@Override int baseH() { return HudRenderer.lyricsHeight(c()); }
		@Override void draw(GuiGraphicsExtractor g, int x, int y) {
			Lyrics l = LyricsService.get().lyrics();
			PlaybackState p = SpotifyService.get().playback();
			if (p != null && l != null && l.synced() && !l.lines().isEmpty()) {
				int idx = LyricsService.get().currentIndex(p.positionMs());
				HudRenderer.drawLyrics(g, font, c(), x, y, l.textAt(idx - 1), l.textAt(idx), l.textAt(idx + 1),
						idx < 0, LyricsService.get().lineTransition());
			} else {
				HudRenderer.drawLyrics(g, font, c(), x, y, T.tr("hud.preview.prev"),
						T.tr("hud.preview.current"), T.tr("hud.preview.next"), false, 1f);
			}
		}
		@Override List<String> colorNames() { return List.of(T.tr("hud.color.background"), T.tr("hud.color.text"), T.tr("hud.color.active")); }
		@Override List<Supplier<String>> colorGetters() {
			return List.of(() -> c().backgroundColor, () -> c().textColor, () -> c().highlightColor);
		}
		@Override List<Consumer<String>> colorSetters() {
			return List.of(v -> c().backgroundColor = v, v -> c().textColor = v, v -> c().highlightColor = v);
		}
		@Override void reset() { LuckyTunesConfig.get().lyricsHud = new LyricsHud(); }
	}

	private static PlaybackState previewPlayback() {
		PlaybackState p = SpotifyService.get().playback();
		if (p != null) return p;
		long dur = 200_000;
		long pos = (System.currentTimeMillis() / 10) % dur;
		return new PlaybackState("preview", "", T.tr("hud.preview.title"), "LuckyTunes", "", null, dur, pos, true,
				System.nanoTime(), "", -1, false, false, "off", PlaybackState.Source.SPOTIFY_API);
	}

	private int[] pos(Element e) {
		return HudRenderer.position(e.cfg(), e.baseH(), e.baseW(), width, height);
	}

	// ------------------------------------------------------------------ Init

	@Override
	protected void init() {
		HudRenderer.suppressed = true;
		elements.clear();
		elements.add(new SongElement());
		elements.add(new LyricsElement());
		if (selected == null) selected = elements.get(0);
		else selected = elements.get(selected instanceof SongElement ? 0 : 1);

		buttons.clear();
		buttons.add(addRenderableWidget(new FlatButton(T.tr("hud.done"), FlatButton.Style.PRIMARY, this::saveAndClose)));
		buttons.add(addRenderableWidget(new FlatButton(T.tr("menu.cancel"), FlatButton.Style.SECONDARY, this::cancel)));

		hexBox = new ClippedEditBox(font, 70, 14, Component.translatable("luckytunes.hud.hex"));
		hexBox.setMaxLength(7);
		hexBox.setResponder(this::onHexTyped);
		addRenderableWidget(hexBox);
		syncHexBox();
		panelBar = addRenderableWidget(new ScrollBar("hud.panel", 20, 20, () -> panelScroll, v -> panelScroll = v));

		// Reihenfolge = Vorrang bei Klicks: Buttons, Hex-Feld, Panel, zuletzt die ganze Vorschau-Fläche
		panelArea = addRenderableWidget(new InputArea("hud.panel", new InputArea.Handler() {
			@Override
			public boolean click(double mx, double my, MouseButtonEvent event) {
				return clickPanel(mx, my);
			}

			@Override
			public void drag(double mx, double my, MouseButtonEvent event) {
				if (activeSlider != null) activeSlider.drag(mx);
			}

			@Override
			public void release(double mx, double my) {
				activeSlider = null;
			}

			@Override
			public boolean scroll(double mx, double my, double amount) {
				panelScroll -= amount * 20;
				return true;
			}
		}));
		previewArea = addRenderableWidget(new InputArea("hud.preview", new InputArea.Handler() {
			@Override
			public boolean click(double mx, double my, MouseButtonEvent event) {
				return grabElement(mx, my);
			}

			@Override
			public void drag(double mx, double my, MouseButtonEvent event) {
				dragElement(mx, my, event.hasShiftDown());
			}

			@Override
			public void release(double mx, double my) {
				dragging = null;
				snapX = snapY = false;
			}

			@Override
			public boolean scroll(double mx, double my, double amount) {
				return scaleElement(mx, my, amount);
			}
		}));
	}

	private void syncHexBox() {
		if (hexBox == null || selected == null) return;
		updatingHex = true;
		hexBox.setValue(selected.colorGetters().get(colorProp).get());
		updatingHex = false;
	}

	private void onHexTyped(String s) {
		if (updatingHex || selected == null) return;
		String v = s.startsWith("#") ? s : "#" + s;
		if (LuckyTunesConfig.parseColor(v, -1) != -1) {
			selected.colorSetters().get(colorProp).accept(v.toUpperCase());
		}
	}

	private void saveAndClose() {
		LuckyTunesConfig.save();
		minecraft.gui.setScreen(parent);
	}

	private void cancel() {
		LuckyTunesConfig cfg = LuckyTunesConfig.get();
		cfg.songHud = songBackup;
		cfg.lyricsHud = lyricsBackup;
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void onClose() {
		saveAndClose(); // ESC speichert ebenfalls
	}

	@Override
	public void removed() {
		HudRenderer.suppressed = false;
	}

	// ------------------------------------------------------------------ Zeichnen

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// Kein Blur: man soll das Spiel dahinter sehen
		lastMouseX = mouseX;
		lastMouseY = mouseY;
		g.fill(0, 0, width, height, 0x55000000);
		drawGrid(g);
		previewArea.at(0, 0, width, height);

		if (dragging != null) {
			if (snapX) g.fill(width / 2, 0, width / 2 + 1, height, 0xAA1DB954);
			if (snapY) g.fill(0, height / 2, width, height / 2 + 1, 0xAA1DB954);
		}

		for (Element e : elements) {
			int[] p = pos(e);
			boolean on = e.cfg().enabled;
			e.draw(g, p[0], p[1]);
			if (!on) {
				g.fill(p[0], p[1], p[0] + e.w(), p[1] + e.h(), 0xAA101010);
				g.centeredText(font, T.tr("hud.off", e.name()), p[0] + e.w() / 2, p[1] + e.h() / 2 - 4, Theme.TEXT_MUTED);
			}
			boolean hover = Draw.inside(mouseX, mouseY, p[0], p[1], e.w(), e.h());
			int border = e == selected ? Theme.ACCENT : hover ? 0xAAFFFFFF : 0x55FFFFFF;
			g.outline(p[0] - 2, p[1] - 2, e.w() + 4, e.h() + 4, border);
			if (e == selected || hover) {
				String label = e.name() + "  " + Math.round(e.cfg().scale * 100) + "%";
				int ly = p[1] - 13 < 0 ? p[1] + e.h() + 4 : p[1] - 13;
				Draw.roundedRect(g, p[0] - 2, ly, font.width(label) + 8, 11, 3, e == selected ? Theme.ACCENT : 0xCC000000);
				g.text(font, label, p[0] + 2, ly + 2, e == selected ? 0xFF000000 : Theme.TEXT, false);
			}
			if (hover && dragging == null) g.requestCursor(CursorTypes.RESIZE_ALL);
		}

		drawPanel(g, mouseX, mouseY);
		drawBottomBar(g);
	}

	private void drawGrid(GuiGraphicsExtractor g) {
		g.fill(width / 2, 0, width / 2 + 1, height, 0x18FFFFFF);
		g.fill(0, height / 2, width, height / 2 + 1, 0x18FFFFFF);
	}

	private void drawBottomBar(GuiGraphicsExtractor g) {
		int bw = Math.min(360, width - 12), bh = 26;
		int bx = (width - bw) / 2, by = height - bh - 6;
		// Leiste nicht über ein Element legen, das unten sitzt → dann oben
		for (Element e : elements) {
			int[] p = pos(e);
			if (p[1] + e.h() > by - 4 && p[0] < bx + bw && p[0] + e.w() > bx) {
				by = 6;
				break;
			}
		}
		Draw.roundedRect(g, bx, by, bw, bh, 8, 0xEE121212);
		String hint = T.tr("hud.hint");
		int hintW = bw - 16 - 124;
		if (font.width(hint) <= hintW) {
			g.text(font, hint, bx + 8, by + 9, Theme.TEXT_MUTED, false);
		} else {
			// Zu schmal: auf zwei Zeilen umbrechen (an den Trennpunkten)
			int cut = hint.lastIndexOf(" · ", hint.length() / 2 + 8);
			if (cut < 0) cut = hint.lastIndexOf(' ', hint.length() / 2 + 8);
			String a = cut > 0 ? hint.substring(0, cut) : hint;
			String b = cut > 0 ? hint.substring(cut).replaceFirst("^ ·? ?", "") : "";
			g.text(font, Draw.ellipsize(font, a, hintW), bx + 8, by + 4, Theme.TEXT_MUTED, false);
			g.text(font, Draw.ellipsize(font, b, hintW), bx + 8, by + 14, Theme.TEXT_MUTED, false);
		}
		buttons.get(0).at(bx + bw - 6 - 50, by + 5, 50, 16);
		buttons.get(1).at(bx + bw - 6 - 50 - 4 - 62, by + 5, 62, 16);
	}

	// ------------------------------------------------------------------ Panel

	private record Hit(int x, int y, int w, int h, Runnable action) {}

	private final class Slider {
		final int x, y, w;
		final float min, max;
		final Supplier<Float> get;
		final Consumer<Float> set;

		Slider(int x, int y, int w, float min, float max, Supplier<Float> get, Consumer<Float> set) {
			this.x = x; this.y = y; this.w = w; this.min = min; this.max = max; this.get = get; this.set = set;
		}

		void drag(double mx) {
			float t = (float) Math.max(0, Math.min(1, (mx - x) / w));
			float v = min + t * (max - min);
			set.accept(Math.round(v * 20f) / 20f); // 5%-Schritte
		}

		boolean over(double mx, double my) { return Draw.inside(mx, my, x - 3, y - 4, w + 6, 12); }
	}

	private void drawPanel(GuiGraphicsExtractor g, int mx, int my) {
		hits.clear();
		sliders.clear();
		hexBox.visible = false;
		panelArea.visible = false;
		panelBar.hide();
		if (selected == null) return;

		Element e = selected;
		HudElementConfig c = e.cfg();
		int[] p = pos(e);
		boolean elementRight = p[0] + e.w() / 2 > width / 2;
		panelX = elementRight ? 8 : width - PANEL_W - 8;
		int fullH = panelContentH > 0 ? panelContentH : (e instanceof SongElement ? 258 : 242);
		// Bei kleinen Fenstern / großer GUI-Skala: Panel begrenzen und scrollbar machen
		panelH = Math.max(40, Math.min(fullH, height - 46));
		panelY = Math.max(6, Math.min(height - panelH - 40, (height - panelH) / 2));
		int maxScroll = Math.max(0, fullH - panelH);
		panelScroll = Math.max(0, Math.min(maxScroll, panelScroll));
		int x = panelX, y = panelY, w = PANEL_W;
		Draw.roundedRect(g, x, y, w, panelH, 10, 0xF0121212);
		panelArea.at(x, y, w, panelH);
		g.enableScissor(x, y + 2, x + w, y + panelH - 2);

		int cy = y + 8 - (int) panelScroll;
		// Element-Umschalter
		int tabW = (w - 16) / 2;
		for (int i = 0; i < elements.size(); i++) {
			Element el = elements.get(i);
			int tx = x + 8 + i * tabW;
			boolean act = el == selected;
			boolean hov = Draw.inside(mx, my, tx, cy, tabW, 16);
			Draw.roundedRect(g, tx + 1, cy, tabW - 2, 16, 8, act ? Theme.ACCENT : hov ? 0xFF2E2E2E : Theme.ELEVATED);
			g.centeredText(font, Draw.ellipsize(font, el.name(), tabW - 8), tx + tabW / 2, cy + 4, act ? 0xFF000000 : Theme.TEXT_DIM);
			hits.add(new Hit(tx, cy, tabW, 16, () -> select(el)));
		}
		cy += 24;

		cy = toggleRow(g, mx, my, x, cy, w, T.tr("hud.show"), c.enabled, () -> c.enabled = !c.enabled);
		cy = sliderRow(g, mx, my, x, cy, w, T.tr("hud.size"), Math.round(c.scale * 100) + "%", 0.5f, 2.5f,
				() -> c.scale, v -> c.scale = v);
		cy = sliderRow(g, mx, my, x, cy, w, T.tr("hud.background"), Math.round(c.opacity * 100) + "%", 0f, 1f,
				() -> c.opacity, v -> c.opacity = v);

		if (c instanceof SongHud s) {
			cy = toggleRow(g, mx, my, x, cy, w, T.tr("hud.cover"), s.showCover, () -> s.showCover = !s.showCover);
			cy = toggleRow(g, mx, my, x, cy, w, T.tr("hud.progress"), s.showProgress, () -> s.showProgress = !s.showProgress);
		} else if (c instanceof LyricsHud l) {
			g.text(font, T.tr("hud.lines"), x + 10, cy + 3, Theme.TEXT_DIM, false);
			int sx = x + w - 10 - 60;
			for (int i = 0; i < 2; i++) {
				int n = i == 0 ? 1 : 3;
				boolean act = l.lines == n;
				int bx = sx + i * 30;
				Draw.roundedRect(g, bx, cy, 29, 14, 4, act ? Theme.ACCENT : Draw.inside(mx, my, bx, cy, 29, 14) ? 0xFF3A3A3A : Theme.ELEVATED);
				g.centeredText(font, String.valueOf(n), bx + 15, cy + 3, act ? 0xFF000000 : Theme.TEXT);
				hits.add(new Hit(bx, cy, 29, 14, () -> l.lines = n));
			}
			cy += 20;
		}

		// Farben
		g.fill(x + 8, cy, x + w - 8, cy + 1, Theme.PANEL_HOVER);
		cy += 6;
		List<String> names = e.colorNames();
		// Chips sind schmal → Name der gewählten Farbe ausgeschrieben in der Überschrift
		String colorsLabel = T.tr("hud.colors");
		g.text(font, colorsLabel, x + 10, cy, Theme.TEXT, false);
		int selX = x + 10 + font.width(colorsLabel + "  ");
		g.text(font, Draw.ellipsize(font, names.get(colorProp), x + w - 10 - selX), selX, cy, Theme.TEXT_MUTED, false);
		cy += 12;
		List<Supplier<String>> getters = e.colorGetters();
		int chipW = (w - 16) / names.size();
		for (int i = 0; i < names.size(); i++) {
			int idx = i;
			int bx = x + 8 + i * chipW;
			boolean act = colorProp == i;
			Draw.roundedRect(g, bx + 1, cy, chipW - 2, 16, 4, act ? 0xFF3A3A3A : Theme.ELEVATED);
			int sw = 0xFF000000 | LuckyTunesConfig.parseColor(getters.get(i).get(), 0);
			g.fill(bx + 5, cy + 4, bx + 13, cy + 12, sw);
			g.outline(bx + 4, cy + 3, 10, 10, 0x66FFFFFF);
			g.text(font, Draw.ellipsize(font, names.get(i), chipW - 20), bx + 16, cy + 4, act ? Theme.TEXT : Theme.TEXT_DIM, false);
			if (act) g.fill(bx + 4, cy + 15, bx + chipW - 4, cy + 16, Theme.ACCENT);
			hits.add(new Hit(bx, cy, chipW, 16, () -> {
				colorProp = idx;
				syncHexBox();
			}));
		}
		cy += 21;
		int sw = 14, gap = 2;
		int perRow = (w - 16 + gap) / (sw + gap);
		String currentHex = getters.get(colorProp).get();
		for (int i = 0; i < PALETTE.length; i++) {
			int col = i % perRow, row = i / perRow;
			int bx = x + 8 + col * (sw + gap), by = cy + row * (sw + gap);
			String hex = PALETTE[i];
			g.fill(bx, by, bx + sw, by + sw, 0xFF000000 | LuckyTunesConfig.parseColor(hex, 0));
			boolean act = hex.equalsIgnoreCase(currentHex);
			if (act || Draw.inside(mx, my, bx, by, sw, sw)) g.outline(bx - 1, by - 1, sw + 2, sw + 2, act ? Theme.TEXT : 0x99FFFFFF);
			hits.add(new Hit(bx, by, sw, sw, () -> {
				selected.colorSetters().get(colorProp).accept(hex);
				syncHexBox();
			}));
		}
		cy += ((PALETTE.length + perRow - 1) / perRow) * (sw + gap) + 4;
		g.text(font, T.tr("hud.hex") + ":", x + 10, cy + 3, Theme.TEXT_DIM, false);
		// Hex-Feld: nur im Sichtfenster des Panels gezeichnet, per Tab aber immer erreichbar
		hexBox.visible = true;
		hexBox.clip(y + 2, y + panelH - 2);
		hexBox.setPosition(x + 36, cy);
		cy += 20;

		// Zurücksetzen
		boolean hov = Draw.inside(mx, my, x + 8, cy, w - 16, 14);
		Draw.roundedRect(g, x + 8, cy, w - 16, 14, 4, hov ? 0xFF3A3A3A : Theme.ELEVATED);
		g.centeredText(font, T.tr("hud.reset"), x + w / 2, cy + 3, Theme.TEXT_DIM);
		hits.add(new Hit(x + 8, cy, w - 16, 14, () -> {
			selected.reset();
			syncHexBox();
		}));
		cy += 22;
		g.disableScissor();
		panelContentH = cy - (y - (int) panelScroll);
		panelBar.update(x + w - 1, y + 6, panelH - 12, fullH, panelH);
	}

	private int toggleRow(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, String label, boolean value, Runnable toggle) {
		g.text(font, label, x + 10, y + 3, Theme.TEXT_DIM, false);
		int tx = x + w - 10 - 24;
		Draw.roundedRect(g, tx, y + 1, 24, 12, 6, value ? Theme.ACCENT : 0xFF535353);
		Draw.roundedRect(g, value ? tx + 13 : tx + 1, y + 2, 10, 10, 5, Theme.TEXT);
		if (Draw.inside(mx, my, x + 6, y - 1, w - 12, 16)) g.requestCursor(CursorTypes.POINTING_HAND);
		hits.add(new Hit(x + 6, y - 1, w - 12, 16, toggle));
		return y + 18;
	}

	private int sliderRow(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, String label, String valueText,
						  float min, float max, Supplier<Float> get, Consumer<Float> set) {
		g.text(font, label, x + 10, y, Theme.TEXT_DIM, false);
		g.text(font, valueText, x + w - 10 - font.width(valueText), y, Theme.TEXT, false);
		int sx = x + 10, sy = y + 13, sw = w - 20;
		Slider s = new Slider(sx, sy, sw, min, max, get, set);
		sliders.add(s);
		boolean act = activeSlider != null && activeSlider.y == sy;
		boolean hov = s.over(mx, my) || act;
		float t = (get.get() - min) / (max - min);
		Draw.roundedRect(g, sx, sy, sw, 4, 2, Theme.TRACK_BG);
		int fw = Math.max(4, Math.round(sw * t));
		Draw.roundedRect(g, sx, sy, fw, 4, 2, hov ? Theme.ACCENT : Theme.TEXT);
		Draw.roundedRect(g, sx + fw - 4, sy - 2, 8, 8, 4, Theme.TEXT);
		if (hov) g.requestCursor(CursorTypes.POINTING_HAND);
		return y + 26;
	}

	private void select(Element e) {
		if (selected != e) {
			panelScroll = 0;
			panelContentH = 0;
		}
		selected = e;
		colorProp = 0;
		syncHexBox();
	}

	// ------------------------------------------------------------------ Eingabe

	/** Klick ins Eigenschaften-Panel: Regler oder eines der Panel-Elemente dieses Frames. */
	private boolean clickPanel(double mx, double my) {
		if (selected == null) return false;
		for (Slider s : sliders) {
			if (s.over(mx, my)) {
				activeSlider = s;
				s.drag(mx);
				return true;
			}
		}
		for (Hit h : List.copyOf(hits)) {
			if (Draw.inside(mx, my, h.x, h.y, h.w, h.h)) {
				h.action.run();
				return true;
			}
		}
		return true; // Panel-Hintergrund: nichts dahinter verschieben
	}

	/** Klick auf ein HUD-Element in der Vorschau → auswählen und Ziehen beginnen (oberstes zuerst). */
	private boolean grabElement(double mx, double my) {
		for (int i = elements.size() - 1; i >= 0; i--) {
			Element e = elements.get(i);
			int[] p = pos(e);
			if (Draw.inside(mx, my, p[0], p[1], e.w(), e.h())) {
				select(e);
				dragging = e;
				grabDx = mx - p[0];
				grabDy = my - p[1];
				return true;
			}
		}
		return false;
	}

	private void dragElement(double mx, double my, boolean free) {
		if (dragging == null) return;
		HudElementConfig c = dragging.cfg();
		int ew = dragging.w(), eh = dragging.h();
		double left = mx - grabDx, top = my - grabDy;
		// An Mitte und Rändern einrasten (Shift = frei)
		snapX = snapY = false;
		if (!free) {
			if (Math.abs(left + ew / 2.0 - width / 2.0) < SNAP) { left = width / 2.0 - ew / 2.0; snapX = true; }
			if (Math.abs(top + eh / 2.0 - height / 2.0) < SNAP) { top = height / 2.0 - eh / 2.0; snapY = true; }
			if (left < SNAP) left = 0;
			if (top < SNAP) top = 0;
			if (width - (left + ew) < SNAP) left = width - ew;
			if (height - (top + eh) < SNAP) top = height - eh;
		}
		c.x = width > ew ? (float) Math.max(0, Math.min(1, left / (width - ew))) : 0;
		c.y = height > eh ? (float) Math.max(0, Math.min(1, top / (height - eh))) : 0;
	}

	/** Mausrad über einem Element → Größe ändern. */
	private boolean scaleElement(double mx, double my, double amount) {
		for (Element e : elements) {
			int[] p = pos(e);
			if (Draw.inside(mx, my, p[0], p[1], e.w(), e.h())) {
				HudElementConfig c = e.cfg();
				c.scale = Math.max(0.5f, Math.min(2.5f, Math.round((c.scale + (float) amount * 0.05f) * 20f) / 20f));
				select(e);
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		boolean handled = super.mouseClicked(event, doubleClick);
		InputDebug.result(this, event, handled);
		return handled;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// Panel scrollen: Bild auf/ab, Pos1/Ende immer; Pfeil hoch/runter nur mit der Maus über dem Panel
		// (sonst verschieben die Pfeiltasten wie bisher das gewählte Element um 1 Pixel)
		if (selected != null && !hexBox.isFocused()) {
			boolean overPanel = Draw.inside(lastMouseX, lastMouseY, panelX, panelY, PANEL_W, panelH);
			if (panelBar.handleKey(event, overPanel)) return true;
		}
		// Feinjustierung mit Pfeiltasten (1 Pixel)
		if (selected != null && !hexBox.isFocused()) {
			int dx = 0, dy = 0;
			switch (event.key()) {
				case InputConstants.KEY_LEFT -> dx = -1;
				case InputConstants.KEY_RIGHT -> dx = 1;
				case InputConstants.KEY_UP -> dy = -1;
				case InputConstants.KEY_DOWN -> dy = 1;
				default -> {
				}
			}
			if (dx != 0 || dy != 0) {
				HudElementConfig c = selected.cfg();
				int fw = width - selected.w(), fh = height - selected.h();
				if (fw > 0) c.x = Math.max(0, Math.min(1, c.x + dx / (float) fw));
				if (fh > 0) c.y = Math.max(0, Math.min(1, c.y + dy / (float) fh));
				return true;
			}
		}
		return super.keyPressed(event);
	}

	/** Hex-Feld per Tab fokussiert → ins Bild scrollen. */
	@Override
	public void setFocused(net.minecraft.client.gui.components.events.GuiEventListener listener) {
		super.setFocused(listener);
		if (listener == hexBox && panelBar != null) {
			panelBar.ensureVisible(hexBox.getY(), hexBox.getBottom(), panelY + 2, panelY + panelH - 2);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
