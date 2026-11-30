package com.valkaw.client.hud;

import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/**
 * Mouse sampling shared by CPS and Keystrokes. Click counting is event-driven:
 * a mixin into {@code MouseHandler.onButton} reports every press (independent of
 * frame rate), so high-CPS autoclickers are measured correctly. {@link #poll}
 * only tracks the held state used by Keystrokes.
 */
public final class InputState {
	private static final long[] LEFT = new long[64];
	private static final long[] RIGHT = new long[64];
	private static int leftIndex;
	private static int rightIndex;
	private static boolean leftDown;
	private static boolean rightDown;

	private InputState() {
	}

	/** Refresh the held-state flags for Keystrokes (frame-rate dependent). */
	public static void poll() {
		Minecraft mc = Minecraft.getInstance();
		long window = mc.getWindow().handle();
		boolean left = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
		boolean right = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
		if (mc.gui.screen() != null) {
			left = false;
			right = false;
		}
		leftDown = left;
		rightDown = right;
	}

	/**
	 * Record a raw mouse-button event (called from the MouseHandler mixin).
	 * Only presses while in-game and out of any GUI are counted.
	 */
	public static void onPress(int button, int action) {
		if (action != GLFW.GLFW_PRESS) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gui.screen() != null) {
			return;
		}
		long now = System.currentTimeMillis();
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			LEFT[leftIndex++ & 63] = now;
		} else if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
			RIGHT[rightIndex++ & 63] = now;
		}
	}

	public static boolean left() {
		return leftDown;
	}

	public static boolean right() {
		return rightDown;
	}

	public static int leftCps() {
		return count(LEFT);
	}

	public static int rightCps() {
		return count(RIGHT);
	}

	private static int count(long[] stamps) {
		long cutoff = System.currentTimeMillis() - 1000L;
		int clicks = 0;
		for (long stamp : stamps) {
			if (stamp > cutoff) {
				clicks++;
			}
		}
		return clicks;
	}
}
