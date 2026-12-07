package de.luckytunes.ui;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import de.luckytunes.LuckyTunesClient;
import de.luckytunes.T;
import de.luckytunes.media.WindowsMediaBridge;
import de.luckytunes.config.LuckyTunesConfig;
import de.luckytunes.hud.HudRenderer;
import de.luckytunes.lyrics.Lyrics;
import de.luckytunes.lyrics.LyricsService;
import de.luckytunes.spotify.Library;
import de.luckytunes.spotify.PlaybackState;
import de.luckytunes.spotify.PlaylistItem;
import de.luckytunes.spotify.SpotifyException;
import de.luckytunes.spotify.SpotifyService;
import de.luckytunes.spotify.SpotifyService.Status;
import de.luckytunes.spotify.TrackItem;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Das Spotify-Menü: Seitenleiste (Lieblingssongs, Suche, Playlists), Titelliste und
 * Player-Leiste mit Cover, Steuerung, Fortschritt und Lautstärke.
 */
public class SpotifyScreen extends Screen {
	private enum View { LIKED, SEARCH, PLAYLIST, LYRICS }

	private static final int ROW_H = 22;
	private static final int SIDE_ROW_H = 18;
	private static final int PLAYER_H = 54;

	// Playlists bleiben zwischen zwei Menü-Aufrufen erhalten → sofort sichtbar
	private static volatile List<PlaylistItem> cachedPlaylists;

	private final List<FlatButton> buttons = new ArrayList<>();
	private FlatButton setupBtn, loginBtn, cancelBtn, logoutBtn, settingsBtn, hudBtn, playAllBtn, moreBtn;
	// Unsichtbare Vanilla-Buttons über selbst gezeichneten Elementen (Seitenleiste, Player-Knöpfe)
	private FlatButton navLikedBtn, navSearchBtn, navLyricsBtn, prevBtn, playBtn, nextBtn;
	// Vanilla-Widgets für Listen und Regler
	private final List<InputArea> areas = new ArrayList<>();
	private InputArea sideArea, mainArea, seekArea, volumeArea;
	private int seekX, seekW;
	// Sichtbare Scrollleisten (Vanilla-Widgets)
	private ScrollBar sideBar, listBar, lyricsBar;
	private int lastMouseX, lastMouseY;
	private int listViewTop, listViewBottom;
	private EditBox searchBox;

	private View view = View.LIKED;
	private PlaylistItem selectedPlaylist;
	private volatile List<TrackItem> tracks = List.of();
	private volatile int nextOffset = -1;
	private volatile boolean loading;
	private volatile boolean tracksUnavailable;
	private volatile T.Msg listError;
	private volatile boolean playlistsLoading;
	private int generation;
	private String lastSearch = "";
	private long searchTypedAt;

	private double sideScroll, mainScroll;
	private double lyricsScroll = -1;
	private boolean lyricsManualScroll;
	private long lyricsManualAt;
	private boolean draggingVolume;
	private int dragVolume = -1;
	private long lastVolumeSent;

	public SpotifyScreen() {
		super(Component.translatable("luckytunes.menu.title"));
	}

	// ------------------------------------------------------------------ Layout

	private int pw() { return Math.min(560, width - 16); }
	private int ph() { return Math.min(340, height - 16); }
	private int px() { return (width - pw()) / 2; }
	private int py() { return (height - ph()) / 2; }
	private int sideW() { return Math.max(100, Math.min(140, pw() / 4)); }
	private int bodyTop() { return py() + 30; }
	private int bodyBottom() { return py() + ph() - PLAYER_H - 10; }
	private int mainX() { return px() + 8 + sideW() + 8; }
	private int mainW() { return px() + pw() - 8 - mainX(); }

