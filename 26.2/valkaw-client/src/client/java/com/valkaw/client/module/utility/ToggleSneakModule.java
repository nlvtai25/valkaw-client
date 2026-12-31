package com.valkaw.client.module.utility;

import com.valkaw.client.module.Category;
import com.valkaw.client.module.Module;
import net.minecraft.client.Minecraft;

public class ToggleSneakModule extends Module {
	private boolean holdingShift;

	public ToggleSneakModule() {
		super("toggle-sneak", "Toggle Sneak", Category.UTILITY);
	}

	@Override
	public void onTick() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gui.screen() != null) {
			if (holdingShift) {
				if (mc.options != null) {
					mc.options.keyShift.setDown(false);
				}
				holdingShift = false;
			}
			return;
		}
		mc.options.keyShift.setDown(true);
		holdingShift = true;
	}

	@Override
	public void onDisable() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.options != null) {
			mc.options.keyShift.setDown(false);
		}
		holdingShift = false;
	}
}
