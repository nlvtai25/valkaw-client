package com.valkaw.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import com.valkaw.client.ValkawClient;
import com.valkaw.client.keybinds.Keybinds;
import com.valkaw.client.module.Anchor;
import com.valkaw.client.module.Category;
import com.valkaw.client.module.HudModule;
import com.valkaw.client.module.Module;
import com.valkaw.client.module.ModuleManager;
import com.valkaw.client.module.Setting;
import com.valkaw.client.module.TextStyle;
import com.valkaw.client.module.hud.CrosshairModule;
import com.valkaw.client.module.utility.AutoTextModule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Inline detail renderer for both Module Options and Global Settings inside
 * {@link ClientSettingsScreen}'s right-hand pane (same 592x356 window).
 */
final class SettingsDetailPanel {
	private static final String CODES = "0123456789abcdef";
	private static final TextStyle.Mode[] MODES = {
		TextStyle.Mode.BASIC, TextStyle.Mode.HEX, TextStyle.Mode.RAINBOW,
		TextStyle.Mode.GRADIENT, TextStyle.Mode.PULSE
	};

	private static final int PREVIEW_H = 38;
	private static final int SECTION_H = 14;
	private static final int ROW_H = 26;
	private static final int SLIDER_ROW_H = 32;
	private static final int STYLE_CARD_H = 52;
	private static final int LAYOUT_CARDS_H = 56;
	private static final int GAP = 5;

	private enum Kind {
		PREVIEW, SECTION, SETTING, STYLE_GLOBAL, STYLE_MODE, STYLE_PALETTE, STYLE_USING_GLOBAL,
		KEYBIND, AT_ADD, AT_ENTRY, GLOBAL_LAYOUT
	}

	private record Row(Kind kind, String label, Setting setting, int atIndex, int y, int h) {
	}

	// Host callbacks supplied by ClientSettingsScreen
	interface Host {
		void click();
		void backToGrid();
		void openGlobal();
		void openHudEditor();
		void openCrosshairEditor(CrosshairModule crosshair);
		void startEditorKeyBind();
		String keyLabel(int key);
	}

	private Module module;
	private boolean globalMode;
	private float scroll;
	private float scrollTarget;
	private boolean color2;
	private long appliedUntil;

	// Active inline editing state
	private String editId; // "setting:<idx>", "slider:<idx>", "hex1", "hex2", "prefix", "at:<idx>"
	private String editBuffer = "";
	private boolean editSelectedAll;
	private Consumer<String> editCommit;
	private int editMaxLen = 48;
	private boolean bindingModuleKey;
	private int atBinding = -1;
	private Setting draggingSlider;
	private int draggingBarX;
	private int draggingBarW;

	private List<AutoTextModule.Entry> atEntries = new ArrayList<>();
	private final Map<String, Ui.Anim> toggleAnims = new HashMap<>();
	private Ui.Anim headerToggleAnim = new Ui.Anim(0.0F);
	private final List<Row> layoutRows = new ArrayList<>();
	private int contentH;

	// Cached header button bounds (screen-space)
	private int backX, backY, backW, backH;
	private int toggleX, toggleY;
	private boolean toggleShown;
	private int resetX, resetY, resetW, resetH;
	private int closeX, closeY, closeW, closeH;

	void openModule(Module m) {
		commitEdit();
		cancelBindings();
		toggleAnims.clear();
		module = m;
		globalMode = false;
		scroll = scrollTarget = 0;
		color2 = false;
		headerToggleAnim = new Ui.Anim(m.isEnabled() ? 1.0F : 0.0F);
		if (m instanceof AutoTextModule at) {
			atEntries = new ArrayList<>();
			for (AutoTextModule.Entry entry : at.entries()) {
				atEntries.add(new AutoTextModule.Entry(entry.text, entry.key, entry.mods));
			}
		} else {
			atEntries.clear();
		}
	}

	void openGlobal() {
		commitEdit();
		cancelBindings();
		atEntries.clear();
		module = null;
		globalMode = true;
		scroll = scrollTarget = 0;
		color2 = false;
	}

	void resetScroll() {
		scroll = scrollTarget = 0;
	}

	boolean hasActiveCapture() {
		return editId != null || bindingModuleKey || atBinding >= 0;
	}

	void flushBeforeClose() {
		commitEdit();
		if (module instanceof AutoTextModule) {
			applyAt();
		}
		ModuleManager.get().save();
	}

	private void cancelBindings() {
		bindingModuleKey = false;
		atBinding = -1;
		draggingSlider = null;
	}

	private TextStyle activeStyle() {
		if (globalMode) {
			return ModuleManager.get().globalStyle();
		}
		return module != null ? module.style() : ModuleManager.get().globalStyle();
	}

	private TextStyle targetStyle() {
		TextStyle style = activeStyle();
		if (!globalMode && style.useGlobal()) {
			return ModuleManager.get().globalStyle();
		}
		return style;
	}

	private int accent() {
		if (globalMode || module == null) {
			return Ui.ACCENT;
		}
		return module.category() == Category.HUD ? Ui.ACCENT
				: module.category() == Category.PERFORMANCE ? Ui.GREEN : Ui.COPPER;
	}

	private boolean styled() {
		return !globalMode && module != null
				&& (module.category() == Category.HUD || module.id().equals("block-outline"));
	}

	private boolean hasPrefix() {
		return !globalMode && module != null
				&& !module.id().equals("crosshair") && !module.id().equals("block-outline");
	}

