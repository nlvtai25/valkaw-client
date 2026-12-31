package com.valkaw.client.gui;

import com.valkaw.client.module.ModuleManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import com.valkaw.client.ValkawClient;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;

/** The per-line Copy buttons drawn over the chat, both focused and on the HUD. */
public final class ChatCopyButtons {
	private static final String LABEL = "Copy";
	private static final int HEIGHT = 9;
	private static final List<Entry> ENTRIES = new ArrayList<>();
	/** Prefix added by the Chat Timestamps module, dropped from the copied text. */
	private static final Pattern STAMP = Pattern.compile("^(?:[&§]#[0-9A-Fa-f]{6}|[&§].)*\\[\\d{1,2}:\\d{2}(:\\d{2})?(\\s?[AP]M)?\\](?:[&§][rR])?\\s?(?:[&§][rR])?");
	/** Legacy formatting codes stripped only when checking whether a line is effectively blank. */
	private static final Pattern CODES = Pattern.compile("[&§][0-9a-fA-Fk-oK-OrR]");
	/** Color value to legacy code, so a copied line keeps the colors the server sent. */
	private static final Map<Integer, ChatFormatting> BY_COLOR = new HashMap<>();
	private static final String HEX = "0123456789ABCDEF";
	/** codes() result per style; chat lines reuse the same handful of styles every frame. */
	private static final Map<Style, String> CODE_CACHE = new HashMap<>();
	/** Cached plain() strings per chat line; avoids rebuilding unchanged lines every frame. */
	private static final Map<FormattedCharSequence, String> PLAIN_CACHE = new IdentityHashMap<>();

	static {
		for (ChatFormatting formatting : ChatFormatting.values()) {
			Integer rgb = ValkawClient.formattingRgb(formatting);
			if (rgb != null) {
				BY_COLOR.put(rgb, formatting);
			}
		}
	}

	private ChatCopyButtons() {
	}

	public static int labelWidth(Font font) {
		return Ui.width(font, LABEL) + 6;
	}

	public static void clear() {
		ENTRIES.clear();
	}

	/** Draws the chip for one chat line; the pose stack is already in chat space. */
	public static void drawLine(GuiGraphicsExtractor graphics, int y, float opacity, FormattedCharSequence content) {
		// Vanilla only fades a line out, it keeps calling this, so stop with the text.
		if (!ModuleManager.isOn("copy-chat") || opacity < 0.05F) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		int contentWidth = minecraft.font.width(content);
		if (contentWidth <= 0) {
			return;
		}
		int x = contentWidth + 6;
		// Hit boxes and plain text are only needed when chat is focused and clickable.
		if (!(minecraft.gui.screen() instanceof ChatScreen)) {
			drawChip(graphics, minecraft.font, x, y, opacity);
			return;
		}
		String text = plain(content);
		float scale = minecraft.options.chatScale().get().floatValue();
		draw(graphics, minecraft.font, x, y, scale, text, opacity);
	}

	/**
	 * Draws the chip in chat space (the pose stack is already scaled by the chat scale) and
	 * remembers its screen-space rectangle for hit testing.
	 */
	public static void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, float scale, String text, float opacity) {
		if (ENTRIES.size() >= 128 || CODES.matcher(STAMP.matcher(text).replaceFirst("")).replaceAll("").isBlank()) {
			return;
		}
		int w = labelWidth(font);
		drawChip(graphics, font, x, y, opacity);
		ENTRIES.add(new Entry(
				(int) ((x + 4) * scale),
				(int) (y * scale),
				(int) Math.ceil(w * scale),
				(int) Math.ceil(HEIGHT * scale),
				text));
	}

	private static void drawChip(GuiGraphicsExtractor graphics, Font font, int x, int y, float opacity) {
		int w = labelWidth(font);
		Ui.round(graphics, x, y, w, HEIGHT, 3, Ui.alpha(Ui.SURFACE_3, opacity));
		graphics.outline(x, y, w, HEIGHT, Ui.alpha(Ui.LINE, opacity));
		Ui.text(graphics, font, LABEL, x + 3, y + 1, Ui.alpha(Ui.ACCENT, opacity));
	}

	/** Copies the line under the cursor; false when no chip was hit. */
	public static boolean click(double mouseX, double mouseY) {
		for (Entry entry : ENTRIES) {
			if (mouseX >= entry.x() && mouseX < entry.x() + entry.w()
					&& mouseY >= entry.y() && mouseY < entry.y() + entry.h()) {
				Minecraft minecraft = Minecraft.getInstance();
				minecraft.keyboardHandler.setClipboard(STAMP.matcher(entry.text()).replaceFirst(""));
				minecraft.gui.hud.setOverlayMessage(Component.literal("Chat Copied"), false);
				return true;
			}
		}
		return false;
	}

	/** Rebuilds the text with the & codes the line was rendered with. */
	private static String plain(FormattedCharSequence text) {
		String cached = PLAIN_CACHE.get(text);
		if (cached != null) {
			return cached;
		}
		StringBuilder out = new StringBuilder();
		String[] last = { "" };
		boolean[] started = { false };
		text.accept((index, style, codePoint) -> {
			String codes = codes(style);
			if (!started[0]) {
				out.append(codes);
				started[0] = true;
			} else if (!codes.equals(last[0])) {
				// Legacy codes are additive, so reset before switching style.
				out.append("&r").append(codes);
			}
			last[0] = codes;
			out.appendCodePoint(codePoint);
			return true;
		});
		String result = out.toString();
		if (PLAIN_CACHE.size() > 128) {
			PLAIN_CACHE.clear();
		}
		PLAIN_CACHE.put(text, result);
		return result;
	}

	private static String codes(Style style) {
		String cached = CODE_CACHE.get(style);
		if (cached != null) {
			return cached;
		}
		StringBuilder out = new StringBuilder();
		TextColor color = style.getColor();
		if (color != null) {
			ChatFormatting formatting = BY_COLOR.get(color.getValue());
			if (formatting != null) {
				out.append('&').append(ValkawClient.formattingCode(formatting));
			} else {
				// One "&#RRGGBB" token instead of the six-codepoint vanilla form.
				out.append("&#");
				appendHex(out, color.getValue() & 0xFFFFFF);
			}
		}
		if (style.isBold()) {
			out.append("&l");
		}
		if (style.isItalic()) {
			out.append("&o");
		}
		if (style.isUnderlined()) {
			out.append("&n");
		}
		if (style.isStrikethrough()) {
			out.append("&m");
		}
		if (style.isObfuscated()) {
			out.append("&k");
		}
		String result = out.toString();
		if (CODE_CACHE.size() > 256) {
			CODE_CACHE.clear();
		}
		CODE_CACHE.put(style, result);
		return result;
	}

	private static void appendHex(StringBuilder out, int rgb) {
		for (int shift = 20; shift >= 0; shift -= 4) {
			out.append(HEX.charAt((rgb >> shift) & 0xF));
		}
	}

	private record Entry(int x, int y, int w, int h, String text) {
	}
}