	@Override
	protected void init() {
		buttons.clear();
		SpotifyService svc = SpotifyService.get();
		setupBtn = add(new FlatButton(T.tr("menu.advanced.setup"), FlatButton.Style.SECONDARY,
				() -> minecraft.gui.setScreen(new SettingsScreen(this))));
		loginBtn = add(new FlatButton(T.tr("menu.login"), FlatButton.Style.PRIMARY, svc::login));
		cancelBtn = add(new FlatButton(T.tr("menu.cancel"), FlatButton.Style.SECONDARY, svc::cancelLogin));
		logoutBtn = add(new FlatButton(T.tr("menu.logout"), FlatButton.Style.GHOST, () -> {
			svc.logout();
			cachedPlaylists = null;
			tracks = List.of();
		}));
		settingsBtn = add(new FlatButton(T.tr("menu.settings"), FlatButton.Style.GHOST,
				() -> minecraft.gui.setScreen(new SettingsScreen(this))));
		hudBtn = add(new FlatButton(T.tr("menu.hud"), FlatButton.Style.GHOST,
				() -> minecraft.gui.setScreen(new HudEditorScreen(this))));
		playAllBtn = add(new FlatButton(T.tr("menu.play_all"), FlatButton.Style.PRIMARY, this::playAll));
		moreBtn = add(new FlatButton(T.tr("menu.more"), FlatButton.Style.SECONDARY, this::loadMore));
		navLikedBtn = add(new FlatButton(T.tr("menu.nav.liked"), FlatButton.Style.HITBOX, this::openLiked));
		navSearchBtn = add(new FlatButton(T.tr("menu.nav.search"), FlatButton.Style.HITBOX, this::openSearch));
		navLyricsBtn = add(new FlatButton(T.tr("menu.nav.lyrics"), FlatButton.Style.HITBOX, this::openLyrics));
		prevBtn = add(new FlatButton(T.tr("player.previous"), FlatButton.Style.HITBOX, svc::previous));
		playBtn = add(new FlatButton(T.tr("player.play_pause"), FlatButton.Style.HITBOX, svc::togglePlay));
		nextBtn = add(new FlatButton(T.tr("player.next"), FlatButton.Style.HITBOX, svc::next));

		searchBox = new EditBox(font, 0, 0, 200, 16, Component.translatable("luckytunes.menu.nav.search"));
		searchBox.setMaxLength(100);
		searchBox.setHint(Component.translatable("luckytunes.menu.search.hint").withColor(Theme.TEXT_MUTED));
		searchBox.setValue(lastSearch);
		searchBox.setResponder(s -> searchTypedAt = System.currentTimeMillis());
		searchBox.visible = false;
		addRenderableWidget(searchBox);

		// Scrollleisten vor den Bereichen, damit sie bei Klicks Vorrang haben
		sideBar = addRenderableWidget(new ScrollBar("menu.playlists", SIDE_ROW_H, SIDE_ROW_H * 2,
				() -> sideScroll, v -> sideScroll = v));
		listBar = addRenderableWidget(new ScrollBar("menu.tracks", ROW_H, ROW_H * 2,
				() -> mainScroll, v -> mainScroll = v));
		lyricsBar = addRenderableWidget(new ScrollBar("menu.lyrics", 13, 26, () -> lyricsScroll, v -> {
			lyricsScroll = v;
			lyricsManualScroll = true; // Auto-Mitlaufen kurz pausieren
			lyricsManualAt = System.currentTimeMillis();
		}));

		// Bereiche zuletzt: Buttons und Suchfeld darüber haben bei Klicks Vorrang
		areas.clear();
		seekArea = area(new InputArea("menu.seek", (mx, my, e) -> clickSeek(mx)));
		volumeArea = area(new InputArea("menu.volume", new InputArea.Handler() {
			@Override
			public boolean click(double mx, double my, MouseButtonEvent event) {
				draggingVolume = true;
				updateVolumeDrag(mx, false);
				return true;
			}

			@Override
			public void drag(double mx, double my, MouseButtonEvent event) {
				updateVolumeDrag(mx, false);
			}

			@Override
			public void release(double mx, double my) {
				updateVolumeDrag(mx, true);
				draggingVolume = false;
				dragVolume = -1;
			}
		}));
		sideArea = area(new InputArea("menu.sidebar", new InputArea.Handler() {
			@Override
			public boolean click(double mx, double my, MouseButtonEvent event) {
				return clickSidebar(my);
			}

			@Override
			public boolean scroll(double mx, double my, double amount) {
				sideScroll -= amount * SIDE_ROW_H * 2;
				return true;
			}
		}));
		mainArea = area(new InputArea("menu.list", new InputArea.Handler() {
			@Override
			public boolean click(double mx, double my, MouseButtonEvent event) {
				return clickMain(mx, my);
			}

			@Override
			public boolean scroll(double mx, double my, double amount) {
				scrollMain(amount);
				return true;
			}
		}));
		moreBtn.scrollParent = mainArea;
		playAllBtn.scrollParent = mainArea;
		navLikedBtn.scrollParent = navSearchBtn.scrollParent = navLyricsBtn.scrollParent = sideArea;

		svc.setMenuOpen(true);
		if (svc.isLoggedIn()) {
			refreshPlaylists();
			if (tracks.isEmpty() && view == View.LIKED) openLiked();
		}
	}

	private FlatButton add(FlatButton b) {
		buttons.add(b);
		return addRenderableWidget(b); // echtes Widget: Minecraft verteilt die Klicks
	}

	private InputArea area(InputArea a) {
		areas.add(a);
		return addRenderableWidget(a);
	}

	@Override
	public void tick() {
		// Suche automatisch kurz nach dem Tippen starten
		if (view == View.SEARCH && searchTypedAt > 0 && System.currentTimeMillis() - searchTypedAt > 600) {
			searchTypedAt = 0;
			runSearch();
		}
	}

	// ------------------------------------------------------------------ Daten laden

	private void refreshPlaylists() {
		if (playlistsLoading) return;
		playlistsLoading = true;
		SpotifyService.get().library().playlists(0).whenComplete((page, ex) -> {
			playlistsLoading = false;
			if (page != null) cachedPlaylists = page.items();
		});
	}

	private void openLiked() {
		view = View.LIKED;
		selectedPlaylist = null;
		startList(SpotifyService.get().library().savedTracks(0));
	}

	private void openSearch() {
		view = View.SEARCH;
		selectedPlaylist = null;
		tracks = List.of();
		nextOffset = -1;
		listError = null;
		tracksUnavailable = false;
		mainScroll = 0;
		setFocused(searchBox);
		searchBox.setFocused(true);
		if (!searchBox.getValue().isBlank()) runSearch();
	}

	private void openLyrics() {
		view = View.LYRICS;
		selectedPlaylist = null;
		lyricsScroll = -1;
		lyricsManualScroll = false;
	}

	private void openPlaylist(PlaylistItem p) {
		view = View.PLAYLIST;
		selectedPlaylist = p;
		int gen = ++generation;
		prepareList();
		SpotifyService.get().library().playlistTracks(p.id(), 0).whenComplete((res, ex) -> {
			if (gen != generation) return;
			loading = false;
			if (ex != null) {
				listError = SpotifyException.describe(ex);
				return;
			}
			tracksUnavailable = !res.available();
			tracks = res.page().items();
			nextOffset = res.page().nextOffset();
		});
	}

	private void runSearch() {
		String q = searchBox.getValue().trim();
		lastSearch = q;
		if (q.isEmpty()) {
			tracks = List.of();
			return;
		}
		startList(SpotifyService.get().library().search(q, 0));
	}

	private void prepareList() {
		tracks = List.of();
		nextOffset = -1;
		listError = null;
		tracksUnavailable = false;
		loading = true;
		mainScroll = 0;
	}

