package com.valkaw.client.module.utility;

import com.google.gson.JsonObject;
import com.valkaw.client.hud.HudRenderer;
import com.valkaw.client.module.Category;
import com.valkaw.client.module.Module;
import com.valkaw.client.module.Setting;
import java.util.Arrays;
import java.util.List;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/** Opt-in JetBrains Mono font override with word-scoped uppercase normalization for Unicode small-caps. */
public class MonoFontModule extends Module {
	public enum Scope {
		ALL, CLIENT
	}

	private static final FontDescription.Resource UNIFORM_FONT =
			new FontDescription.Resource(Identifier.withDefaultNamespace("uniform"));

	private static volatile boolean active;
	private static volatile Scope activeScope = Scope.ALL;
	private static volatile int generation = 1;
	private static final ThreadLocal<int[]> CLIENT_DEPTH = ThreadLocal.withInitial(() -> new int[1]);

	private Scope scope = Scope.ALL;

	public MonoFontModule() {
		super("mono-font", "Mono Font", Category.UTILITY);
	}

	/** Whether the Mono Font module is currently enabled. */
	public static boolean isActive() {
		return active;
	}

	/** Whether the current Font call should resolve default/uniform text to {@code valkawclient:mono}. */
	public static boolean shouldUseMono() {
		if (!active) {
			return false;
		}
		return activeScope == Scope.ALL || CLIENT_DEPTH.get()[0] > 0;
	}

	/** Always-on normalization whenever Mono Font is active and in scope. */
	public static boolean shouldNormalizeSmallCaps() {
		return shouldUseMono();
	}

	/** Whether a font description should be overridden and normalized by Mono Font. */
	public static boolean isOverridableFont(FontDescription description) {
		return FontDescription.DEFAULT.equals(description) || UNIFORM_FONT.equals(description);
	}

	/** Increments whenever font state changes so UI/HUD width caches invalidate immediately. */
	public static int generation() {
		return generation;
	}

	public static void enterClientScope() {
		CLIENT_DEPTH.get()[0]++;
	}

	public static void exitClientScope() {
		int[] depth = CLIENT_DEPTH.get();
		if (depth[0] > 0) {
			depth[0]--;
		}
	}

	public static boolean isInClientScope() {
		return CLIENT_DEPTH.get()[0] > 0;
	}

	public static boolean isSmallCaps(int codePoint) {
		return smallCapsToUpper(codePoint) != codePoint;
	}

	/** Maps only actual Unicode small-capital Latin letters to uppercase ASCII ({@code A-Z}, {@code Đ}). */
	public static int normalizeSmallCaps(int codePoint) {
		return smallCapsToUpper(codePoint);
	}

	private static boolean containsSmallCaps(String text) {
		int len = text.length();
		for (int i = 0; i < len; ) {
			int cp = text.codePointAt(i);
			if (isSmallCaps(cp)) {
				return true;
			}
			i += Character.charCount(cp);
		}
		return false;
	}

	private static boolean containsSmallCaps(FormattedCharSequence text) {
		boolean[] found = { false };
		text.accept((index, style, cp) -> {
			if (isOverridableFont(style.getFont()) && isSmallCaps(cp)) {
				found[0] = true;
				return false;
			}
			return true;
		});
		return found[0];
	}