	private void buildLayout(Host host) {
		layoutRows.clear();
		int y = 0;
		if (globalMode) {
			y = addRow(Kind.PREVIEW, "SHARED STYLE PREVIEW", null, -1, y, PREVIEW_H);
			y = addRow(Kind.SECTION, "TEXT STYLE", null, -1, y, SECTION_H);
			y = addRow(Kind.STYLE_MODE, "Mode", null, -1, y, ROW_H);
			y = addRow(Kind.STYLE_PALETTE, "", null, -1, y, STYLE_CARD_H);
			y = addRow(Kind.SECTION, "HUD LAYOUT", null, -1, y, SECTION_H);
			y = addRow(Kind.GLOBAL_LAYOUT, "", null, -1, y, LAYOUT_CARDS_H);
			contentH = Math.max(0, y - GAP);
			return;
		}
		if (module == null) {
			contentH = 0;
			return;
		}

		if (styled()) {
			y = addRow(Kind.PREVIEW, "LIVE PREVIEW", null, -1, y, PREVIEW_H);
		}

		List<Setting> built = buildModuleSettings(host);
		boolean hasGeneral = !built.isEmpty() || module instanceof AutoTextModule;
		if (hasGeneral) {
			y = addRow(Kind.SECTION, "GENERAL", null, -1, y, SECTION_H);
			for (Setting s : built) {
				if (s.type() == Setting.Type.SECTION) {
					y = addRow(Kind.SECTION, s.label(), s, -1, y, SECTION_H);
				} else if (s.type() == Setting.Type.SLIDER) {
					y = addRow(Kind.SETTING, s.label(), s, -1, y, SLIDER_ROW_H);
				} else {
					y = addRow(Kind.SETTING, s.label(), s, -1, y, ROW_H);
				}
			}
			if (module instanceof AutoTextModule) {
				if (atEntries.size() < AutoTextModule.MAX_ENTRIES) {
					y = addRow(Kind.AT_ADD, "+ Add Line", null, -1, y, ROW_H);
				}
				for (int i = 0; i < atEntries.size(); i++) {
					y = addRow(Kind.AT_ENTRY, "", null, i, y, ROW_H);
				}
			}
		}

		if (styled()) {
			y = addRow(Kind.SECTION, "APPEARANCE · TEXT STYLE", null, -1, y, SECTION_H);
			y = addRow(Kind.STYLE_GLOBAL, "Use Global Colour", null, -1, y, ROW_H);
			if (module.style().useGlobal()) {
				y = addRow(Kind.STYLE_USING_GLOBAL, "", null, -1, y, ROW_H);
			} else {
				y = addRow(Kind.STYLE_MODE, "Mode", null, -1, y, ROW_H);
				y = addRow(Kind.STYLE_PALETTE, "", null, -1, y, STYLE_CARD_H);
			}
		}

		if (module.keybindable()) {
			y = addRow(Kind.SECTION, "KEYBIND", null, -1, y, SECTION_H);
			y = addRow(Kind.KEYBIND, "Shortcut", null, -1, y, ROW_H);
		}
		contentH = Math.max(0, y - GAP);
	}

	private int addRow(Kind kind, String label, Setting setting, int atIndex, int y, int h) {
		layoutRows.add(new Row(kind, label, setting, atIndex, y, h));
		return y + h + GAP;
	}

	private List<Setting> buildModuleSettings(Host host) {
		List<Setting> list = new ArrayList<>();
		if (module instanceof HudModule hud) {
			list.add(Setting.segment("Side", List.of("LEFT", "RIGHT"),
					() -> hud.anchor() == Anchor.RIGHT ? 1 : 0,
					idx -> {
						int sw = Minecraft.getInstance().getWindow().getGuiScaledWidth();
						hud.linkTo(idx == 1 ? Anchor.RIGHT : Anchor.LEFT, sw);
						ModuleManager.get().save();
					}));
		}
		list.addAll(module.settings());
		if (module instanceof CrosshairModule ch) {
			list.add(Setting.button("Pattern Editor", () -> host.openCrosshairEditor(ch)));
		}
		return list;
	}

	// ------------------------------------------------------------ rendering

	void renderHeader(GuiGraphicsExtractor graphics, Font font, Host host,
			int mX, int pY, int mW, int mouseX, int mouseY, float dt) {
		int accent = accent();
		closeW = 18;
		closeH = 18;
		closeX = mX + mW - closeW;
		closeY = pY + 11;

		resetW = Ui.width(font, "Reset") + 14;
		resetH = 18;
		resetX = closeX - 5 - resetW;
		resetY = pY + 11;

		toggleShown = !globalMode && module != null && !module.isAction() && !module.keyOnly();
		toggleX = resetX - 8 - 24;
		toggleY = pY + 14;

		int titleX = mX;
		if (!globalMode) {
			backW = Ui.width(font, "Modules") + 18;
			backH = 18;
			backX = mX;
			backY = pY + 11;
			boolean backHot = over(mouseX, mouseY, backX, backY, backW, backH);
			Ui.round(graphics, backX, backY, backW, backH, 5, backHot ? 0x1FFFFFFF : 0x0EFFFFFF);
			Ui.chevron(graphics, backX + 6, backY + 6, backHot ? accent : Ui.TEXT_2, false);
			Ui.text(graphics, font, "Modules", backX + 14, backY + 5, backHot ? Ui.TEXT : Ui.TEXT_2);
			titleX = backX + backW + 8;
		} else {
			backW = 0;
		}

		int maxTitleW = Math.max(40, (toggleShown ? toggleX : resetX) - titleX - 8);
		String title = globalMode ? "Global Settings" : (module != null ? module.name() : "");
		Ui.text(graphics, font, Ui.fit(font, title, maxTitleW), titleX, pY + 16, Ui.TEXT);

		String sub;
		if (globalMode) {
			sub = "Shared text style & HUD layout";
		} else if (module.isAction()) {
			sub = Ui.categoryLabel(module.category()) + " · " + module.status();
		} else if (module.keyOnly()) {
			sub = Ui.categoryLabel(module.category()) + " · HOLD " + host.keyLabel(module.key());
		} else {
			sub = Ui.categoryLabel(module.category()) + " · " + (module.isEnabled() ? "ENABLED" : "DISABLED");
		}
		Ui.text(graphics, font, Ui.fit(font, sub, mW - 8), mX, pY + 37,
				!globalMode && module.isEnabled() ? accent : Ui.MUTED);

		if (toggleShown) {
			headerToggleAnim.to(module.isEnabled() ? 1.0F : 0.0F).speed(18.0F);
			Ui.toggle(graphics, toggleX, toggleY, headerToggleAnim.update(dt), accent);
		}

		boolean resetHot = over(mouseX, mouseY, resetX, resetY, resetW, resetH);
		Ui.round(graphics, resetX, resetY, resetW, resetH, 5, resetHot ? 0x1FFFFFFF : 0x0EFFFFFF);
		Ui.textCenter(graphics, font, "Reset", resetX + resetW / 2, resetY + 5, resetHot ? Ui.TEXT : Ui.TEXT_2);

		boolean closeHot = over(mouseX, mouseY, closeX, closeY, closeW, closeH);
		Ui.round(graphics, closeX, closeY, closeW, closeH, 5, closeHot ? Ui.alpha(Ui.RED, 0.20F) : 0x0CFFFFFF);
		Ui.closeIcon(graphics, closeX + 6, closeY + 6, closeHot ? Ui.RED : Ui.MUTED);

		Ui.divider(graphics, mX, pY + 55, mW);
	}

