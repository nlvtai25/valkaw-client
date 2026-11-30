package com.valkaw.client.mixin;

import com.valkaw.client.hud.InputState;
import com.valkaw.client.module.utility.FreelookModule;
import com.valkaw.client.module.utility.ZoomModule;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
	@Shadow
	private double accumulatedDX;
	@Shadow
	private double accumulatedDY;

	@Inject(method = "onScroll(JDD)V", at = @At("HEAD"), cancellable = true)
	private void valkaw$zoomScroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
		if (ZoomModule.adjustScroll(yOffset)) {
			ci.cancel();
		}
	}

	@Inject(method = "turnPlayer(D)V", at = @At("HEAD"), cancellable = true)
	private void valkaw$freelook(double partialTick, CallbackInfo ci) {
		if (FreelookModule.active()) {
			FreelookModule.rotate(accumulatedDX, accumulatedDY);
			ci.cancel();
		}
	}

	/** Feed every mouse-button event to InputState so CPS counts real presses. */
	@Inject(method = "onButton(JLnet/minecraft/client/input/MouseButtonInfo;I)V", at = @At("HEAD"))
	private void valkaw$cpsClick(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
		InputState.onPress(info.button(), action);
	}
}