	private void startList(CompletableFuture<Library.Page<TrackItem>> future) {
		int gen = ++generation;
		prepareList();
		future.whenComplete((page, ex) -> {
			if (gen != generation) return;
			loading = false;
			if (ex != null) {
				listError = SpotifyException.describe(ex);
				return;
			}
			tracks = page.items();
			nextOffset = page.nextOffset();
		});
	}

	private void loadMore() {
		if (loading || nextOffset < 0) return;
		Library lib = SpotifyService.get().library();
		int gen = generation;
		int off = nextOffset;
		loading = true;
		CompletableFuture<Library.Page<TrackItem>> f = switch (view) {
			case LIKED -> lib.savedTracks(off);
			case SEARCH -> lib.search(lastSearch, off);
			case PLAYLIST -> lib.playlistTracks(selectedPlaylist.id(), off).thenApply(Library.PlaylistTracks::page);
			case LYRICS -> CompletableFuture.completedFuture(new Library.Page<TrackItem>(List.of(), -1, 0));
		};
		f.whenComplete((page, ex) -> {
			if (gen != generation) return;
			loading = false;
			if (page != null) {
				List<TrackItem> all = new ArrayList<>(tracks);
				all.addAll(page.items());
				tracks = all;
				nextOffset = page.nextOffset();
			}
		});
	}

	// ------------------------------------------------------------------ Abspielen

	private void playAll() {
		SpotifyService svc = SpotifyService.get();
		if (view == View.PLAYLIST && selectedPlaylist != null) {
			svc.playInContext(selectedPlaylist.uri(), null);
		} else if (view == View.LIKED && svc.likedSongsContext() != null) {
			svc.playInContext(svc.likedSongsContext(), null);
		} else if (!tracks.isEmpty()) {
			playIndex(0);
		}
	}

	private void playIndex(int i) {
		List<TrackItem> list = tracks;
		if (i < 0 || i >= list.size()) return;
		TrackItem t = list.get(i);
		SpotifyService svc = SpotifyService.get();
		switch (view) {
			case PLAYLIST -> svc.playInContext(selectedPlaylist.uri(), t.uri());
			case LIKED -> {
				String ctx = svc.likedSongsContext();
				if (ctx != null) svc.playInContext(ctx, t.uri());
				else svc.playTracks(list.stream().map(TrackItem::uri).toList(), i);
			}
			case SEARCH -> svc.playTracks(List.of(t.uri()), 0);
			case LYRICS -> {
			}
		}
	}

	// ------------------------------------------------------------------ Zeichnen

	/** Das ganze Panel wird als "Hintergrund" gezeichnet, damit Vanilla-Widgets darüber liegen. */
	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractBackground(g, mouseX, mouseY, delta);
		SpotifyService svc = SpotifyService.get();
		Status status = svc.status();
		int x = px(), y = py(), w = pw(), h = ph();

		for (FlatButton b : buttons) b.visible = false;
		for (InputArea a : areas) a.visible = false;
		sideBar.hide();
		listBar.hide();
		lyricsBar.hide();
		searchBox.visible = false;
		lastMouseX = mouseX;
		lastMouseY = mouseY;

		Draw.roundedRect(g, x, y, w, h, 12, Theme.BACKGROUND);
		renderHeader(g, svc, status, x, y, w);

