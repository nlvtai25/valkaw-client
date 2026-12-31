package com.valkaw.client.module.performance;

import com.google.gson.JsonObject;
import com.valkaw.client.module.Category;
import com.valkaw.client.module.Module;
import com.valkaw.client.module.Setting;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Calls the garbage collector on a fixed interval while the game is running. */
public class MemoryCleanerModule extends Module {
	private double intervalSeconds = 30.0;
	private long lastRun;
	private final AtomicBoolean cleaning = new AtomicBoolean(false);

	public MemoryCleanerModule() {
		super("memory-cleaner", "Memory Cleaner", Category.PERFORMANCE);
	}

	@Override
	public boolean keybindable() {
		return false;
	}

	@Override
	public void onEnable() {
		lastRun = System.currentTimeMillis();
	}

	@Override
	public void onTick() {
		long now = System.currentTimeMillis();
		if (now - lastRun < (long) (intervalSeconds * 1000)) {
			return;
		}
		lastRun = now;
		Runtime rt = Runtime.getRuntime();
		long max = rt.maxMemory();
		if (max <= 0) {
			return;
		}
		double usage = (rt.totalMemory() - rt.freeMemory()) / (double) max;
		if (usage < 0.65 || !cleaning.compareAndSet(false, true)) {
			return;
		}
		Thread thread = new Thread(() -> {
			try {
				System.gc();
			} finally {
				cleaning.set(false);
			}
		}, "valkaw-memory-cleaner");
		thread.setDaemon(true);
		thread.start();
	}

	@Override
	public List<Setting> settings() {
		return List.of(
				Setting.slider("INTERVAL", 5, 300, 5, () -> intervalSeconds,
						value -> intervalSeconds = value,
						() -> String.format(Locale.ROOT, "%.0f s", intervalSeconds)));
	}

	@Override
	public void resetOptions() {
		super.resetOptions();
		intervalSeconds = 30.0;
	}

	@Override
	public String option() {
		return String.format(Locale.ROOT, "%.0f s", intervalSeconds);
	}

	@Override
	public void cycleOption() {
		intervalSeconds = intervalSeconds >= 120 ? 15 : intervalSeconds + 15;
	}

	@Override
	public void writeExtra(JsonObject json) {
		json.addProperty("intervalSeconds", intervalSeconds);
	}

	@Override
	public void readExtra(JsonObject json) {
		if (json.has("intervalSeconds")) {
			double val = json.get("intervalSeconds").getAsDouble();
			intervalSeconds = Double.isFinite(val) ? Math.max(5, Math.min(300, val)) : 30.0;
		}
	}
}