	void renderBody(GuiGraphicsExtractor graphics, Font font, Host host,
			int mX, int gTop, int mW, int gH, int mouseX, int mouseY, float dt) {
		buildLayout(host);
		float maxScroll = Math.max(0, contentH - gH);
		scrollTarget = Math.max(0, Math.min(maxScroll, scrollTarget));
		scroll += (scrollTarget - scroll) * Math.min(1.0F, dt * 26.0F);
		if (Math.abs(scrollTarget - scroll) < 0.4F) {
			scroll = scrollTarget;
		}
		scroll = Math.max(0, Math.min(maxScroll, scroll));

		int accent = accent();
		long now = System.currentTimeMillis();
		graphics.enableScissor(mX, gTop, mX + mW, gTop + gH);
		for (int i = 0; i < layoutRows.size(); i++) {
			Row row = layoutRows.get(i);
			int y = gTop + Math.round(row.y() - scroll);
			if (y + row.h() < gTop || y > gTop + gH) {
				continue;
			}
			switch (row.kind()) {
				case PREVIEW -> drawPreview(graphics, font, mX, y, mW, row.h(), row.label(), now);
				case SECTION -> drawSection(graphics, font, mX, y, mW, row.label());
				case SETTING -> drawSettingRow(graphics, font, i, row.setting(), mX, y, mW, row.h(), mouseX, mouseY, dt, accent);
				case STYLE_GLOBAL -> drawStyleGlobalRow(graphics, font, mX, y, mW, row.h(), mouseX, mouseY, dt);
				case STYLE_USING_GLOBAL -> drawUsingGlobalNote(graphics, font, mX, y, mW, row.h());
				case STYLE_MODE -> drawModeRow(graphics, font, mX, y, mW, row.h(), mouseX, mouseY, accent);
				case STYLE_PALETTE -> drawPaletteCard(graphics, font, mX, y, mW, row.h(), mouseX, mouseY, now, accent);
				case KEYBIND -> drawKeybindRow(graphics, font, host, mX, y, mW, row.h(), mouseX, mouseY, accent);
				case AT_ADD -> drawAtAdd(graphics, font, mX, y, mW, row.h(), mouseX, mouseY, accent);
				case AT_ENTRY -> drawAtEntry(graphics, font, host, row.atIndex(), mX, y, mW, row.h(), mouseX, mouseY, accent);
				case GLOBAL_LAYOUT -> drawGlobalLayout(graphics, font, host, mX, y, mW, row.h(), mouseX, mouseY);
			}
		}
		graphics.disableScissor();

		if (maxScroll > 0) {
			Ui.scrollbar(graphics, mX + mW + 5, gTop, gH, scroll / maxScroll,
					Math.min(1.0F, (float) gH / contentH), accent);
		}
	}

	private void drawPreview(GuiGraphicsExtractor graphics, Font font, int x, int y, int w, int h, String title, long now) {
		Ui.round(graphics, x, y, w, h, 8, Ui.alpha(Ui.ACCENT, 0.36F));
		Ui.round(graphics, x + 1, y + 1, w - 2, h - 2, 7, 0xFF0A0F1B);
		Ui.text(graphics, font, title, x + 10, y + 6, Ui.MUTED);
		String sample = globalMode ? "FPS: 240  ·  XYZ: 128 / 64 / -42  ·  18 ms" : previewText(module);
		String shown = Ui.fit(font, sample, w - 20);
		TextStyle st = targetStyle();
		int px = x + 10;
		int len = shown.length();
		for (int i = 0; i < len; i++) {
			String ch = String.valueOf(shown.charAt(i));
			graphics.text(font, ch, px, y + 20, st.colorAt(i, len, now), false);
			px += Ui.width(font, ch);
		}
	}

	private String previewText(Module m) {
		String prefix = m.style().prefix().isBlank() ? defaultPrefix(m) : m.style().prefix().trim();
		String body = switch (m.id()) {
			case "fps" -> "240";
			case "ping" -> "18 ms";
			case "cps" -> "12 | 8";
			case "tps" -> "20.0";
			case "speed" -> "5.61 m/s";
			case "coordinates" -> "128 / 64 / -42  ·  Plains";
			case "time" -> "14:25";
			case "server-ip" -> "play.valkaw.gg";
			case "pc-info" -> "CPU 24% · RAM 42%";
			case "block-outline" -> "Block Outline";
			default -> m.name();
		};
		if (prefix.isEmpty() || m.id().equals("block-outline")) {
			return body;
		}
		return prefix + ": " + body;
	}

	private static String defaultPrefix(Module m) {
		return switch (m.id()) {
			case "coordinates" -> "XYZ";
			case "fps" -> "FPS";
			case "ping" -> "PING";
			case "cps" -> "CPS";
			case "tps" -> "TPS";
			case "speed" -> "SPEED";
			default -> "";
		};
	}

	private void drawSection(GuiGraphicsExtractor graphics, Font font, int x, int y, int w, String label) {
		Ui.text(graphics, font, label, x + 2, y + 3, Ui.MUTED);
		int rx = x + Ui.width(font, label) + 10;
		if (rx < x + w - 4) {
			graphics.fill(rx, y + 7, x + w, y + 8, Ui.LINE_SOFT);
		}
	}

	private void drawRowBox(GuiGraphicsExtractor graphics, int x, int y, int w, int h, boolean hot) {
		Ui.round(graphics, x, y, w, h, 7, hot ? 0x26FFFFFF : Ui.LINE_SOFT);
		Ui.round(graphics, x + 1, y + 1, w - 2, h - 2, 6, hot ? 0xFF1E2431 : 0xFF151B27);
	}