		boolean library = svc.isLoggedIn() && status != Status.LOGGING_IN;
		if (library) {
			renderSidebar(g, mouseX, mouseY);
			renderMain(g, svc, mouseX, mouseY);
		} else {
			renderStatusBody(g, svc, status, x, bodyTop(), w, bodyBottom() - bodyTop());
		}
		renderPlayer(g, svc, mouseX, mouseY, x + 8, y + h - PLAYER_H - 6, w - 16, PLAYER_H);
	}

	private void renderHeader(GuiGraphicsExtractor g, SpotifyService svc, Status status, int x, int y, int w) {
		Draw.roundedRect(g, x + 12, y + 11, 9, 9, 4, Theme.ACCENT);
		g.text(font, "LuckyTunes", x + 26, y + 12, Theme.TEXT, false);

		int rx = x + w - 10;
		if (svc.isLoggedIn() && status != Status.LOGGING_IN) rx = showRight(logoutBtn, rx, y + 7);
		rx = showRight(settingsBtn, rx, y + 7);
		rx = showRight(hudBtn, rx, y + 7) - 4;

		String label;
		int color = Theme.TEXT_MUTED;
		if (status == Status.CONNECTED) {
			label = "● " + Privacy.accountName(svc.userName());
			color = Theme.ACCENT;
		} else if (status == Status.LOGGING_IN) {
			label = T.tr("menu.status.logging_in");
		} else if (svc.usingFallback() || (!svc.isLoggedIn() && SpotifyService.windowsModeActive())) {
			label = T.tr("menu.status.windows");
			color = 0xFFE8A33D;
		} else if (svc.isLoggedIn()) {
			label = T.tr("menu.status.waiting");
		} else {
			label = T.tr("menu.status.not_connected");
		}
		int maxW = rx - (x + 26 + font.width("LuckyTunes") + 10);
		label = Draw.ellipsize(font, label, Math.max(20, maxW));
		g.text(font, label, rx - font.width(label), y + 12, color, false);
	}

	/** Button rechtsbündig mit Breite passend zum (übersetzten) Text; gibt die neue rechte Kante zurück. */
	private int showRight(FlatButton b, int right, int y) {
		int bw = font.width(b.label) + 14;
		show(b, right - bw, y, bw, 16);
		return right - bw - 2;
	}

	private void renderStatusBody(GuiGraphicsExtractor g, SpotifyService svc, Status status, int x, int top, int w, int h) {
		int cx = x + w / 2, cy = top + h / 2;
		int textW = Math.min(360, w - 40);
		int contentBottom;
		if (status == Status.LOGGING_IN) {
			int ty = centeredParagraph(g, T.tr("menu.logging_in.1"), cx, cy - 26, textW, Theme.TEXT);
			ty = centeredParagraph(g, T.tr("menu.logging_in.2"), cx, ty + 2, textW, Theme.TEXT_DIM);
			show(cancelBtn, cx - 50, ty + 8, 100, 18);
			contentBottom = ty + 26;
		} else {
			String title, text;
			int titleColor = Theme.TEXT;
			if (SpotifyService.windowsModeActive()) {
				title = T.tr("menu.basic.title");
				text = T.tr("menu.basic.text");
				titleColor = Theme.ACCENT;
			} else if (WindowsMediaBridge.SUPPORTED) {
				title = T.tr("menu.windows_off.title");
				text = T.tr("menu.windows_off.text");
			} else {
				title = T.tr("menu.nowin.title");
				text = T.tr("menu.nowin.text");
				titleColor = 0xFFE8A33D;
			}
			int ty = top + 14;
			ty = centeredParagraph(g, title, cx, ty, textW, titleColor);
			ty = centeredParagraph(g, text, cx, ty + 4, textW, Theme.TEXT_DIM);
			FlatButton b = LuckyTunesConfig.get().hasClientId() ? loginBtn : setupBtn;
			int bw = Math.min(textW, font.width(b.label) + 24);
			show(b, cx - bw / 2, ty + 8, bw, 20);
			contentBottom = ty + 28;
		}
		// Im Windows-Modus (ohne Login) trotzdem Lyrics zeigen
		Lyrics l = LyricsService.get().lyrics();
		PlaybackState p = svc.playback();
		if (svc.usingFallback() && p != null && l != null && l.synced() && !l.lines().isEmpty()
				&& LyricsService.get().state() == LyricsService.State.READY && status != Status.LOGGING_IN
				&& top + h - 58 > contentBottom + 4) { // nur zeigen, wenn genug Platz ist (kleine Fenster / große GUI-Skala)
			LuckyTunesConfig.LyricsHud c = LuckyTunesConfig.get().lyricsHud;
			int idx = LyricsService.get().currentIndex(p.positionMs());
			float oldScale = c.scale;
			int oldLines = c.lines;
			c.scale = 1f;
			c.lines = 3;
			HudRenderer.drawLyrics(g, font, c, cx - HudRenderer.LYRICS_W / 2, top + h - 58,
					l.textAt(idx - 1), l.textAt(idx), l.textAt(idx + 1), idx < 0, LyricsService.get().lineTransition());
			c.scale = oldScale;
			c.lines = oldLines;
		}
	}

	private void renderLyricsView(GuiGraphicsExtractor g, SpotifyService svc, int mx, int my, int x, int top, int w, int bottom) {
		PlaybackState p = svc.playback();
		LyricsService ls = LyricsService.get();
		Lyrics l = ls.lyrics();
		g.text(font, T.tr("menu.nav.lyrics"), x + 10, top + 10, Theme.TEXT, false);
		String src = T.tr("menu.lyrics.source");
		g.text(font, src, x + w - 10 - font.width(src), top + 10, Theme.TEXT_MUTED, false);
		int listTop = top + 26, listBottom = bottom - 6;
		g.fill(x + 8, listTop - 3, x + w - 8, listTop - 2, Theme.PANEL_HOVER);
		int cx = x + w / 2;
		if (p == null) {
			g.centeredText(font, T.tr("menu.lyrics.nothing"), cx, listTop + 30, Theme.TEXT_MUTED);
			return;
		}
		switch (ls.state()) {
			case LOADING -> { g.centeredText(font, T.tr("menu.lyrics.loading"), cx, listTop + 30, Theme.TEXT_MUTED); return; }
			case NOT_FOUND, NONE -> { g.centeredText(font, T.tr("menu.lyrics.not_found"), cx, listTop + 30, Theme.TEXT_MUTED); return; }
			case ERROR -> { g.centeredText(font, T.tr("menu.lyrics.error"), cx, listTop + 30, Theme.ERROR); return; }
			default -> {
			}
		}
		if (l == null) return;
		if (l.instrumental()) {
			g.centeredText(font, "♪ " + T.tr("menu.lyrics.instrumental") + " ♪", cx, listTop + 30, Theme.TEXT_DIM);
			return;
		}
		int lineH = 13;
		int idx = l.synced() ? ls.currentIndex(p.positionMs()) : -1;
		int viewH = listBottom - listTop;
		int contentH = l.lines().size() * lineH;
		int maxScroll = Math.max(0, contentH - viewH);
		if (lyricsManualScroll && System.currentTimeMillis() - lyricsManualAt > 4000) lyricsManualScroll = false;
		if (l.synced() && !lyricsManualScroll) {
			// Aktuelle Zeile weich in die Mitte scrollen
			double target = Math.max(0, Math.min(maxScroll, idx * lineH - viewH / 2.0 + lineH));
			lyricsScroll = lyricsScroll < 0 ? target : lyricsScroll + (target - lyricsScroll) * 0.15;
		}
		lyricsScroll = Math.max(0, Math.min(maxScroll, Math.max(0, lyricsScroll)));
		lyricsBar.update(x + w - 1, listTop, viewH, contentH, viewH);
		g.enableScissor(x, listTop, x + w, listBottom);
		int y = listTop + 4 - (int) lyricsScroll;
		boolean canSeek = p.source() == PlaybackState.Source.SPOTIFY_API && l.synced();
		for (int i = 0; i < l.lines().size(); i++) {
			if (y + lineH >= listTop && y <= listBottom) {
				Lyrics.Line line = l.lines().get(i);
				String t = line.text().isEmpty() ? "♪" : line.text();
				int color;
				if (!l.synced()) color = Theme.TEXT_DIM;
				else if (i == idx) color = Theme.TEXT;
				else if (i < idx) color = Theme.TEXT_MUTED;
				else color = 0xFF9A9A9A;
				boolean hover = canSeek && my >= listTop && my < listBottom && Draw.inside(mx, my, x + 4, y - 2, w - 8, lineH);
				if (hover) {
					Draw.roundedRect(g, x + 4, y - 2, w - 8, lineH, 4, 0xFF242424);
					g.requestCursor(CursorTypes.POINTING_HAND);
				}
				if (i == idx) {
					int tw = Math.min(font.width(t), w - 24);
					Draw.roundedRect(g, cx - tw / 2 - 6, y - 2, tw + 12, lineH, 4, 0x331DB954);
				}
				g.centeredText(font, Draw.ellipsize(font, t, w - 24), cx, y + 1, i == idx ? Theme.ACCENT_HOVER : color);
			}
			y += lineH;
		}
		g.disableScissor();
		if (!l.synced()) {
			g.text(font, T.tr("menu.lyrics.unsynced"), x + 10, bottom - 14, Theme.TEXT_MUTED, false);
		}
	}

	private int centeredParagraph(GuiGraphicsExtractor g, String text, int cx, int y, int w, int color) {
		for (net.minecraft.util.FormattedCharSequence line : font.split(Component.literal(text), w)) {
			g.centeredText(font, line, cx, y, color);
			y += 10;
		}
		return y;
	}

	private void renderSidebar(GuiGraphicsExtractor g, int mx, int my) {
		int x = px() + 8, top = bodyTop(), w = sideW(), bottom = bodyBottom();
		Draw.roundedRect(g, x, top, w, bottom - top, 8, Theme.PANEL);
		sideArea.at(x, top, w, bottom - top);

		int y = top + 6;
		y = navItem(g, navLikedBtn, "♥  " + T.tr("menu.nav.liked"), view == View.LIKED, x, y, w, mx, my);
		y = navItem(g, navSearchBtn, "⌕  " + T.tr("menu.nav.search"), view == View.SEARCH, x, y, w, mx, my);
		y = navItem(g, navLyricsBtn, "♫  " + T.tr("menu.nav.lyrics"), view == View.LYRICS, x, y, w, mx, my);
		y += 4;
		g.text(font, T.tr("menu.nav.playlists"), x + 8, y, Theme.TEXT_MUTED, false);
		y += 12;
		g.fill(x + 6, y - 2, x + w - 6, y - 1, Theme.PANEL_HOVER);

		int listTop = y;
		List<PlaylistItem> pls = cachedPlaylists;
		g.enableScissor(x, listTop, x + w, bottom - 4);
		if (pls == null) {
			g.text(font, playlistsLoading ? T.tr("menu.loading") : "–", x + 8, listTop + 4, Theme.TEXT_MUTED, false);
		} else if (pls.isEmpty()) {
			g.text(font, T.tr("menu.playlists.none"), x + 8, listTop + 4, Theme.TEXT_MUTED, false);
		} else {
			int maxScroll = Math.max(0, pls.size() * SIDE_ROW_H - (bottom - 4 - listTop));
			sideScroll = Math.max(0, Math.min(maxScroll, sideScroll));
			sideBar.update(x + w - 1, listTop, bottom - 4 - listTop, pls.size() * SIDE_ROW_H, bottom - 4 - listTop);
			int ry = listTop - (int) sideScroll;
			for (PlaylistItem p : pls) {
				if (ry + SIDE_ROW_H >= listTop && ry <= bottom) {
					boolean sel = selectedPlaylist != null && selectedPlaylist.id().equals(p.id()) && view == View.PLAYLIST;
					boolean hover = Draw.inside(mx, my, x + 4, ry, w - 8, SIDE_ROW_H) && my >= listTop && my < bottom - 4;
					if (sel || hover) {
						Draw.roundedRect(g, x + 4, ry, w - 8, SIDE_ROW_H, 4, sel ? Theme.ELEVATED : 0xFF202020);
						if (hover) g.requestCursor(CursorTypes.POINTING_HAND);
					}
					String url = Privacy.playlistImage(p);
					Identifier img = url == null ? null : CoverCache.get(url, 32); // null → neutrales Symbol
					Draw.cover(g, font, img, x + 7, ry + 2, 14, 0);
					g.text(font, Draw.ellipsize(font, Privacy.playlistName(p, pls), w - 34), x + 25, ry + 5, sel ? Theme.ACCENT : Theme.TEXT_DIM, false);
				}
				ry += SIDE_ROW_H;
			}
		}
		g.disableScissor();
	}

	private int navItem(GuiGraphicsExtractor g, FlatButton hitbox, String label, boolean active, int x, int y, int w, int mx, int my) {
		show(hitbox, x + 4, y, w - 8, SIDE_ROW_H);
		boolean hover = Draw.inside(mx, my, x + 4, y, w - 8, SIDE_ROW_H);
		if (active || hover) {
			Draw.roundedRect(g, x + 4, y, w - 8, SIDE_ROW_H, 4, active ? Theme.ELEVATED : 0xFF202020);
			if (hover) g.requestCursor(CursorTypes.POINTING_HAND);
		}
		g.text(font, label, x + 10, y + 5, active ? Theme.TEXT : Theme.TEXT_DIM, false);
		return y + SIDE_ROW_H + 2;
	}

	private void renderMain(GuiGraphicsExtractor g, SpotifyService svc, int mx, int my) {
		int x = mainX(), top = bodyTop(), w = mainW(), bottom = bodyBottom();
		Draw.roundedRect(g, x, top, w, bottom - top, 8, Theme.PANEL);
		mainArea.at(x, top, w, bottom - top);
		if (view == View.LYRICS) {
			renderLyricsView(g, svc, mx, my, x, top, w, bottom);
			return;
		}

		// Kopfbereich der Ansicht
		int hy = top + 8;
		String title = switch (view) {
			case LYRICS -> T.tr("menu.nav.lyrics");
			case LIKED -> T.tr("menu.nav.liked");
			case SEARCH -> T.tr("menu.nav.search");
			case PLAYLIST -> selectedPlaylist != null ? Privacy.playlistName(selectedPlaylist, cachedPlaylists) : T.tr("menu.playlist");
		};
		if (view == View.SEARCH) {
			searchBox.visible = true;
			searchBox.setPosition(x + 10, hy - 2);
			searchBox.setWidth(w - 20);
		} else {
			g.text(font, Draw.ellipsize(font, title, w - 110), x + 10, hy + 2, Theme.TEXT, false);
			String owner = selectedPlaylist != null ? Privacy.playlistOwner(selectedPlaylist) : "";
			String sub = view == View.PLAYLIST && !owner.isEmpty()
					? T.tr("menu.by", owner) : (tracks.isEmpty() ? "" : T.tr("menu.songs", tracks.size() + (nextOffset >= 0 ? "+" : "")));
			g.text(font, Draw.ellipsize(font, sub, w - 110), x + 10, hy + 13, Theme.TEXT_MUTED, false);
			show(playAllBtn, x + w - 10 - 80, hy, 80, 18);
		}

		int listTop = top + 34;
		int listBottom = bottom - 4;
		g.fill(x + 8, listTop - 3, x + w - 8, listTop - 2, Theme.PANEL_HOVER);

		List<TrackItem> list = tracks;
		T.Msg err = listError;
		if (err != null) {
			centeredParagraph(g, err.text(), x + w / 2, listTop + 20, w - 30, Theme.ERROR);
			return;
		}
		if (tracksUnavailable) {
			int ty = centeredParagraph(g, T.tr("menu.playlist.locked"), x + w / 2, listTop + 16, w - 30, Theme.TEXT_DIM);
			centeredParagraph(g, T.tr("menu.playlist.locked_hint"), x + w / 2, ty + 6, w - 30, Theme.TEXT_MUTED);
			return;
		}
		if (list.isEmpty()) {
			String msg = loading ? T.tr("menu.loading") : view == View.SEARCH
					? (lastSearch.isEmpty() ? T.tr("menu.search.empty") : T.tr("menu.search.none")) : T.tr("menu.list.empty");
			g.centeredText(font, msg, x + w / 2, listTop + 20, Theme.TEXT_MUTED);
			return;
		}

		PlaybackState now = svc.playback();
		String nowUri = now != null ? now.uri() : "";
		int footer = nextOffset >= 0 ? 26 : 0;
		int contentH = list.size() * ROW_H + footer;
		int maxScroll = Math.max(0, contentH - (listBottom - listTop));
		mainScroll = Math.max(0, Math.min(maxScroll, mainScroll));
		listBar.update(x + w - 1, listTop, listBottom - listTop, contentH, listBottom - listTop);
		listViewTop = listTop;
		listViewBottom = listBottom;
		// Automatisch nachladen, wenn fast unten
		if (nextOffset >= 0 && !loading && mainScroll >= maxScroll - ROW_H * 3 && maxScroll > 0) loadMore();

		g.enableScissor(x, listTop, x + w, listBottom);
		int ry = listTop - (int) mainScroll;
		for (int i = 0; i < list.size(); i++) {
			if (ry + ROW_H >= listTop && ry <= listBottom) {
				TrackItem t = list.get(i);
				boolean hover = my >= listTop && my < listBottom && Draw.inside(mx, my, x + 4, ry, w - 8, ROW_H);
				boolean current = !nowUri.isEmpty() && nowUri.equals(t.uri());
				if (hover) {
					Draw.roundedRect(g, x + 4, ry, w - 8, ROW_H, 4, 0xFF242424);
					g.requestCursor(CursorTypes.POINTING_HAND);
				}
				String num = String.valueOf(i + 1);
				if (hover) Draw.playIcon(g, x + 15, ry + ROW_H / 2, 7, Theme.TEXT);
				else g.text(font, num, x + 16 - font.width(num) / 2, ry + 7, current ? Theme.ACCENT : Theme.TEXT_MUTED, false);
				Draw.cover(g, font, CoverCache.get(t.imageUrl(), 32), x + 28, ry + 2, 18, 0);
				String dur = formatTime(t.durationMs());
				int textW = w - 60 - font.width(dur) - 14;
				g.text(font, Draw.ellipsize(font, t.title(), textW), x + 52, ry + 2, current ? Theme.ACCENT : Theme.TEXT, false);
				g.text(font, Draw.ellipsize(font, t.artists(), textW), x + 52, ry + 12, Theme.TEXT_MUTED, false);
				g.text(font, dur, x + w - 12 - font.width(dur), ry + 7, Theme.TEXT_MUTED, false);
			}
			ry += ROW_H;
		}
		if (nextOffset >= 0) {
			// Immer da (für Tab), aber nur im Sichtfenster der Liste gezeichnet/anklickbar
			moreBtn.label = loading ? T.tr("menu.loading") : T.tr("menu.more");
			show(moreBtn, x + w / 2 - 50, ry + 4, 100, 16);
			moreBtn.clip(listTop, listBottom);
		}
		g.disableScissor();
	}

	private void renderPlayer(GuiGraphicsExtractor g, SpotifyService svc, int mx, int my, int x, int y, int w, int h) {
		Draw.roundedRect(g, x, y, w, h, 8, Theme.PANEL);
		PlaybackState p = svc.playback();
		boolean api = p != null && p.source() == PlaybackState.Source.SPOTIFY_API;

		// Links: Cover + Titel
		int coverSize = h - 12;
		Draw.cover(g, font, CoverCache.coverFor(p, 128), x + 6, y + 6, coverSize, Theme.PANEL);
		int infoX = x + 6 + coverSize + 8;
		int barW = Math.min(260, w / 3 + 40);
		int bx = x + w / 2 - barW / 2, by = y + h - 13;
		// Info-Spalte darf nicht in die Zeitanzeige links neben dem Fortschrittsbalken laufen
		int infoW = Math.max(30, Math.min(w / 3 - coverSize - 10, bx - 12 - font.width("00:00") - infoX));
		if (p != null) {
			g.text(font, Draw.ellipsize(font, p.title(), infoW), infoX, y + 12, Theme.TEXT, false);
			g.text(font, Draw.ellipsize(font, p.artists(), infoW), infoX, y + 24, Theme.TEXT_DIM, false);
			String dev = Privacy.deviceLine(p, api);
			g.text(font, Draw.ellipsize(font, dev, infoW), infoX, y + 36, Theme.TEXT_MUTED, false);
		} else {
			g.text(font, Draw.ellipsize(font, T.tr("player.nothing"), infoW), infoX, y + 18, Theme.TEXT_DIM, false);
			g.text(font, Draw.ellipsize(font, T.tr(svc.isLoggedIn() ? "player.hint.advanced" : "player.hint.basic"), infoW), infoX, y + 30, Theme.TEXT_MUTED, false);
		}

		// Mitte: Steuerung
		int cx = x + w / 2;
		int cy = y + 17;
		boolean canControl = p != null || svc.isLoggedIn();
		if (canControl) {
			show(prevBtn, cx - 41, cy - 11, 22, 22);
			show(playBtn, cx - 12, cy - 12, 24, 24);
			show(nextBtn, cx + 19, cy - 11, 22, 22);
		}
		controlButton(g, mx, my, cx - 30, cy, 9, canControl, 0);
		controlButton(g, mx, my, cx, cy, 12, canControl, 1);
		controlButton(g, mx, my, cx + 30, cy, 9, canControl, 2);
		boolean playing = p != null && p.playing();
		int playBg = Draw.inside(mx, my, cx - 12, cy - 12, 24, 24) && canControl ? 0xFFFFFFFF : 0xFFE6E6E6;
		Draw.roundedRect(g, cx - 12, cy - 12, 24, 24, 12, canControl ? playBg : 0xFF555555);
		if (playing) Draw.pauseIcon(g, cx, cy, 10, 0xFF000000);
		else Draw.playIcon(g, cx, cy, 10, 0xFF000000);
		Draw.prevIcon(g, cx - 30, cy, 9, canControl ? Theme.TEXT_DIM : Theme.TEXT_MUTED);
		Draw.nextIcon(g, cx + 30, cy, 9, canControl ? Theme.TEXT_DIM : Theme.TEXT_MUTED);

		// Fortschritt
		boolean seekHover = api && Draw.inside(mx, my, bx, by - 3, barW, 10);
		if (api && p.durationMs() > 0) {
			seekX = bx;
			seekW = barW;
			seekArea.at(bx, by - 3, barW, 10);
		}
		Draw.roundedRect(g, bx, by, barW, 4, 2, Theme.TRACK_BG);
		if (p != null && p.durationMs() > 0) {
			int fill = Math.max(4, (int) (barW * p.progressFraction()));
			Draw.roundedRect(g, bx, by, fill, 4, 2, seekHover ? Theme.ACCENT : Theme.TEXT);
			if (seekHover) {
				Draw.roundedRect(g, bx + fill - 4, by - 2, 8, 8, 4, Theme.TEXT);
				g.requestCursor(CursorTypes.POINTING_HAND);
			}
			String pos = formatTime(p.positionMs());
			String dur = formatTime(p.durationMs());
			g.text(font, pos, bx - 6 - font.width(pos), by - 2, Theme.TEXT_MUTED, false);
			g.text(font, dur, bx + barW + 6, by - 2, Theme.TEXT_MUTED, false);
		}

		// Rechts: Lautstärke (nur Web API)
		int vw = 70;
		int vx = x + w - 12 - vw, vy = y + h / 2 - 2;
		if (api && p.supportsVolume() && p.volumePercent() >= 0) {
			volumeArea.at(vx - 2, vy - 4, vw + 4, 12);
			int vol = draggingVolume && dragVolume >= 0 ? dragVolume : p.volumePercent();
			Draw.speakerIcon(g, vx - 18, vy - 3, Theme.TEXT_DIM, vol);
			boolean vHover = Draw.inside(mx, my, vx - 2, vy - 4, vw + 4, 12) || draggingVolume;
			Draw.roundedRect(g, vx, vy, vw, 4, 2, Theme.TRACK_BG);
			int vf = Math.max(4, vw * vol / 100);
			Draw.roundedRect(g, vx, vy, vf, 4, 2, vHover ? Theme.ACCENT : Theme.TEXT);
			if (vHover) {
				Draw.roundedRect(g, vx + vf - 4, vy - 2, 8, 8, 4, Theme.TEXT);
				g.requestCursor(CursorTypes.POINTING_HAND);
			}
		} else if (p != null && !api) {
			String hint = T.tr("player.windows_controls");
			g.text(font, hint, x + w - 12 - font.width(hint), vy - 2, Theme.TEXT_MUTED, false);
		}

		T.Msg errMsg = svc.lastError();
		if (errMsg != null) {
			String e = Draw.ellipsize(font, errMsg.text(), w - 20);
			int ew = font.width(e) + 12;
			Draw.roundedRect(g, cx - ew / 2, y - 16, ew, 13, 4, 0xEE3A1015);
			g.text(font, e, cx - ew / 2 + 6, y - 13, 0xFFFF8A8A, false);
		}
	}

	private void controlButton(GuiGraphicsExtractor g, int mx, int my, int cx, int cy, int r, boolean enabled, int kind) {
		if (!enabled || kind == 1) return;
		if (Draw.inside(mx, my, cx - r - 2, cy - r - 2, 2 * r + 4, 2 * r + 4)) {
			Draw.roundedRect(g, cx - r - 2, cy - r - 2, 2 * r + 4, 2 * r + 4, r + 2, 0x22FFFFFF);
			g.requestCursor(CursorTypes.POINTING_HAND);
		}
	}

	// ------------------------------------------------------------------ Eingabe

	/** Klick auf den Fortschrittsbalken → an diese Stelle springen (nur Erweiterter Modus). */
	private boolean clickSeek(double mx) {
		PlaybackState p = SpotifyService.get().playback();
		if (p == null || p.source() != PlaybackState.Source.SPOTIFY_API || p.durationMs() <= 0 || seekW <= 0) return false;
		SpotifyService.get().seek((long) (Math.max(0, Math.min(1, (mx - seekX) / seekW)) * p.durationMs()));
		return true;
	}

	/** Klick in die Seitenleiste unterhalb der Einträge → Playlist an dieser Zeile öffnen. */
	private boolean clickSidebar(double my) {
		int top = bodyTop(), bottom = bodyBottom();
		int ny = top + 6 + 3 * (SIDE_ROW_H + 2) + 4 + 12;
		List<PlaylistItem> pls = cachedPlaylists;
		if (pls != null && my >= ny && my < bottom - 4) {
			int idx = (int) ((my - ny + sideScroll) / SIDE_ROW_H);
			if (idx >= 0 && idx < pls.size()) openPlaylist(pls.get(idx));
		}
		return true;
	}

	/** Klick in die Hauptliste → Titel abspielen bzw. im Songtext zu dieser Zeile springen. */
	private boolean clickMain(double mx, double my) {
		SpotifyService svc = SpotifyService.get();
		PlaybackState p = svc.playback();
		int top = bodyTop(), bottom = bodyBottom();
		if (view == View.LYRICS) {
			Lyrics l = LyricsService.get().lyrics();
			int lx = mainX(), lw = mainW(), lt = top + 26;
			if (l != null && l.synced() && p != null && p.source() == PlaybackState.Source.SPOTIFY_API
					&& Draw.inside(mx, my, lx + 4, lt, lw - 8, bottom - 6 - lt)) {
				int i = (int) ((my - lt - 4 + 2 + lyricsScroll) / 13);
				if (i >= 0 && i < l.lines().size()) {
					svc.seek(l.lines().get(i).timeMs());
					lyricsManualScroll = false;
					return true;
				}
			}
			return false;
		}
		int lx = mainX(), lw = mainW(), listTop = top + 34, listBottom = bottom - 4;
		if (Draw.inside(mx, my, lx + 4, listTop, lw - 8, listBottom - listTop) && !tracksUnavailable) {
			int idx = (int) ((my - listTop + mainScroll) / ROW_H);
			if (idx >= 0 && idx < tracks.size()) {
				playIndex(idx);
				return true;
			}
		}
		return false;
	}

	private void scrollMain(double amount) {
		if (view == View.LYRICS) {
			lyricsScroll = Math.max(0, lyricsScroll - amount * 26);
			lyricsManualScroll = true;
			lyricsManualAt = System.currentTimeMillis();
		} else {
			mainScroll -= amount * ROW_H * 2;
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		boolean handled = super.mouseClicked(event, doubleClick);
		InputDebug.result(this, event, handled);
		return handled;
	}

	private void updateVolumeDrag(double mx, boolean finalValue) {
		int vw = 70, vx = px() + 8 + pw() - 16 - 12 - vw;
		dragVolume = (int) Math.round(Math.max(0, Math.min(1, (mx - vx) / vw)) * 100);
		long now = System.currentTimeMillis();
		// Während des Ziehens höchstens alle 300 ms senden (Rate-Limit)
		if (finalValue || now - lastVolumeSent > 300) {
			lastVolumeSent = now;
			SpotifyService.get().setVolume(dragVolume);
		}
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (super.mouseScrolled(mx, my, sx, sy)) return true; // Seitenleiste / Liste (Widgets)
		// Sonst wie bisher nach Spalte (z. B. über dem Suchfeld oder der Player-Leiste)
		if (mx < mainX()) sideScroll -= sy * SIDE_ROW_H * 2;
		else scrollMain(sy);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		boolean typing = searchBox.visible && searchBox.isFocused();
		if (typing && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
			searchTypedAt = 0;
			runSearch();
			return true;
		}
		if (!typing && LuckyTunesClient.openMenuKey.matches(event)) {
			onClose();
			return true;
		}
		if (!typing && event.key() == InputConstants.KEY_SPACE) {
			SpotifyService.get().togglePlay();
			return true;
		}
		// Pfeile, Bild auf/ab, Pos1/Ende: Bereich unter der Maus (Seitenleiste), sonst die Hauptliste
		if (!typing && !(getFocused() instanceof EditBox e && e.isFocused())) {
			boolean overSide = lastMouseX < mainX() && lastMouseY >= bodyTop() && lastMouseY < bodyBottom();
			ScrollBar bar = overSide ? sideBar : view == View.LYRICS ? lyricsBar : listBar;
			if (bar.handleKey(event, true)) return true;
		}
		return super.keyPressed(event);
	}

	/** Mit Tab fokussierter "Mehr laden"-Button → ins Bild scrollen. */
	@Override
	public void setFocused(net.minecraft.client.gui.components.events.GuiEventListener listener) {
		super.setFocused(listener);
		if (listener == moreBtn && listBar != null) {
			listBar.ensureVisible(moreBtn.getY(), moreBtn.getBottom(), listViewTop, listViewBottom);
		}
	}

	@Override
	public void removed() {
		SpotifyService.get().setMenuOpen(false);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ------------------------------------------------------------------ Hilfen

	public static String formatTime(long ms) {
		long s = Math.max(0, ms / 1000);
		return (s / 60) + ":" + String.format("%02d", s % 60);
	}

	private static void show(FlatButton b, int x, int y, int w, int h) {
		b.at(x, y, w, h);
		b.visible = true;
	}
}
