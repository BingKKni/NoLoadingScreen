package io.github.bingkkni.noloadingscreen.probe;

import io.github.bingkkni.noloadingscreen.core.platform.SceneRenderer;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

final class TerrainProbe {
	private static final boolean CAPTURE = Boolean.getBoolean("nls.probe.screenshots");
	private static final Set<String> SHOTS = new HashSet<>();
	private static String lastScene;
	private static long sceneStart;
	private static long lastFrame;
	private static long maxGap;
	private static int frames;
	private static int stalls;
	private static double farthest;
	private static boolean returning;

	static void prepareNether(java.util.function.BiConsumer<Integer, Integer> column) {
		// Both the integrated player and the replayed position need unobstructed sight lines.
		for (int x = 5; x <= 11; x++) {
			for (int z = 6; z <= 14; z++) column.accept(x, z);
		}
	}

	static boolean stable(Minecraft mc, String scene) {
		long now = System.nanoTime();
		if (!scene.equals(lastScene)) {
			lastScene = scene;
			sceneStart = now;
			capture(scene + "-first");
			return false;
		}
		long elapsed = (now - sceneStart) / 1_000_000L;
		if (elapsed < 1000 || mc.player == null) return false;
		int rendered = SceneRenderer.countRenderedSections(mc);
		if (rendered <= 0 && elapsed < 3500) return false;
		capture(scene + "-stable");
		System.out.println("[NLS-PROD] scene=" + scene + " dimension=" + mc.level.dimension().location()
			+ " elapsedMs=" + elapsed + " rendered=" + rendered + " player=" + mc.player.blockPosition()
			+ " camera=" + mc.gameRenderer.getMainCamera().getPosition() + " eyeBlock=" + mc.level.getBlockState(mc.player.blockPosition().above()));
		if (rendered <= 0) throw new AssertionError("No terrain rendered in " + scene + " after " + elapsed + " ms");
		return true;
	}

	static boolean travel(Minecraft mc, double delta, int ticks) {
		long now = System.nanoTime();
		if (lastFrame != 0) {
			long gap = (now - lastFrame) / 1_000_000L;
			maxGap = Math.max(maxGap, gap);
			frames++;
			if (gap >= 100) {
				stalls++;
				System.out.println("[NLS-PROD] stallMs=" + gap + " travelTick=" + ticks + " deltaZ=" + delta);
			}
		}
		lastFrame = now;
		farthest = Math.max(farthest, delta);
		if (!returning && delta >= 96) {
			returning = true;
			capture("turn");
		}
		boolean done = returning && delta <= 1.0;
		boolean timeout = ticks > 1400;
		mc.options.keyUp.setDown(!returning && !timeout);
		mc.options.keySprint.setDown(!returning && !timeout);
		mc.options.keyDown.setDown(returning && !done && !timeout);
		if (!done && !timeout) return false;
		System.out.println("[NLS-PROD] farthestZ=" + farthest + " returnDelta=" + delta + " ticks=" + ticks
			+ " frames=" + frames + " maxGapMs=" + maxGap + " stalls100ms=" + stalls);
		if (timeout) capture("travel-timeout");
		if (timeout || Math.abs(delta) > 1.0) {
			throw new AssertionError("Input traversal failed at " + mc.player.blockPosition()
				+ " camera=" + mc.gameRenderer.getMainCamera().getPosition() + " screen=" + mc.screen);
		}
		capture("returned");
		return true;
	}

	static void capture(String name) {
		if (!CAPTURE || !SHOTS.add(name)) return;
		int[] width = {0}, height = {0};
		GLFW.glfwGetFramebufferSize(GLFW.glfwGetCurrentContext(), width, height);
		int w = width[0], h = height[0];
		ByteBuffer rgba = BufferUtils.createByteBuffer(w * h * 4);
		GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba);
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		for (int i = 0; i < w * h; i++) {
			int rgb = (rgba.get(i * 4) & 255) << 16 | (rgba.get(i * 4 + 1) & 255) << 8 | (rgba.get(i * 4 + 2) & 255);
			image.setRGB(i % w, h - 1 - i / w, rgb);
		}
		try {
			ImageIO.write(image, "png", new File(name + ".png"));
		} catch (IOException failure) {
			throw new IllegalStateException("Cannot save " + name, failure);
		}
		// Exclude synchronous framebuffer capture from travel frame gaps.
		lastFrame = 0;
	}
}