	private void drawSettingRow(GuiGraphicsExtractor graphics, Font font, int rowIdx, Setting s,
			int x, int y, int w, int h, int mouseX, int mouseY, float dt, int accent) {
		boolean hot = over(mouseX, mouseY, x, y, w, h);
		drawRowBox(graphics, x, y, w, h, hot);
		int labelY = y + (h - 9) / 2;

		switch (s.type()) {
			case TOGGLE -> {
				Ui.text(graphics, font, Ui.fit(font, s.label(), w - 54), x + 10, labelY, hot ? Ui.TEXT : Ui.TEXT_2);
				Ui.Anim anim = toggleAnims.computeIfAbsent("t:" + s.label(), k -> new Ui.Anim(s.bool() ? 1.0F : 0.0F));
				anim.to(s.bool() ? 1.0F : 0.0F).speed(18.0F);
				Ui.toggle(graphics, x + w - 32, y + (h - 12) / 2, anim.update(dt), accent);
			}
			case SLIDER -> {
				Ui.text(graphics, font, Ui.fit(font, s.label(), w - 190), x + 10, y + 6, Ui.TEXT);
				Ui.text(graphics, font, "Click value to type", x + 10, y + 18, Ui.MUTED);

				int pillW = 54;
				int pillX = x + w - 10 - pillW;
				int pillY = y + 7;
				String id = "slider:" + rowIdx;
				boolean editingHere = id.equals(editId);
				drawInlineField(graphics, font, pillX, pillY, pillW, 18, editingHere ? editBuffer : s.value(),
						editingHere, accent, true);

				int barW = Math.min(130, Math.max(70, w - 210));
				int barX = pillX - 10 - barW;
				double t = s.max() <= s.min() ? 0 : (s.number() - s.min()) / (s.max() - s.min());
				Ui.slider(graphics, barX, y + 16, barW, (float) Math.max(0, Math.min(1, t)), accent);
			}
			case SEGMENT -> {
				Ui.text(graphics, font, Ui.fit(font, s.label(), w - 140), x + 10, labelY, Ui.TEXT_2);
				int rx = x + w - 8;
				List<String> opts = s.options();
				for (int i = opts.size() - 1; i >= 0; i--) {
					String opt = opts.get(i);
					int bw = Ui.width(font, opt) + 14;
					rx -= bw;
					boolean active = s.selected() == i;
					boolean bHot = over(mouseX, mouseY, rx, y + 5, bw, 16);
					Ui.round(graphics, rx, y + 5, bw, 16, 5,
							active ? Ui.alpha(accent, 0.22F) : bHot ? 0x1AFFFFFF : 0x0CFFFFFF);
					if (active) {
						Ui.roundOutline(graphics, rx, y + 5, bw, 16, 5, Ui.alpha(accent, 0.55F));
					}
					Ui.textCenter(graphics, font, opt, rx + bw / 2, y + 9, active ? accent : Ui.MUTED);
					rx -= 4;
				}
			}
			case CHOICE -> {
				Ui.text(graphics, font, Ui.fit(font, s.label(), w - 120), x + 10, labelY, hot ? Ui.TEXT : Ui.TEXT_2);
				String val = s.value();
				int bw = Ui.width(font, val) + 22;
				Ui.round(graphics, x + w - 8 - bw, y + 5, bw, 16, 5, hot ? 0x22FFFFFF : 0x12FFFFFF);
				Ui.text(graphics, font, val, x + w - bw, y + 9, Ui.GREEN);
				Ui.chevron(graphics, x + w - 16, y + 10, Ui.MUTED, true);
			}
			case TEXT -> {
				Ui.text(graphics, font, Ui.fit(font, s.label(), w - 140), x + 10, labelY, Ui.TEXT_2);
				String id = "setting:" + rowIdx;
				boolean editingHere = id.equals(editId);
				int fw = Math.min(160, Math.max(90, w / 2 - 20));
				drawInlineField(graphics, font, x + w - 8 - fw, y + 4, fw, 18,
						editingHere ? editBuffer : s.value(), editingHere, accent, false);
			}
			case BUTTON -> {
				Ui.text(graphics, font, Ui.fit(font, s.label(), w - 100), x + 10, labelY, hot ? Ui.TEXT : Ui.TEXT_2);
				String val = s.value();
				int bw = Ui.width(font, val) + 18;
				Ui.round(graphics, x + w - 8 - bw, y + 5, bw, 16, 5, hot ? accent : Ui.alpha(accent, 0.22F));
				Ui.textCenter(graphics, font, val, x + w - 8 - bw / 2, y + 9, hot ? Ui.INK : accent);
			}
			default -> {
			}
		}
	}

	private void drawStyleGlobalRow(GuiGraphicsExtractor graphics, Font font, int x, int y, int w, int h,
			int mouseX, int mouseY, float dt) {
		boolean hot = over(mouseX, mouseY, x, y, w, h);
		drawRowBox(graphics, x, y, w, h, hot);
		Ui.text(graphics, font, "Use Global Colour", x + 10, y + 9, Ui.TEXT_2);

		int btnW = Ui.width(font, "Edit Global") + 14;
		int btnX = x + w - 42 - btnW;
		boolean btnHot = over(mouseX, mouseY, btnX, y + 5, btnW, 16);
		Ui.round(graphics, btnX, y + 5, btnW, 16, 5, btnHot ? Ui.alpha(Ui.ACCENT, 0.24F) : 0x12FFFFFF);
		Ui.textCenter(graphics, font, "Edit Global", btnX + btnW / 2, y + 9, Ui.ACCENT);

		boolean on = module.style().useGlobal();
		Ui.Anim anim = toggleAnims.computeIfAbsent("global:use", k -> new Ui.Anim(on ? 1.0F : 0.0F));
		anim.to(on ? 1.0F : 0.0F).speed(18.0F);
		Ui.toggle(graphics, x + w - 32, y + 7, anim.update(dt), Ui.GREEN);
	}

	private void drawUsingGlobalNote(GuiGraphicsExtractor graphics, Font font, int x, int y, int w, int h) {
		Ui.round(graphics, x, y, w, h, 7, 0xFF131A26);
		Ui.text(graphics, font, Ui.fit(font, "Using shared Global Style — click Edit Global to customize.", w - 20),
				x + 10, y + 9, Ui.MUTED);
	}

	private void drawModeRow(GuiGraphicsExtractor graphics, Font font, int x, int y, int w, int h,
			int mouseX, int mouseY, int accent) {
		drawRowBox(graphics, x, y, w, h, false);
		Ui.text(graphics, font, "Mode", x + 10, y + 9, Ui.TEXT_2);
		TextStyle st = targetStyle();
		int rx = x + w - 8;
		for (int i = MODES.length - 1; i >= 0; i--) {
			TextStyle.Mode m = MODES[i];
			String lbl = m.name();
			int bw = Ui.width(font, lbl) + 10;
			rx -= bw;
			boolean active = st.mode() == m;
			boolean bHot = over(mouseX, mouseY, rx, y + 5, bw, 16);
			Ui.round(graphics, rx, y + 5, bw, 16, 5,
					active ? Ui.alpha(accent, 0.22F) : bHot ? 0x1AFFFFFF : 0x0CFFFFFF);
			if (active) {
				Ui.roundOutline(graphics, rx, y + 5, bw, 16, 5, Ui.alpha(accent, 0.55F));
			}
			Ui.textCenter(graphics, font, lbl, rx + bw / 2, y + 9, active ? accent : Ui.MUTED);
			rx -= 3;
		}
	}

