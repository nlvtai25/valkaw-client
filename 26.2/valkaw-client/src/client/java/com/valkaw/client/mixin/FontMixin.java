package com.valkaw.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.font.GlyphInfo;
import com.valkaw.client.module.utility.MonoFontModule;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Redirects {@code minecraft:default} and {@code minecraft:uniform} to {@code valkawclient:mono}
 * when {@link MonoFontModule} is active and in scope, keeping custom/icon fonts untouched.
 * Applies identical small-caps normalization to both glyph preparation and width measurement.
 */
@Mixin(Font.class)
public class FontMixin {
	@Unique
	private static final FontDescription.Resource VALKAW_MONO =
			new FontDescription.Resource(Identifier.fromNamespaceAndPath("valkawclient", "mono"));
	@Unique
	private static final FontDescription.Resource UNIFORM_FONT =
			new FontDescription.Resource(Identifier.withDefaultNamespace("uniform"));

	@Unique
	private static boolean valkaw$isOverridableFont(FontDescription description) {
		return FontDescription.DEFAULT.equals(description) || UNIFORM_FONT.equals(description);
	}

	@ModifyVariable(method = "getGlyphSource", at = @At("HEAD"), argsOnly = true)
	private FontDescription valkaw$overrideFont(FontDescription description) {
		if (MonoFontModule.shouldUseMono() && valkaw$isOverridableFont(description)) {
			return VALKAW_MONO;
		}
		return description;
	}

	@WrapMethod(method = "prepareText(Ljava/lang/String;FFIZI)Lnet/minecraft/client/gui/Font$PreparedText;")
	private Font.PreparedText valkaw$wrapPrepareString(String text, float x, float y, int color, boolean shadow, int bg,
			Operation<Font.PreparedText> original) {
		boolean entered = MonoFontModule.shouldUseMono() && MonoFontModule.enterSmallCapsContext(text);
		try {
			return original.call(text, x, y, color, shadow, bg);
		} finally {
			MonoFontModule.exitSmallCapsContext(entered);
		}
	}

	@WrapMethod(method = "prepareText(Lnet/minecraft/util/FormattedCharSequence;FFIZZI)Lnet/minecraft/client/gui/Font$PreparedText;")
	private Font.PreparedText valkaw$wrapPrepareSeq(FormattedCharSequence text, float x, float y, int color,
			boolean shadow, boolean includeEmpty, int bg, Operation<Font.PreparedText> original) {
		boolean entered = MonoFontModule.shouldUseMono() && MonoFontModule.enterSmallCapsContext(text);
		try {
			return original.call(text, x, y, color, shadow, includeEmpty, bg);
		} finally {
			MonoFontModule.exitSmallCapsContext(entered);
		}
	}

	@WrapMethod(method = "width(Ljava/lang/String;)I")
	private int valkaw$wrapWidthString(String text, Operation<Integer> original) {
		boolean entered = MonoFontModule.shouldUseMono() && MonoFontModule.enterSmallCapsContext(text);
		try {
			return original.call(text);
		} finally {
			MonoFontModule.exitSmallCapsContext(entered);
		}
	}

	@WrapMethod(method = "width(Lnet/minecraft/network/chat/FormattedText;)I")
	private int valkaw$wrapWidthText(FormattedText text, Operation<Integer> original) {
		boolean entered = MonoFontModule.shouldUseMono() && MonoFontModule.enterSmallCapsContext(text);
		try {
			return original.call(text);
		} finally {
			MonoFontModule.exitSmallCapsContext(entered);
		}
	}

	@WrapMethod(method = "width(Lnet/minecraft/util/FormattedCharSequence;)I")
	private int valkaw$wrapWidthSeq(FormattedCharSequence text, Operation<Integer> original) {
		boolean entered = MonoFontModule.shouldUseMono() && MonoFontModule.enterSmallCapsContext(text);
		try {
			return original.call(text);
		} finally {
			MonoFontModule.exitSmallCapsContext(entered);
		}
	}

	@ModifyVariable(method = "getGlyph", at = @At("HEAD"), argsOnly = true)
	private int valkaw$normalizeGlyph(int codePoint, @Local(argsOnly = true) Style style) {
		if (MonoFontModule.shouldNormalizeSmallCaps() && valkaw$isOverridableFont(style.getFont())) {
			return MonoFontModule.normalizeSmallCaps(codePoint);
		}
		return codePoint;
	}

	@ModifyVariable(method = "lambda$new$0", at = @At("HEAD"), argsOnly = true)
	private int valkaw$normalizeWidth(int codePoint, @Local(argsOnly = true) Style style) {
		if (MonoFontModule.shouldNormalizeSmallCaps() && valkaw$isOverridableFont(style.getFont())) {
			return MonoFontModule.normalizeSmallCaps(codePoint);
		}
		return codePoint;
	}

	@Redirect(method = "lambda$new$0", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/font/GlyphInfo;getAdvance(Z)F"))
	private float valkaw$monoBoldAdvance(GlyphInfo info, boolean bold) {
		if (bold && MonoFontModule.shouldUseMono()) {
			return info.getAdvance() + 0.5F;
		}
		return info.getAdvance(bold);
	}
}
