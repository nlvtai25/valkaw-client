package com.valkaw.client.module.utility;

import com.valkaw.client.module.Category;
import com.valkaw.client.module.Module;
import com.valkaw.client.module.ModuleManager;
import org.lwjgl.glfw.GLFW;

/**
 * Fullbright effect, toggled by its keybind (G) as a self-contained function,
 * independent of the module's manual on/off switch. The brightness is applied by
 * LightmapMixin / LightTextureMixin via {@link #isActive()}.
 */
public class FullbrightModule extends Module {
	private boolean bright;

	public FullbrightModule() {
		super("fullbright", "Fullbright", Category.UTILITY);
		setKey(GLFW.GLFW_KEY_G);
	}

	@Override
	public boolean triggerOnKeyPress() {
		return true;
	}

	/** G toggles the brightness function directly; it never touches the enabled state. */
	@Override
	public void onKey() {
		bright = !bright;
		org.slf4j.LoggerFactory.getLogger("Valkaw").info("[Valkaw] Fullbright onKey -> bright={}", bright);
	}

	/** Whether the fullbright function is currently active. */
	public static boolean isActive() {
		Module module = ModuleManager.get().byId("fullbright");
		return module instanceof FullbrightModule fb && fb.bright;
	}

	@Override
	public void writeExtra(com.google.gson.JsonObject json) {
		super.writeExtra(json);
		json.addProperty("bright", bright);
	}

	@Override
	public void readExtra(com.google.gson.JsonObject json) {
		super.readExtra(json);
		if (json.has("bright")) {
			bright = json.get("bright").getAsBoolean();
		}
	}
}