	private void drawPaletteCard(GuiGraphicsExtractor graphics, Font font, int x, int y, int w, int h,
			int mouseX, int mouseY, long now, int accent) {
		drawRowBox(graphics, x, y, w, h, false);
		TextStyle st = targetStyle();
		boolean twoColor = st.mode() == TextStyle.Mode.GRADIENT || st.mode() == TextStyle.Mode.PULSE;
		if (!twoColor) {
			color2 = false;
		}

		int cy = y + 6;
		int cx = x + 8;
		int chipH = 18;
		int c1W = 104;
		String c1Val = st.mode() == TextStyle.Mode.BASIC ? st.basic() : TextStyle.hex(st.primary());
		boolean c1Edit = "hex1".equals(editId);
		drawColorChip(graphics, font, cx, cy, c1W, chipH, st.primary(), "C1", c1Edit ? editBuffer : c1Val,
				!color2, c1Edit, accent);
		cx += c1W + 6;

		if (twoColor) {
			int c2W = 104;
			String c2Val = TextStyle.hex(st.secondary());
			boolean c2Edit = "hex2".equals(editId);
			drawColorChip(graphics, font, cx, cy, c2W, chipH, st.secondary(), "C2", c2Edit ? editBuffer : c2Val,
					color2, c2Edit, accent);
			cx += c2W + 6;
		}

		if (globalMode) {
			int rightW = x + w - 8 - cx;
			boolean applied = now < appliedUntil;
			String lbl = applied ? "Applied!" : "Apply to all HUD";
			boolean bHot = over(mouseX, mouseY, cx, cy, rightW, chipH);
			Ui.round(graphics, cx, cy, rightW, chipH, 5,
					applied ? Ui.alpha(Ui.GREEN, 0.24F) : bHot ? Ui.alpha(accent, 0.28F) : Ui.alpha(accent, 0.16F));
			Ui.roundOutline(graphics, cx, cy, rightW, chipH, 5, Ui.alpha(applied ? Ui.GREEN : accent, 0.55F));
			Ui.textCenter(graphics, font, Ui.fit(font, lbl, rightW - 8), cx + rightW / 2, cy + 5,
					applied ? Ui.GREEN : accent);
		} else if (hasPrefix()) {
			int rightW = x + w - 8 - cx;
			if (rightW >= 68) {
				boolean pEdit = "prefix".equals(editId);
				String pVal = pEdit ? editBuffer : (module.style().prefix().isEmpty() ? "Prefix..." : module.style().prefix());
				drawInlineField(graphics, font, cx, cy, rightW, chipH, pVal, pEdit, accent, false);
			}
		}

		// 16 color swatches on a single clean row
		int gap = 3;
		int swW = (w - 16 - gap * 15) / 16;
		int swY = y + 30;
		int selected = st.mode() == TextStyle.Mode.BASIC ? st.color() : (color2 ? st.secondary() : st.primary());
		for (int i = 0; i < 16; i++) {
			int px = x + 8 + i * (swW + gap);
			ChatFormatting fmt = ChatFormatting.getByCode(CODES.charAt(i));
			Integer rgb = fmt == null ? null : ValkawClient.formattingRgb(fmt);
			int col = rgb == null ? 0xFFFFFFFF : 0xFF000000 | rgb;
			Ui.round(graphics, px, swY, swW, 15, 3, col);
			if ((selected & 0xFFFFFF) == (col & 0xFFFFFF)) {
				graphics.outline(px - 1, swY - 1, swW + 2, 17, 0xFFFFFFFF);
			}
		}
	}

	private void drawColorChip(GuiGraphicsExtractor graphics, Font font, int x, int y, int w, int h,
			int color, String tag, String text, boolean active, boolean editing, int accent) {
		Ui.round(graphics, x, y, w, h, 5, editing ? 0xFF1A2233 : active ? Ui.alpha(accent, 0.16F) : 0xFF1B2336);
		if (active || editing) {
			Ui.roundOutline(graphics, x, y, w, h, 5, Ui.alpha(accent, editing ? 0.9F : 0.6F));
		}
		Ui.round(graphics, x + 4, y + 3, 12, 12, 3, color | 0xFF000000);
		Ui.text(graphics, font, tag, x + 20, y + 5, Ui.MUTED);
		String shown = Ui.fit(font, text, w - 38);
		Ui.text(graphics, font, shown, x + 36, y + 5, editing ? accent : Ui.TEXT);
		if (editing && (System.currentTimeMillis() / 500) % 2 == 0) {
			int caret = Math.min(x + w - 4, x + 36 + Ui.width(font, shown) + 1);
			graphics.fill(caret, y + 4, caret + 1, y + h - 4, accent);
		}
	}

	private void drawInlineField(GuiGraphicsExtractor graphics, Font font, int x, int y, int w, int h,
			String text, boolean editing, int accent, boolean center) {
		Ui.round(graphics, x, y, w, h, 5, editing ? 0xFF1D2638 : 0xFF1A2130);
		Ui.roundOutline(graphics, x, y, w, h, 5, editing ? Ui.alpha(accent, 0.9F) : Ui.LINE);
		int maxTextW = Math.max(8, w - 10);
		String shown = editing ? fitTail(font, text, maxTextW) : Ui.fit(font, text, maxTextW);
		int shownW = Ui.width(font, shown);
		int textX = center ? x + (w - shownW) / 2 : x + 5;
		if (editing && editSelectedAll && !shown.isEmpty()) {
			graphics.fill(Math.max(x + 2, textX - 1), y + 3, Math.min(x + w - 2, textX + shownW + 1), y + h - 3,
					Ui.alpha(accent, 0.24F));
		}
		int col = editing ? accent : (text.equals("Prefix...") ? Ui.MUTED : Ui.TEXT);
		Ui.text(graphics, font, shown, textX, y + 5, col);
		if (editing && !editSelectedAll && (System.currentTimeMillis() / 500) % 2 == 0) {
			int caret = Math.min(x + w - 4, textX + shownW + 1);
			graphics.fill(caret, y + 4, caret + 1, y + h - 4, accent);
		}
	}

	private static String fitTail(Font font, String text, int maxW) {
		if (text == null || text.isEmpty()) {
			return "";
		}
		int start = 0;
		int len = text.length();
		while (start < len && Ui.width(font, text.substring(start)) > maxW) {
			start += Character.charCount(text.codePointAt(start));
		}
		return text.substring(start);
	}

	private void drawKeybindRow(GuiGraphicsExtractor graphics, Font font, Host host,
			int x, int y, int w, int h, int mouseX, int mouseY, int accent) {
		boolean hot = over(mouseX, mouseY, x, y, w, h);
		drawRowBox(graphics, x, y, w, h, hot);
		Ui.text(graphics, font, "Shortcut", x + 10, y + 9, Ui.TEXT_2);
		String key = bindingModuleKey ? "PRESS KEY" : host.keyLabel(module.key());
		int bw = Math.max(40, Ui.width(font, key) + 16);
		Ui.round(graphics, x + w - 8 - bw, y + 5, bw, 16, 5,
				bindingModuleKey ? Ui.alpha(accent, 0.28F) : 0x14FFFFFF);
		if (bindingModuleKey) {
			Ui.roundOutline(graphics, x + w - 8 - bw, y + 5, bw, 16, 5, accent);
		}
		Ui.textCenter(graphics, font, key, x + w - 8 - bw / 2, y + 9, bindingModuleKey ? accent : Ui.TEXT);
	}

	private void drawAtAdd(GuiGraphicsExtractor graphics, Font font, int x, int y, int w, int h,
			int mouseX, int mouseY, int accent) {
		boolean hot = over(mouseX, mouseY, x, y, w, h);
		drawRowBox(graphics, x, y, w, h, hot);
		Ui.textCenter(graphics, font, "+ ADD LINE", x + w / 2, y + 9, hot ? accent : Ui.MUTED);
	}

