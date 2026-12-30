package com.valkaw.client.mixin;

import com.mojang.blaze3d.font.GlyphInfo;
import com.valkaw.client.module.utility.MonoFontModule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Reduces bold double-stamp offset from 1.0px to 0.5px for JetBrains Mono so bold text stays crisp and breathable. */
@Mixin(targets = "net.minecraft.client.gui.Font$PreparedTextBuilder")
public class FontPreparedTextBuilderMixin {
	@Redirect(method = "accept(ILnet/minecraft/network/chat/Style;Lnet/minecraft/client/gui/font/glyphs/BakedGlyph;)Z",
			at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/font/GlyphInfo;getBoldOffset()F"))
	private float valkaw$monoBoldOffset(GlyphInfo info) {
		return MonoFontModule.shouldUseMono() ? 0.5F : info.getBoldOffset();
	}

	@Redirect(method = "accept(ILnet/minecraft/network/chat/Style;Lnet/minecraft/client/gui/font/glyphs/BakedGlyph;)Z",
			at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/font/GlyphInfo;getAdvance(Z)F"))
	private float valkaw$monoBoldAdvance(GlyphInfo info, boolean bold) {
		if (bold && MonoFontModule.shouldUseMono()) {
			return info.getAdvance() + 0.5F;
		}
		return info.getAdvance(bold);
	}
}
