package com.valkaw.client.mixin;

import com.valkaw.client.module.utility.FullbrightModule;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fullbright (renderer-agnostic): forces the lightmap state to maximum brightness
 * just before the UBO is written and puts the extracted values back at the end of
 * the call, so the shared {@link LightmapRenderState} never keeps our values.
 * <p>
 * Why this matters: 26.x only re-extracts the lightmap state when the extractor's
 * own dirty flag is set (once a tick). Writing zeroed fields into the state (the
 * old reset-on-toggle-off approach) left the UBO black until the next extraction,
 * which is the "world goes pitch black when fullbright is turned off" bug. With the
 * state restored every frame, turning fullbright off only needs one rebuild and the
 * real lightmap comes back on the very next frame.
 */
@Mixin(Lightmap.class)
public class LightmapMixin {
	// Values saved for the current frame; only valid while valkaw$saved is true.
	private static boolean valkaw$saved;
	private static boolean valkaw$needsUpdate;
	private static float valkaw$skyFactor;
	private static float valkaw$blockFactor;
	private static float valkaw$brightness;
	private static float valkaw$darknessEffectScale;
	private static float valkaw$nightVisionEffectIntensity;
	private static float valkaw$bossOverlayWorldDarkening;

	// Whether fullbright was applied on the previous frame, so exactly one lightmap
	// rebuild is forced when it turns off (render() skips work when !needsUpdate).
	private static boolean valkaw$wasBright;

	@Inject(method = "render", at = @At("HEAD"))
	private void valkaw$fullbright(LightmapRenderState state, CallbackInfo ci) {
		valkaw$saved = false;
		if (!FullbrightModule.isActive()) {
			// The state holds the real extracted values (they were restored at the end
			// of the last bright frame), so one rebuild is enough to put the normal
			// lightmap back. Do NOT touch the fields here: zeroing them makes the
			// lightmap pitch black for the frames until the next extraction.
			if (valkaw$wasBright) {
				state.needsUpdate = true;
				valkaw$wasBright = false;
			}
			return;
		}

		valkaw$saved = true;
		valkaw$wasBright = true;
		valkaw$needsUpdate = state.needsUpdate;
		valkaw$skyFactor = state.skyFactor;
		valkaw$blockFactor = state.blockFactor;
		valkaw$brightness = state.brightness;
		valkaw$darknessEffectScale = state.darknessEffectScale;
		valkaw$nightVisionEffectIntensity = state.nightVisionEffectIntensity;
		valkaw$bossOverlayWorldDarkening = state.bossOverlayWorldDarkening;

		state.needsUpdate = true;
		state.skyFactor = 1.0F;
		state.blockFactor = 1.0F;
		state.brightness = 15.0F;
		state.darknessEffectScale = 0.0F;
		state.nightVisionEffectIntensity = 1.0F;
		state.bossOverlayWorldDarkening = 0.0F;
	}

	@Inject(method = "render", at = @At("RETURN"))
	private void valkaw$restore(LightmapRenderState state, CallbackInfo ci) {
		if (!valkaw$saved) {
			return;
		}
		valkaw$saved = false;
		state.needsUpdate = valkaw$needsUpdate;
		state.skyFactor = valkaw$skyFactor;
		state.blockFactor = valkaw$blockFactor;
		state.brightness = valkaw$brightness;
		state.darknessEffectScale = valkaw$darknessEffectScale;
		state.nightVisionEffectIntensity = valkaw$nightVisionEffectIntensity;
		state.bossOverlayWorldDarkening = valkaw$bossOverlayWorldDarkening;
	}
}
