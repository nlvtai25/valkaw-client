package com.valkaw.client.module.utility;

import com.google.gson.JsonObject;
import com.valkaw.client.module.Category;
import com.valkaw.client.module.Module;
import com.valkaw.client.keybinds.Keybinds;
import com.valkaw.client.module.ModuleManager;
import com.valkaw.client.module.Setting;
import java.util.List;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Hold-to-zoom: overrides the FOV through {@code GameRendererMixin}, does not touch options.
 * The override is live only while the key is physically held, so a stale enabled flag
 * (world join, config load) can never leave the game zoomed in.
 */
public class ZoomModule extends Module {
	private static final double MIN_ZOOM = 1.0;
	private static final double MAX_ZOOM = 10.0;
	private static final double MIN_FOV = 10.0;
	private static final double MAX_FOV = 90.0;

	/** Saved zoom multiplier (higher = closer/stronger zoom), restored on the next hold. */
	private double zoomLevel = 3.0;
	/** Scroll offset for the current hold only; 0 means "not scrolled yet". */
	private double scrollZoom;

	public ZoomModule() {
		super("zoom", "Zoom", Category.UTILITY);
		setKey(InputConstants.KEY_C);
	}

	@Override
	public boolean keyOnly() {
		return true;
	}

	public static float fovOverride() {
		Module module = ModuleManager.get().byId("zoom");
		return module instanceof ZoomModule zoom && zoom.holding() ? zoom.targetFov() : -1.0F;
	}

	/** The scrolled value only lives while the key is held, so the saved point always wins. */
	private double activeZoom() {
		return scrollZoom > 0.0 ? scrollZoom : zoomLevel;
	}

	private float targetFov() {
		double baseFov = Minecraft.getInstance().options.fov().get();
		double fov = baseFov / Math.max(MIN_ZOOM, activeZoom());
		return (float) Math.max(MIN_FOV, Math.min(MAX_FOV, fov));
	}

	private boolean holding() {
		Minecraft mc = Minecraft.getInstance();
		return isEnabled() && mc.gui.screen() == null && Keybinds.down(this);
	}

	@Override
	public void onTick() {
		if (!holding()) {
			// Release drops the scroll offset: the next zoom starts at the saved point.
			scrollZoom = 0.0;
			setEnabled(false);
			ModuleManager.get().save();
		}
	}

	/** Scroll while zooming changes the zoom multiplier for this hold only; consumes the wheel only while active. */
	public static boolean adjustScroll(double delta) {
		Module module = ModuleManager.get().byId("zoom");
		if (!(module instanceof ZoomModule zoom) || !zoom.holding()) {
			return false;
		}
		double from = zoom.activeZoom();
		zoom.scrollZoom = clampZoom(from + delta * 0.25);
		return true;
	}

	private static double clampZoom(double value) {
		return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, value));
	}

	public void cycleZoom() {
		zoomLevel = zoomLevel < 2.5 ? 3.0 : zoomLevel < 4.5 ? 5.0 : 2.0;
	}

	@Override
	public List<Setting> settings() {
		return List.of(
				Setting.slider("ZOOM", MIN_ZOOM, MAX_ZOOM, 0.1, () -> zoomLevel,
						value -> zoomLevel = clampZoom(value),
						() -> String.format(java.util.Locale.ROOT, "%.1fx", zoomLevel)),
				Setting.text("ZOOM VALUE", () -> String.format(java.util.Locale.ROOT, "%.1f", zoomLevel), value -> {
					try {
						zoomLevel = clampZoom(Double.parseDouble(value.trim().replace("x", "").replace("X", "")));
					} catch (NumberFormatException ignored) {
						// Keep the previous value.
					}
				}));
	}

	@Override
	public String option() {
		return String.format(java.util.Locale.ROOT, "%.1fx", zoomLevel);
	}

	@Override
	public void cycleOption() {
		cycleZoom();
	}

	@Override
	public void writeExtra(JsonObject json) {
		json.addProperty("zoomLevel", zoomLevel);
	}

	@Override
	public void readExtra(JsonObject json) {
		if (json.has("zoomLevel")) {
			zoomLevel = clampZoom(json.get("zoomLevel").getAsDouble());
		} else if (json.has("zoomFov")) {
			// Migrate legacy FOV-degree setting (lower FOV -> higher zoom).
			double legacyFov = Math.max(MIN_FOV, Math.min(MAX_FOV, json.get("zoomFov").getAsDouble()));
			zoomLevel = clampZoom(90.0 / legacyFov);
		}
	}
}
