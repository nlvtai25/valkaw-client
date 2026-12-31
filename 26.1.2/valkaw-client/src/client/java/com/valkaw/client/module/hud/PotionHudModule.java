package com.valkaw.client.module.hud;

import com.google.gson.JsonObject;
import com.valkaw.client.hud.Hud;
import com.valkaw.client.module.HudModule;
import com.valkaw.client.module.Setting;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.Gui;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

public class PotionHudModule extends HudModule {
	private static final int MAX_LINES = 6;
	private record DurationKey(MobEffect effect, int amp, long seconds) {}

	/** Effect display names are stable per language; cleared when language changes. */
	private static final Map<MobEffect, String> NAMES = new HashMap<>();
	private static String cachedLanguage;
	/** Formatted durations only change once per second, so cache by effect/amplifier/seconds. */
	private static final Map<DurationKey, String> VALUE_CACHE = new HashMap<>();

	private boolean fancy;
	/** Reusable per-frame row buffers shared by measure and draw passes. */
	private final String[] names = new String[MAX_LINES];
	private final String[] values = new String[MAX_LINES];
	private final int[] nameWidths = new int[MAX_LINES];

	public PotionHudModule() {
		super("potions", "Potion HUD", 120, 34);
	}

	@Override
	protected int previewWidth() {
		return 90;
	}

	@Override
	protected int previewHeight() {
		return 26;
	}

	@Override
	public void render(GuiGraphicsExtractor graphics, Font font) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			w = 0;
			h = 0;
			return;
		}
		Collection<MobEffectInstance> effects = player.getActiveEffects();
		if (effects.isEmpty()) {
			w = 0;
			h = 0;
			return;
		}
		int shown = Math.min(MAX_LINES, effects.size());
		int lineH = fancy ? 22 : 11;
		String header = Hud.label("Potion");
		int headerW = Hud.width(font, header);
		int boxW = 2 + headerW;
		int sepW = fancy ? 0 : Hud.width(font, "|");
		// Build each row once: the measure pass and the draw pass used to call
		// label()/value() twice per effect, and value() formats the duration.
		int index = 0;
		for (MobEffectInstance effect : effects) {
			if (index == shown) {
				break;
			}
			names[index] = label(effect);
			values[index] = value(effect);
			int nameW = Hud.width(font, names[index]);
			nameWidths[index] = nameW;
			int valueW = Hud.width(font, values[index]);
			// The simple row draws name, a 3px gap, the "|" glyph, a 3px gap, then the
			// value, so the separator width and the right padding belong in the measure.
			boxW = Math.max(boxW, fancy
					? 20 + nameW + 6 + valueW
					: 1 + nameW + 3 + sepW + 3 + valueW + 1);
			index++;
		}
		boxW = Math.max(boxW, 74);
		int bx = Hud.plateX(x);
		int boxH = 15 + shown * lineH;
		graphics.fill(bx, y, bx + boxW, y + boxH, Hud.BG);
		Hud.text(graphics, font, header, bx + 1, y + 2);
		graphics.fill(bx + 1, y + 12, bx + 1 + headerW, y + 13, Hud.color());

		int line = 0;
		for (MobEffectInstance effect : effects) {
			if (line >= shown) {
				break;
			}
			int lineY = y + 16 + line * lineH;
			int textX = bx + 1;
			if (fancy) {
				Hud.text(graphics, font, names[line], bx + 21, lineY + 3);
				Hud.text(graphics, font, values[line], bx + 21 + nameWidths[line] + 4, lineY + 3);
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED,
						net.minecraft.client.gui.Gui.getMobEffectSprite(effect.getEffect()), bx + 1, lineY, 18, 18);
			} else {
				Hud.text(graphics, font, names[line], textX, lineY);
				int separator = textX + nameWidths[line] + 3;
				Hud.text(graphics, font, "|", separator, lineY);
				Hud.text(graphics, font, values[line], separator + sepW + 3, lineY);
			}
			line++;
		}
		w = boxW;
		h = boxH;
	}

	private static String label(MobEffectInstance effect) {
		String lang = Minecraft.getInstance().getLanguageManager().getSelected();
		if (!Objects.equals(lang, cachedLanguage)) {
			cachedLanguage = lang;
			NAMES.clear();
		}
		// No truncation: the panel width is measured from the full name below.
		return NAMES.computeIfAbsent(effect.getEffect().value(),
				e -> e.getDisplayName().getString());
	}

	private static String value(MobEffectInstance effect) {
		int amp = effect.getAmplifier();
		String amplifier = switch (amp) {
			case 0 -> "";
			case 1 -> "II ";
			case 2 -> "III ";
			default -> (amp + 1) + " ";
		};
		long seconds = effect.isInfiniteDuration() ? -1 : Math.max(0, effect.getDuration() / 20);
		DurationKey key = new DurationKey(effect.getEffect().value(), amp, seconds);
		String cached = VALUE_CACHE.get(key);
		if (cached != null) {
			return cached;
		}
		String out;
		if (seconds == -1) {
			out = amplifier + "∞";
		} else {
			long minutes = seconds / 60;
			long rest = seconds % 60;
			out = minutes >= 60
					? amplifier + String.format(Locale.ROOT, "%02d:%02d:%02d", minutes / 60, minutes % 60, rest)
					: amplifier + String.format(Locale.ROOT, "%02d:%02d", minutes, rest);
		}
		if (VALUE_CACHE.size() > 128) {
			VALUE_CACHE.clear();
		}
		VALUE_CACHE.put(key, out);
		return out;
	}

	@Override
	public List<Setting> settings() {
		return List.of(Setting.choice("STYLE", () -> fancy ? "FANCY" : "SIMPLE", () -> fancy = !fancy));
	}

	@Override
	public void resetOptions() {
		super.resetOptions();
		fancy = false;
	}

	@Override
	public void writeExtra(JsonObject json) {
		super.writeExtra(json);
		json.addProperty("fancy", fancy);
	}

	@Override
	public void readExtra(JsonObject json) {
		super.readExtra(json);
		if (json.has("fancy")) {
			fancy = json.get("fancy").getAsBoolean();
		}
	}
}