	private void drawAtEntry(GuiGraphicsExtractor graphics, Font font, Host host, int ei,
			int x, int y, int w, int h, int mouseX, int mouseY, int accent) {
		AutoTextModule.Entry entry = atEntries.get(ei);
		boolean hot = over(mouseX, mouseY, x, y, w, h);
		drawRowBox(graphics, x, y, w, h, hot);
		Ui.text(graphics, font, (ei + 1) + ".", x + 8, y + 9, Ui.MUTED);

		String id = "at:" + ei;
		boolean editingHere = id.equals(editId);
		String key = atBinding == ei ? "PRESS..." : atKeyLabel(host, entry);
		int kw = Math.max(38, Ui.width(font, key) + 14);
		int fieldW = Math.max(60, w - 32 - kw - 26);
		drawInlineField(graphics, font, x + 26, y + 4, fieldW, 18,
				editingHere ? editBuffer : (entry.text.isEmpty() ? "(empty)" : entry.text), editingHere, accent, false);

		int kx = x + w - 26 - kw;
		Ui.round(graphics, kx, y + 5, kw, 16, 5, atBinding == ei ? Ui.alpha(accent, 0.25F) : 0x14FFFFFF);
		Ui.textCenter(graphics, font, key, kx + kw / 2, y + 9, atBinding == ei ? accent : Ui.MUTED);

		boolean delHot = over(mouseX, mouseY, x + w - 20, y + 5, 16, 16);
		Ui.round(graphics, x + w - 20, y + 5, 16, 16, 4, delHot ? Ui.alpha(Ui.RED, 0.20F) : 0x0CFFFFFF);
		Ui.closeIcon(graphics, x + w - 15, y + 10, delHot ? Ui.RED : Ui.MUTED);
	}

	private void drawGlobalLayout(GuiGraphicsExtractor graphics, Font font, Host host,
			int x, int y, int w, int h, int mouseX, int mouseY) {
		int gap = 6;
		int cw = (w - gap * 2) / 3;
		drawMiniCard(graphics, font, x, y, cw, h, "Editor Key", "Rebind shortcut",
				host.keyLabel(ModuleManager.get().editorKey()), Ui.ACCENT,
				over(mouseX, mouseY, x, y, cw, h));
		int x2 = x + cw + gap;
		drawMiniCard(graphics, font, x2, y, cw, h, "HUD Editor", "Drag & snap",
				"OPEN", Ui.GREEN, over(mouseX, mouseY, x2, y, cw, h));
		int x3 = x2 + cw + gap;
		drawMiniCard(graphics, font, x3, y, w - (cw + gap) * 2, h, "Positions", "Restore defaults",
				"RESET", Ui.RED, over(mouseX, mouseY, x3, y, w - (cw + gap) * 2, h));
	}

	private void drawMiniCard(GuiGraphicsExtractor graphics, Font font, int x, int y, int w, int h,
			String title, String sub, String badge, int col, boolean hot) {
		drawRowBox(graphics, x, y, w, h, hot);
		Ui.text(graphics, font, Ui.fit(font, title, w - 16), x + 8, y + 8, Ui.TEXT);
		Ui.text(graphics, font, Ui.fit(font, sub, w - 16), x + 8, y + 20, Ui.MUTED);
		int bw = Math.min(w - 16, Math.max(40, Ui.width(font, badge) + 14));
		Ui.round(graphics, x + 8, y + h - 22, bw, 15, 4, Ui.alpha(col, hot ? 0.30F : 0.16F));
		Ui.textCenter(graphics, font, Ui.fit(font, badge, bw - 6), x + 8 + bw / 2, y + h - 18, col);
	}

	// --------------------------------------------------------------- input

	boolean mouseClicked(Font font, Host host, int mX, int gTop, int mW, int gH, double mx, double my) {
		// Header actions
		if (!globalMode && over(mx, my, backX, backY, backW, backH)) {
			commitEdit();
			cancelBindings();
			host.click();
			host.backToGrid();
			return true;
		}
		if (over(mx, my, closeX, closeY, closeW, closeH)) {
			commitEdit();
			cancelBindings();
			return false; // let ClientSettingsScreen close
		}
		if (over(mx, my, resetX, resetY, resetW, resetH)) {
			commitEdit();
			cancelBindings();
			toggleAnims.clear();
			host.click();
			if (globalMode) {
				ModuleManager.get().resetGlobalStyle();
			} else if (module != null) {
				module.resetOptions();
				if (module instanceof AutoTextModule at) {
					atEntries = new ArrayList<>();
					for (AutoTextModule.Entry entry : at.entries()) {
						atEntries.add(new AutoTextModule.Entry(entry.text, entry.key, entry.mods));
					}
				}
				ModuleManager.get().save();
			}
			return true;
		}
		if (toggleShown && over(mx, my, toggleX - 2, toggleY - 2, 28, 16)) {
			commitEdit();
			cancelBindings();
			module.toggle();
			ModuleManager.get().save();
			host.click();
			return true;
		}

		// Commit any active inline edit when clicking somewhere else
		String prevEdit = editId;
		commitEdit();

		if (my < gTop || my >= gTop + gH || mx < mX || mx >= mX + mW) {
			boolean hadBind = bindingModuleKey || atBinding >= 0;
			cancelBindings();
			return prevEdit != null || hadBind;
		}

		buildLayout(host);
		for (int i = 0; i < layoutRows.size(); i++) {
			Row row = layoutRows.get(i);
			int y = gTop + Math.round(row.y() - scroll);
			if (my < y || my >= y + row.h()) {
				continue;
			}
			if (row.kind() != Kind.KEYBIND) {
				bindingModuleKey = false;
			}
			if (row.kind() != Kind.AT_ENTRY) {
				atBinding = -1;
			}
			return clickRow(font, host, i, row, mX, y, mW, mx, my);
		}
		cancelBindings();
		return true;
	}

