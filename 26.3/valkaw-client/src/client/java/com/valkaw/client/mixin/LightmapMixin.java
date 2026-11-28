package com.valkaw.client.mixin;

import com.valkaw.client.module.utility.FullbrightModule;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fullbright (renderer-agnostic): when the module is on, force the lightmap
 * UBO to maximum brightness and strip the darkness/boss overlay darkening
 * before it is written. This works even where the gamma option is bypassed
 * (VulkanMod reimplements the lightmap and ignores the gamma setting).
 */
@Mixin(Lightmap.class)
public class LightmapMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void valkaw$fullbright(LightmapRenderState state, CallbackInfo ci) {
		if (!FullbrightModule.isActive()) {
			return;
		}
		state.needsUpdate = true;
		state.skyFactor = 1.0F;
		state.blockFactor = 1.0F;
		state.brightness = 15.0F;
		state.darknessEffectScale = 0.0F;
		state.nightVisionEffectIntensity = 1.0F;
		state.bossOverlayWorldDarkening = 0.0F;
	}
}
