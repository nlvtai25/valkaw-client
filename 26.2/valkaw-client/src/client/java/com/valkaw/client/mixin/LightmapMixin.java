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
	// Tracks whether fullbright was applied on the previous frame so we know when
	// it just turned off and the UBO still holds the forced-bright values.
	private static boolean valkaw$wasBright;

	@Inject(method = "render", at = @At("HEAD"))
	private void valkaw$fullbright(LightmapRenderState state, CallbackInfo ci) {
		boolean active = FullbrightModule.isActive();
		if (!active) {
			// When fullbright just turned off, the state still holds the forced
			// values from the last bright frame. Reset them to neutral AND force
			// one rebuild so vanilla writes the real-gamma lightmap to the UBO.
			if (valkaw$wasBright) {
				// Reset every field we touched back to neutral so vanilla's own
				// lightmap rebuild (triggered by needsUpdate) produces the real
				// gamma-driven lightmap instead of reusing our forced values.
				state.needsUpdate = true;
				state.skyFactor = 0.0F;
				state.blockFactor = 0.0F;
				state.brightness = 0.0F;
				state.darknessEffectScale = 1.0F;
				state.nightVisionEffectIntensity = 0.0F;
				state.bossOverlayWorldDarkening = 1.0F;
				valkaw$wasBright = false;
			}
			return;
		}
		valkaw$wasBright = true;
		state.needsUpdate = true;
		state.skyFactor = 1.0F;
		state.blockFactor = 1.0F;
		state.brightness = 15.0F;
		state.darknessEffectScale = 0.0F;
		state.nightVisionEffectIntensity = 1.0F;
		state.bossOverlayWorldDarkening = 0.0F;
	}
}
