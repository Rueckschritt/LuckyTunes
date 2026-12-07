package de.luckytunes.lyrics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Geladene Lyrics eines Songs. {@code synced=false} → nur Text ohne Zeitstempel. */
public record Lyrics(List<Line> lines, boolean synced, boolean instrumental) {
	public record Line(long timeMs, String text) {}

	public static final Lyrics INSTRUMENTAL = new Lyrics(List.of(), false, true);

	private static final Pattern TIME = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
	private static final Pattern OFFSET = Pattern.compile("\\[offset:\\s*([+-]?\\d+)]", Pattern.CASE_INSENSITIVE);
	private static final Pattern WORD_TIME = Pattern.compile("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>");

	/** Parst LRC (auch mit mehreren Zeitstempeln pro Zeile, [offset:] und Wort-Zeitstempeln). */
	public static Lyrics parseLrc(String lrc) {
		List<Line> out = new ArrayList<>();
		long offset = 0;
		Matcher om = OFFSET.matcher(lrc);
		if (om.find()) offset = Long.parseLong(om.group(1));
		for (String raw : lrc.split("\\r?\\n")) {
			Matcher m = TIME.matcher(raw);
			List<Long> times = new ArrayList<>();
			int end = 0;
			while (m.find() && m.start() == end) {
				long min = Long.parseLong(m.group(1));
				long sec = Long.parseLong(m.group(2));
				String frac = m.group(3);
				long ms = 0;
				if (frac != null) {
					ms = Long.parseLong(frac);
					if (frac.length() == 1) ms *= 100;
					else if (frac.length() == 2) ms *= 10;
				}
				times.add(min * 60_000 + sec * 1000 + ms);
				end = m.end();
			}
			if (times.isEmpty()) continue;
			String text = WORD_TIME.matcher(raw.substring(end)).replaceAll("").trim();
			for (long t : times) out.add(new Line(Math.max(0, t - offset), text));
		}
		out.sort((a, b) -> Long.compare(a.timeMs, b.timeMs));
		return new Lyrics(Collections.unmodifiableList(out), true, false);
	}

	public static Lyrics plain(String text) {
		List<Line> out = new ArrayList<>();
		for (String l : text.split("\\r?\\n")) out.add(new Line(-1, l.trim()));
		return new Lyrics(Collections.unmodifiableList(out), false, false);
	}

	/** Index der Zeile, die bei {@code positionMs} aktiv ist (-1 = vor der ersten Zeile). */
	public int indexAt(long positionMs) {
		if (!synced || lines.isEmpty()) return -1;
		int lo = 0, hi = lines.size() - 1, ans = -1;
		while (lo <= hi) {
			int mid = (lo + hi) >>> 1;
			if (lines.get(mid).timeMs <= positionMs) {
				ans = mid;
				lo = mid + 1;
			} else {
				hi = mid - 1;
			}
		}
		return ans;
	}

	public String textAt(int index) {
		return index >= 0 && index < lines.size() ? lines.get(index).text : "";
	}
}