	private boolean clickRow(Font font, Host host, int rowIdx, Row row,
			int x, int y, int w, double mx, double my) {
		int h = row.h();
		switch (row.kind()) {
			case SETTING -> {
				Setting s = row.setting();
				switch (s.type()) {
					case TOGGLE -> {
						s.cycle();
						ModuleManager.get().save();
						host.click();
					}
					case CHOICE, BUTTON -> {
						s.cycle();
						ModuleManager.get().save();
						host.click();
					}
					case SEGMENT -> {
						int rx = x + w - 8;
						List<String> opts = s.options();
						for (int i = opts.size() - 1; i >= 0; i--) {
							int bw = Ui.width(font, opts.get(i)) + 14;
							rx -= bw;
							if (over(mx, my, rx, y + 5, bw, 16)) {
								s.pick(i);
								ModuleManager.get().save();
								host.click();
								return true;
							}
							rx -= 4;
						}
					}
					case SLIDER -> {
						int pillW = 54;
						int pillX = x + w - 10 - pillW;
						if (over(mx, my, pillX, y + 6, pillW, 20)) {
							beginEdit("slider:" + rowIdx, s.value(), 10, val -> {
								s.setSliderText(val);
								ModuleManager.get().save();
							});
							return true;
						}
						int barW = Math.min(130, Math.max(70, w - 210));
						int barX = pillX - 10 - barW;
						if (mx >= barX - 6 && mx <= barX + barW + 6) {
							draggingSlider = s;
							draggingBarX = barX;
							draggingBarW = barW;
							applySlider(s, mx);
						}
					}
					case TEXT -> {
						int fw = Math.min(160, Math.max(90, w / 2 - 20));
						if (over(mx, my, x + w - 8 - fw, y + 2, fw, 22)) {
							beginEdit("setting:" + rowIdx, s.value(), 64, val -> {
								s.setText(val);
								ModuleManager.get().save();
							});
						}
					}
					default -> {
					}
				}
				return true;
			}
			case STYLE_GLOBAL -> {
				int btnW = Ui.width(font, "Edit Global") + 14;
				int btnX = x + w - 42 - btnW;
				if (over(mx, my, btnX, y + 4, btnW, 18)) {
					host.click();
					host.openGlobal();
					return true;
				}
				module.style().setUseGlobal(!module.style().useGlobal());
				ModuleManager.get().save();
				host.click();
				return true;
			}
			case STYLE_MODE -> {
				TextStyle st = targetStyle();
				int rx = x + w - 8;
				for (int i = MODES.length - 1; i >= 0; i--) {
					int bw = Ui.width(font, MODES[i].name()) + 10;
					rx -= bw;
					if (over(mx, my, rx, y + 4, bw, 18)) {
						st.setMode(MODES[i]);
						ModuleManager.get().save();
						host.click();
						return true;
					}
					rx -= 3;
				}
				return true;
			}
			case STYLE_PALETTE -> {
				TextStyle st = targetStyle();
				boolean twoColor = st.mode() == TextStyle.Mode.GRADIENT || st.mode() == TextStyle.Mode.PULSE;
				int cy = y + 6;
				int cx = x + 8;
				int chipH = 18;
				int c1W = 104;
				if (over(mx, my, cx, cy, c1W, chipH)) {
					color2 = false;
					if (mx >= cx + 34) {
						beginEdit("hex1", st.mode() == TextStyle.Mode.BASIC ? st.basic() : TextStyle.hex(st.primary()),
								9, val -> {
									if (st.mode() == TextStyle.Mode.BASIC) {
										st.setBasic(val);
									} else {
										st.setPrimary(TextStyle.parseColor(val, st.primary()));
									}
									ModuleManager.get().save();
								});
					}
					return true;
				}
				cx += c1W + 6;
				if (twoColor) {
					int c2W = 104;
					if (over(mx, my, cx, cy, c2W, chipH)) {
						color2 = true;
						if (mx >= cx + 34) {
							beginEdit("hex2", TextStyle.hex(st.secondary()), 9, val -> {
								st.setSecondary(TextStyle.parseColor(val, st.secondary()));
								ModuleManager.get().save();
							});
						}
						return true;
					}
					cx += c2W + 6;
				}
				int rightW = x + w - 8 - cx;
				if (globalMode && over(mx, my, cx, cy, rightW, chipH)) {
					ModuleManager.get().applyGlobalToAllHud();
					appliedUntil = System.currentTimeMillis() + 1600L;
					host.click();
					return true;
				}
				if (!globalMode && hasPrefix() && rightW >= 68 && over(mx, my, cx, cy, rightW, chipH)) {
					beginEdit("prefix", module.style().prefix(), 24, val -> {
						module.style().setPrefix(val);
						ModuleManager.get().save();
					});
					return true;
				}

				int gap = 3;
				int swW = (w - 16 - gap * 15) / 16;
				int swY = y + 30;
				for (int i = 0; i < 16; i++) {
					int px = x + 8 + i * (swW + gap);
					if (over(mx, my, px, swY, swW, 15)) {
						char code = CODES.charAt(i);
						ChatFormatting fmt = ChatFormatting.getByCode(code);
						Integer rgb = fmt == null ? null : ValkawClient.formattingRgb(fmt);
						int col = rgb == null ? 0xFFFFFFFF : 0xFF000000 | rgb;
						if (st.mode() == TextStyle.Mode.BASIC) {
							st.setBasic("&" + code);
						} else if (color2 && twoColor) {
							st.setSecondary(col);
						} else {
							st.setPrimary(col);
						}
						ModuleManager.get().save();
						host.click();
						return true;
					}
				}
				return true;
			}
			case KEYBIND -> {
				bindingModuleKey = !bindingModuleKey;
				host.click();
				return true;
			}
			case AT_ADD -> {
				atBinding = -1;
				atEntries.add(0, new AutoTextModule.Entry());
				applyAt();
				beginEdit("at:0", "", AutoTextModule.MAX_TEXT_LENGTH, val -> {
					if (!atEntries.isEmpty()) {
						atEntries.get(0).text = val;
						applyAt();
						ModuleManager.get().save();
					}
				});
				host.click();
				return true;
			}
			case AT_ENTRY -> {
				int ei = row.atIndex();
				AutoTextModule.Entry entry = atEntries.get(ei);
				if (over(mx, my, x + w - 20, y + 5, 16, 16)) {
					if (atBinding == ei) {
						atBinding = -1;
					} else if (ei < atBinding) {
						atBinding--;
					}
					atEntries.remove(ei);
					applyAt();
					ModuleManager.get().save();
					host.click();
					return true;
				}
				String key = atBinding == ei ? "PRESS..." : atKeyLabel(host, entry);
				int kw = Math.max(38, Ui.width(font, key) + 14);
				int kx = x + w - 26 - kw;
				if (over(mx, my, kx, y + 5, kw, 16)) {
					atBinding = atBinding == ei ? -1 : ei;
					host.click();
					return true;
				}
				atBinding = -1;
				beginEdit("at:" + ei, entry.text, AutoTextModule.MAX_TEXT_LENGTH, val -> {
					if (ei < atEntries.size()) {
						atEntries.get(ei).text = val;
						applyAt();
						ModuleManager.get().save();
					}
				});
				return true;
			}
			case GLOBAL_LAYOUT -> {
				int gap = 6;
				int cw = (w - gap * 2) / 3;
				if (over(mx, my, x, y, cw, h)) {
					host.click();
					host.startEditorKeyBind();
				} else if (over(mx, my, x + cw + gap, y, cw, h)) {
					host.click();
					host.openHudEditor();
				} else if (over(mx, my, x + (cw + gap) * 2, y, w - (cw + gap) * 2, h)) {
					ModuleManager.get().resetPositions();
					host.click();
				}
				return true;
			}
			default -> {
				return true;
			}
		}
	}

	boolean mouseDragged(double mx) {
		if (draggingSlider != null) {
			applySlider(draggingSlider, mx);
			return true;
		}
		return false;
	}

	boolean mouseReleased() {
		if (draggingSlider != null) {
			draggingSlider = null;
			ModuleManager.get().save();
			return true;
		}
		return false;
	}

