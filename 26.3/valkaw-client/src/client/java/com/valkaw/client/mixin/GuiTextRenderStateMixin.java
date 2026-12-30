package com.valkaw.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.valkaw.client.module.utility.MonoFontModule;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Propagates {@link MonoFontModule}'s client UI/HUD scope from text submission into deferred
 * {@link GuiTextRenderState#ensurePrepared()} so {@code SCOPE = CLIENT} renders Valkaw UI/HUD
 * in JetBrains Mono while leaving vanilla/chat/server text untouched.
 */
@Mixin(GuiTextRenderState.class)
public class GuiTextRenderStateMixin {
	@Unique
	private boolean valkaw$clientMono;

	@Inject(method = "<init>", at = @At("TAIL"))
	private void valkaw$captureClientScope(CallbackInfo ci) {
		this.valkaw$clientMono = MonoFontModule.isInClientScope();
	}

	@WrapMethod(method = "ensurePrepared")
	private Font.PreparedText valkaw$applyClientScope(Operation<Font.PreparedText> original) {
		if (!this.valkaw$clientMono) {
			return original.call();
		}
		MonoFontModule.enterClientScope();
		try {
			return original.call();
		} finally {
			MonoFontModule.exitClientScope();
		}
	}
}
