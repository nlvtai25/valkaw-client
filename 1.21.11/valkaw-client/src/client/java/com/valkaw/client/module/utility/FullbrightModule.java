package com.valkaw.client.module.utility;

import com.google.gson.JsonObject;
import com.valkaw.client.keybinds.Keybinds;
import com.valkaw.client.module.Category;
import com.valkaw.client.module.Module;
import com.valkaw.client.module.ModuleManager;
import org.lwjgl.glfw.GLFW;

/**
 * Fullbright effect, unified with the module's enabled state and toggled by its
 * keybind (G) or the settings switch. The brightness is applied by
 * LightmapMixin / LightTextureMixin via {@link #isActive()}.
 */
public class FullbrightModule extends Module {
	public FullbrightModule() {
		super("fullbright", "Fullbright", Category.UTILITY);
		setKey(GLFW.GLFW_KEY_G);
	}

	@Override
	public boolean triggerOnKeyPress() {
		return true;
	}

	@Override
	public void onKey() {
		toggle();
		ModuleManager.get().save();
	}

	@Override
	public String status() {
		return isEnabled() ? "ON" : "OFF";
	}

	@Override
	public void resetOptions() {
		super.resetOptions();
		setEnabled(false);
		setKey(GLFW.GLFW_KEY_G);
		Keybinds.apply(this);
	}

	@Override
	public void readExtra(JsonObject json) {
		if (!json.has("enabled") && json.has("bright")) {
			setEnabled(json.get("bright").getAsBoolean());
		}
	}

	/** Whether the fullbright function is currently active. */
	public static boolean isActive() {
		Module module = ModuleManager.get().byId("fullbright");
		return module instanceof FullbrightModule fb && fb.isEnabled();
	}
}