	boolean mouseScrolled(double scrollY, int gH) {
		float max = Math.max(0, contentH - gH);
		if (max <= 0) {
			return false;
		}
		scrollTarget = Math.max(0, Math.min(max, scrollTarget - (float) scrollY * 26.0F));
		return true;
	}

	boolean keyPressed(KeyEvent event, Host host) {
		int key = event.key();
		if (editId != null) {
			if (key == GLFW.GLFW_KEY_ESCAPE) {
				editId = null;
				editCommit = null;
				editSelectedAll = false;
				return true;
			}
			if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
				commitEdit();
				return true;
			}
			if (event.isSelectAll()) {
				editSelectedAll = true;
				return true;
			}
			if (event.isCopy()) {
				Minecraft.getInstance().keyboardHandler.setClipboard(editBuffer);
				return true;
			}
			if (event.isCut()) {
				Minecraft.getInstance().keyboardHandler.setClipboard(editBuffer);
				editBuffer = "";
				editSelectedAll = false;
				return true;
			}
			if (event.isPaste() || (key == GLFW.GLFW_KEY_V && (event.hasControlDown() || isCtrlDown()))) {
				if (editSelectedAll) {
					editBuffer = "";
					editSelectedAll = false;
				}
				editBuffer = appendClip(editBuffer, editMaxLen);
				return true;
			}
			if (key == GLFW.GLFW_KEY_BACKSPACE) {
				if (editSelectedAll || event.hasControlDown() || isCtrlDown()) {
					editBuffer = "";
				} else if (!editBuffer.isEmpty()) {
					editBuffer = dropLastCodePoint(editBuffer);
				}
				editSelectedAll = false;
				return true;
			}
			return true;
		}
		if (atBinding >= 0) {
			if (key == GLFW.GLFW_KEY_ESCAPE) {
				atEntries.get(atBinding).key = -1;
				atEntries.get(atBinding).mods = 0;
				atBinding = -1;
				applyAt();
				ModuleManager.get().save();
				return true;
			}
			if (isModifier(key)) {
				return true;
			}
			atEntries.get(atBinding).key = key;
			atEntries.get(atBinding).mods = currentMods();
			atBinding = -1;
			applyAt();
			ModuleManager.get().save();
			return true;
		}
		if (bindingModuleKey && module != null) {
			module.setKey(key == GLFW.GLFW_KEY_ESCAPE ? -1 : key);
			Keybinds.apply(module);
			bindingModuleKey = false;
			ModuleManager.get().save();
			return true;
		}
		return false;
	}

	boolean charTyped(CharacterEvent event) {
		if (editId == null) {
			return false;
		}
		if (event.codepoint() >= 32 && event.codepoint() != 127) {
			if (editSelectedAll) {
				editBuffer = "";
				editSelectedAll = false;
			}
			String typed = event.codepointAsString();
			if (editBuffer.length() + typed.length() <= editMaxLen) {
				editBuffer += typed;
			}
		}
		return true;
	}

	private void beginEdit(String id, String initial, int maxLen, Consumer<String> onCommit) {
		editId = id;
		editBuffer = initial == null ? "" : initial;
		editSelectedAll = false;
		editMaxLen = maxLen;
		editCommit = onCommit;
	}

	private void commitEdit() {
		if (editId != null && editCommit != null) {
			Consumer<String> fn = editCommit;
			String val = editBuffer;
			editId = null;
			editCommit = null;
			editSelectedAll = false;
			fn.accept(val);
		}
	}

	private static String appendClip(String base, int maxLen) {
		String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
		if (clip == null || clip.isEmpty()) {
			return base;
		}
		String clean = clip.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
		int room = Math.max(0, maxLen - base.length());
		if (room <= 0) {
			return base;
		}
		return base + (clean.length() > room ? clean.substring(0, room) : clean);
	}

	private static String dropLastCodePoint(String text) {
		int len = text.length();
		if (len == 0) {
			return text;
		}
		int cp = text.codePointBefore(len);
		return text.substring(0, len - Character.charCount(cp));
	}

	private void applySlider(Setting s, double mx) {
		double t = Math.max(0.0, Math.min(1.0, (mx - draggingBarX) / Math.max(1, draggingBarW)));
		double val = s.min() + t * (s.max() - s.min());
		if (s.step() > 0) {
			val = Math.round(val / s.step()) * s.step();
		}
		s.setNumber(Math.max(s.min(), Math.min(s.max(), val)));
	}

	private void applyAt() {
		if (module instanceof AutoTextModule at) {
			at.setEntries(atEntries);
		}
	}

	private String atKeyLabel(Host host, AutoTextModule.Entry entry) {
		if (entry.key < 0) {
			return "NONE";
		}
		StringBuilder sb = new StringBuilder();
		if ((entry.mods & AutoTextModule.MOD_CTRL) != 0) {
			sb.append("C+");
		}
		if ((entry.mods & AutoTextModule.MOD_SHIFT) != 0) {
			sb.append("S+");
		}
		if ((entry.mods & AutoTextModule.MOD_ALT) != 0) {
			sb.append("A+");
		}
		sb.append(host.keyLabel(entry.key));
		return sb.toString();
	}

	private static boolean isModifier(int key) {
		return key == GLFW.GLFW_KEY_LEFT_CONTROL || key == GLFW.GLFW_KEY_RIGHT_CONTROL
				|| key == GLFW.GLFW_KEY_LEFT_SHIFT || key == GLFW.GLFW_KEY_RIGHT_SHIFT
				|| key == GLFW.GLFW_KEY_LEFT_ALT || key == GLFW.GLFW_KEY_RIGHT_ALT;
	}

	private static boolean isCtrlDown() {
		Window w = Minecraft.getInstance().getWindow();
		return InputConstants.isKeyDown(w, GLFW.GLFW_KEY_LEFT_CONTROL)
				|| InputConstants.isKeyDown(w, GLFW.GLFW_KEY_RIGHT_CONTROL);
	}

	private static int currentMods() {
		Window w = Minecraft.getInstance().getWindow();
		int mods = 0;
		if (InputConstants.isKeyDown(w, GLFW.GLFW_KEY_LEFT_CONTROL)
				|| InputConstants.isKeyDown(w, GLFW.GLFW_KEY_RIGHT_CONTROL)) {
			mods |= AutoTextModule.MOD_CTRL;
		}
		if (InputConstants.isKeyDown(w, GLFW.GLFW_KEY_LEFT_SHIFT)
				|| InputConstants.isKeyDown(w, GLFW.GLFW_KEY_RIGHT_SHIFT)) {
			mods |= AutoTextModule.MOD_SHIFT;
		}
		if (InputConstants.isKeyDown(w, GLFW.GLFW_KEY_LEFT_ALT)
				|| InputConstants.isKeyDown(w, GLFW.GLFW_KEY_RIGHT_ALT)) {
			mods |= AutoTextModule.MOD_ALT;
		}
		return mods;
	}

	private static boolean over(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}
}
