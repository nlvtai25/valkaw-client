package com.valkaw.client.module.hud;

import com.valkaw.client.hud.Hud;
import com.valkaw.client.module.HudModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;

public class SpeedModule extends HudModule {
	private double speed;
	private double lastX;
	private double lastY;
	private double lastZ;
	private boolean sampled;
	private Level lastLevel;
	private int cachedScaled = -1;
	private String cachedValue = "";

	public SpeedModule() {
		super("speed", "Speed", 3, 56);
	}

	@Override
	public void onEnable() {
		sampled = false;
		speed = 0;
		lastLevel = null;
	}

	@Override
	public void onTick() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			sampled = false;
			speed = 0;
			lastLevel = null;
			return;
		}
		Level level = player.level();
		double x = player.getX();
		double y = player.getY();
		double z = player.getZ();
		if (!sampled || level != lastLevel) {
			lastLevel = level;
			lastX = x;
			lastY = y;
			lastZ = z;
			speed = 0;
			sampled = true;
			return;
		}
		double dx = x - lastX;
		double dy = y - lastY;
		double dz = z - lastZ;
		double delta = Math.sqrt(dx * dx + dy * dy + dz * dz);
		lastX = x;
		lastY = y;
		lastZ = z;
		if (delta > 8.0) {
			speed = 0;
			return;
		}
		speed = speed * 0.75 + delta * 20.0 * 0.25;
	}

	@Override
	public void render(GuiGraphicsExtractor graphics, Font font) {
		int scaled = (int) Math.round(speed * 10.0);
		if (scaled != cachedScaled) {
			cachedScaled = scaled;
			cachedValue = (scaled / 10) + "." + Math.abs(scaled % 10) + " b/s";
		}
		w = Hud.chip(graphics, font, x, y, "Speed", cachedValue);
		h = 11;
	}
}