	/**
	 * Normalizes Unicode small-caps inside a raw string on a per-word basis so normal
	 * Vietnamese chat on the same line keeps its original casing.
	 */
	public static String normalizeText(String text) {
		if (text == null || !containsSmallCaps(text)) {
			return text;
		}
		int len = text.length();
		int[] cps = new int[len];
		boolean[] isFmt = new boolean[len];
		boolean[] isBold = new boolean[len];
		int count = 0;
		boolean bold = false;
		for (int i = 0; i < len; ) {
			int cp = text.codePointAt(i);
			int charCount = Character.charCount(cp);
			if (cp == 0x00A7 && i + charCount < len) {
				int code = Character.toLowerCase(text.charAt(i + charCount));
				cps[count] = cp;
				isFmt[count] = true;
				isBold[count] = bold;
				count++;
				cps[count] = text.charAt(i + charCount);
				isFmt[count] = true;
				isBold[count] = bold;
				count++;
				if (code == 'l') {
					bold = true;
				} else if (code == 'r' || (code >= '0' && code <= '9') || (code >= 'a' && code <= 'f')) {
					bold = false;
				}
				i += charCount + 1;
				continue;
			}
			cps[count] = cp;
			isBold[count] = bold;
			count++;
			i += charCount;
		}

		// Collect word spans ignoring formatting code pairs.
		int[] starts = new int[Math.max(4, count / 2 + 1)];
		int[] ends = new int[starts.length];
		boolean[] hasSc = new boolean[starts.length];
		boolean[] allAccented = new boolean[starts.length];
		boolean[] hasLower = new boolean[starts.length];
		boolean[] spanBold = new boolean[starts.length];
		int wCount = 0;
		int i = 0;
		while (i < count) {
			if (isFmt[i] || !Character.isLetter(cps[i])) {
				i++;
				continue;
			}
			int start = i;
			boolean sc = false;
			boolean acc = true;
			boolean lower = false;
			boolean sb = isBold[i];
			while (i < count && (isFmt[i] || Character.isLetter(cps[i]))) {
				if (!isFmt[i]) {
					int cp = cps[i];
					if (isSmallCaps(cp)) {
						sc = true;
					}
					if (cp < 0x00C0) {
						acc = false;
					}
					if (Character.isLowerCase(cp)) {
						lower = true;
					}
				}
				i++;
			}
			starts[wCount] = start;
			ends[wCount] = i;
			hasSc[wCount] = sc;
			allAccented[wCount] = acc;
			hasLower[wCount] = lower;
			spanBold[wCount] = sb;
			wCount++;
		}

		boolean[] promote = computePromotions(cps, isFmt, starts, ends, hasSc, allAccented, hasLower, spanBold, wCount);
		StringBuilder sb = new StringBuilder(len);
		boolean[] promotedIdx = new boolean[count];
		for (int w = 0; w < wCount; w++) {
			if (!promote[w]) {
				continue;
			}
			for (int k = starts[w]; k < ends[w]; k++) {
				if (!isFmt[k]) {
					promotedIdx[k] = true;
				}
			}
		}
		for (int k = 0; k < count; k++) {
			int cp = cps[k];
			if (promotedIdx[k]) {
				cp = promoteCodePoint(cp);
			}
			sb.appendCodePoint(cp);
		}
		return sb.toString();
	}

	/**
	 * Normalizes Unicode small-caps inside a {@link FormattedCharSequence} on a per-word basis.
	 * Only letters in overridable fonts participate in word spans; RGB-gradient words remain intact.
	 */
	public static FormattedCharSequence normalizeText(FormattedCharSequence text) {
		if (text == null || !containsSmallCaps(text)) {
			return text;
		}
		int[] cap = { 32 };
		int[] len = { 0 };
		Style[][] stylesRef = { new Style[cap[0]] };
		int[][] cpsRef = { new int[cap[0]] };

		text.accept((index, style, cp) -> {
			int n = len[0];
			if (n == cap[0]) {
				int nextCap = cap[0] * 2;
				stylesRef[0] = Arrays.copyOf(stylesRef[0], nextCap);
				cpsRef[0] = Arrays.copyOf(cpsRef[0], nextCap);
				cap[0] = nextCap;
			}
			stylesRef[0][n] = style;
			cpsRef[0][n] = cp;
			len[0] = n + 1;
			return true;
		});

		Style[] styles = stylesRef[0];
		int[] cps = cpsRef[0];
		int count = len[0];
		if (count == 0) {
			return text;
		}

		int maxWords = Math.max(4, count / 2 + 1);
		int[] starts = new int[maxWords];
		int[] ends = new int[maxWords];
		boolean[] hasSc = new boolean[maxWords];
		boolean[] allAccented = new boolean[maxWords];
		boolean[] hasLower = new boolean[maxWords];
		boolean[] spanBold = new boolean[maxWords];
		int wCount = 0;

		int i = 0;
		while (i < count) {
			if (!isOverridableFont(styles[i].getFont()) || !Character.isLetter(cps[i])) {
				i++;
				continue;
			}
			int start = i;
			boolean sc = false;
			boolean acc = true;
			boolean lower = false;
			boolean sb = styles[i].isBold();
			while (i < count && isOverridableFont(styles[i].getFont()) && Character.isLetter(cps[i])) {
				int cp = cps[i];
				if (isSmallCaps(cp)) {
					sc = true;
				}
				if (cp < 0x00C0) {
					acc = false;
				}
				if (Character.isLowerCase(cp)) {
					lower = true;
				}
				i++;
			}
			starts[wCount] = start;
			ends[wCount] = i;
			hasSc[wCount] = sc;
			allAccented[wCount] = acc;
			hasLower[wCount] = lower;
			spanBold[wCount] = sb;
			wCount++;
		}

		boolean[] promote = computePromotions(cps, null, starts, ends, hasSc, allAccented, hasLower, spanBold, wCount);
		for (int w = 0; w < wCount; w++) {
			if (!promote[w]) {
				continue;
			}
			for (int k = starts[w]; k < ends[w]; k++) {
				cps[k] = promoteCodePoint(cps[k]);
			}
		}

		return sink -> {
			for (int k = 0; k < count; k++) {
				if (!sink.accept(k, styles[k], cps[k])) {
					return false;
				}
			}
			return true;
		};
	}

