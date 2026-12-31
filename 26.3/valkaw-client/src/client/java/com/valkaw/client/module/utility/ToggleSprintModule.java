package com.valkaw.client.module.utility;

import com.mojang.blaze3d.platform.InputConstants;
import com.valkaw.client.keybinds.Keybinds;
import com.valkaw.client.module.Category;
import com.valkaw.client.module.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;

public class ToggleSprintModule extends Module {
	public ToggleSprintModule() {
		super("toggle-sprint", "Toggle Sprint", Category.UTILITY);
		setKey(InputConstants.KEY_V);
	}

	@Override
	public void resetOptions() {
		super.resetOptions();
		setKey(InputConstants.KEY_V);
		Keybinds.apply(this);
	}

	@Override
	public void onTick() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		if (player.input.hasForwardImpulse()
				&& !player.isShiftKeyDown()
				&& !player.isUsingItem()
				&& !player.hasEffect(MobEffects.BLINDNESS)
				&& !player.horizontalCollision
				&& (player.getFoodData().getFoodLevel() > 6 || player.getAbilities().mayfly)) {
			player.setSprinting(true);
		}
	}
}
