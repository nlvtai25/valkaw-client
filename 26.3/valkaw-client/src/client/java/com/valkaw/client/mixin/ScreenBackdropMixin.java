package com.valkaw.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.valkaw.client.gui.ClientSettingsScreen;
import com.valkaw.client.gui.CrosshairEditorScreen;
import com.valkaw.client.gui.GlobalSettingsScreen;
import com.valkaw.client.gui.HudEditorScreen;
import com.valkaw.client.gui.ModuleOptionsScreen;
import com.valkaw.client.gui.ValkawMainMenu;
import com.valkaw.client.module.performance.MenuBackdropModule;
import com.valkaw.client.module.utility.MonoFontModule;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces the dim behind in-world menus with the opacity the player picked. */
@Mixin(Screen.class)
public class ScreenBackdropMixin {
	@Unique
	private static boolean valkaw$isClientScreen(Screen screen) {
		return screen instanceof ValkawMainMenu
				|| screen instanceof ClientSettingsScreen
				|| screen instanceof ModuleOptionsScreen
				|| screen instanceof GlobalSettingsScreen
				|| screen instanceof HudEditorScreen
				|| screen instanceof CrosshairEditorScreen;
	}

	@WrapMethod(method = "extractRenderStateWithTooltipAndSubtitles")
	private void valkaw$clientFontScope(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick,
			Operation<Void> original) {
		if (!valkaw$isClientScreen((Screen) (Object) this)) {
			original.call(graphics, mouseX, mouseY, partialTick);
			return;
		}
		MonoFontModule.enterClientScope();
		try {
			original.call(graphics, mouseX, mouseY, partialTick);
		} finally {
			MonoFontModule.exitClientScope();
		}
	}

	@Inject(method = "extractTransparentBackground", at = @At("HEAD"), cancellable = true)
	private void valkaw$menuBackdrop(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		int percent = MenuBackdropModule.backdrop();
		if (percent < 0) {
			return;
		}
		int alpha = Math.round(255 * (percent / 100.0F));
		if (alpha <= 0) {
			// Zero means no dim at all, so the screen draws straight onto the world.
			ci.cancel();
			return;
		}
		Screen screen = (Screen) (Object) this;
		int top = (alpha << 24) | 0x101010;
		int bottom = (Math.min(255, alpha + 12) << 24) | 0x101010;
		graphics.fillGradient(0, 0, screen.width, screen.height, top, bottom);
		ci.cancel();
	}
}
