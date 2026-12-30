package com.valkaw.client.module.utility;

import com.google.gson.JsonObject;
import com.valkaw.client.hud.HudRenderer;
import com.valkaw.client.module.Category;
import com.valkaw.client.module.Module;
import com.valkaw.client.module.Setting;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

/** Opt-in JetBrains Mono font override with built-in uppercase normalization for Unicode small-caps. */
public class MonoFontModule extends Module {
	public enum Scope {
		ALL, CLIENT
	}

	private static volatile boolean active;
	private static volatile Scope activeScope = Scope.ALL;
	private static volatile int generation = 1;
	private static final ThreadLocal<int[]> CLIENT_DEPTH = ThreadLocal.withInitial(() -> new int[1]);
	private static final ThreadLocal<int[]> SMALL_CAPS_DEPTH = ThreadLocal.withInitial(() -> new int[1]);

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

	public static boolean enterSmallCapsContext(String text) {
		if (text != null && containsSmallCaps(text)) {
			SMALL_CAPS_DEPTH.get()[0]++;
			return true;
		}
		return false;
	}

	public static boolean enterSmallCapsContext(FormattedCharSequence text) {
		if (text != null && containsSmallCaps(text)) {
			SMALL_CAPS_DEPTH.get()[0]++;
			return true;
		}
		return false;
	}

	public static boolean enterSmallCapsContext(FormattedText text) {
		if (text != null && containsSmallCaps(text)) {
			SMALL_CAPS_DEPTH.get()[0]++;
			return true;
		}
		return false;
	}

	public static void exitSmallCapsContext(boolean entered) {
		if (entered) {
			int[] depth = SMALL_CAPS_DEPTH.get();
			if (depth[0] > 0) {
				depth[0]--;
			}
		}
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
			if (isSmallCaps(cp)) {
				found[0] = true;
				return false;
			}
			return true;
		});
		return found[0];
	}

	private static boolean containsSmallCaps(FormattedText text) {
		boolean[] found = { false };
		text.visit(part -> {
			if (containsSmallCaps(part)) {
				found[0] = true;
				return Optional.of(Boolean.TRUE);
			}
			return Optional.empty();
		});
		return found[0];
	}

	public static boolean isSmallCaps(int codePoint) {
		return smallCapsToUpper(codePoint) != codePoint;
	}

	/**
	 * Maps Unicode small-capital Latin letters to uppercase ASCII ({@code A-Z}, {@code Đ}).
	 * When inside a text run that contains small-caps, lowercase accented Vietnamese letters
	 * are also promoted to uppercase so mixed server text stays uniform.
	 */
	public static int normalizeSmallCaps(int codePoint) {
		int mapped = smallCapsToUpper(codePoint);
		if (mapped != codePoint) {
			return mapped;
		}
		if (SMALL_CAPS_DEPTH.get()[0] > 0 && codePoint >= 0x00C0 && Character.isLowerCase(codePoint)) {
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
		}
		syncState();
	}
}