	private static boolean[] computePromotions(
			int[] cps, boolean[] isFmt,
			int[] starts, int[] ends,
			boolean[] hasSc, boolean[] allAccented, boolean[] hasLower, boolean[] spanBold,
			int wCount) {
		boolean[] promote = new boolean[wCount];
		for (int w = 0; w < wCount; w++) {
			if (hasSc[w]) {
				promote[w] = true;
				continue;
			}
			if (allAccented[w] && hasLower[w]) {
				if (w > 0 && hasSc[w - 1] && spanBold[w - 1] == spanBold[w]
						&& onlyWhitespaceBetween(cps, isFmt, ends[w - 1], starts[w])) {
					promote[w] = true;
				} else if (w + 1 < wCount && hasSc[w + 1] && spanBold[w + 1] == spanBold[w]
						&& onlyWhitespaceBetween(cps, isFmt, ends[w], starts[w + 1])) {
					promote[w] = true;
				}
			}
		}
		return promote;
	}

	private static boolean onlyWhitespaceBetween(int[] cps, boolean[] isFmt, int from, int to) {
		for (int k = from; k < to; k++) {
			if (isFmt != null && isFmt[k]) {
				continue;
			}
			if (!Character.isWhitespace(cps[k])) {
				return false;
			}
		}
		return true;
	}

	private static int promoteCodePoint(int codePoint) {
		int mapped = smallCapsToUpper(codePoint);
		if (mapped != codePoint) {
			return mapped;
		}
		if (codePoint >= 0x00C0 && Character.isLowerCase(codePoint)) {
			return Character.toUpperCase(codePoint);
		}
		return codePoint;
	}

	private static int smallCapsToUpper(int codePoint) {
		if (codePoint < 0x01EB || codePoint > 0xAB53) {
			return codePoint;
		}
		return switch (codePoint) {
			case 0x1D00 -> 'A';
			case 0x0299 -> 'B';
			case 0x1D04 -> 'C';
			case 0x1D05 -> 'D';
			case 0x1D06 -> 0x0110; // ᴆ -> Đ
			case 0x1D07 -> 'E';
			case 0xA730 -> 'F';
			case 0x0261, 0x0262 -> 'G';
			case 0x029C -> 'H';
			case 0x026A -> 'I';
			case 0x1D0A -> 'J';
			case 0x1D0B -> 'K';
			case 0x029F -> 'L';
			case 0x1D0D -> 'M';
			case 0x0274, 0x1D0E -> 'N';
			case 0x1D0F -> 'O';
			case 0x1D18 -> 'P';
			case 0x01EB, 0xA7AF -> 'Q';
			case 0x0280 -> 'R';
			case 0xA731 -> 'S';
			case 0x1D1B -> 'T';
			case 0x1D1C -> 'U';
			case 0x1D20 -> 'V';
			case 0x1D21 -> 'W';
			case 0xAB53 -> 'X';
			case 0x028F -> 'Y';
			case 0x1D22 -> 'Z';
			default -> codePoint;
		};
	}

	private void syncState() {
		activeScope = scope;
		generation++;
		HudRenderer.markDirty();
	}

	private void toggleScope() {
		scope = scope == Scope.ALL ? Scope.CLIENT : Scope.ALL;
		syncState();
	}

	@Override
	public void onEnable() {
		active = true;
		syncState();
	}

	@Override
	public void onDisable() {
		active = false;
		syncState();
	}

	@Override
	public boolean keybindable() {
		return false;
	}

	@Override
	public List<Setting> settings() {
		return List.of(
				Setting.choice("SCOPE", () -> scope.name(), this::toggleScope));
	}

	@Override
	public String option() {
		return scope.name();
	}

	@Override
	public void cycleOption() {
		toggleScope();
	}

	@Override
	public void resetOptions() {
		super.resetOptions();
		scope = Scope.ALL;
		syncState();
	}

	@Override
	public void writeExtra(JsonObject json) {
		json.addProperty("scope", scope.name());
	}

	@Override
	public void readExtra(JsonObject json) {
		if (json.has("scope")) {
			try {
				scope = Scope.valueOf(json.get("scope").getAsString());
			} catch (IllegalArgumentException ignored) {
				scope = Scope.ALL;
			}
			syncState();
		}
	}
}
