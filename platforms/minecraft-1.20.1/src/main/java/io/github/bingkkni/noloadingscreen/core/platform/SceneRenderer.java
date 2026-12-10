package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.mixin.FogRendererAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.GameRendererAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Engine attachment and camera environment access for Minecraft 1.18.2 - 1.20.1. */
public final class SceneRenderer {
	private SceneRenderer() {}

	public static void setLevel(final Minecraft client, final @Nullable ClientLevel level) {
		client.levelRenderer.setLevel(level);
	}

	public static Vec3 cameraPosition(final Minecraft client) {
		return client.gameRenderer.getMainCamera().getPosition();
	}

	public static void tickCamera(final Minecraft client) {
		((GameRendererAccessor) client.gameRenderer).nls$tickFov();
		client.gameRenderer.getMainCamera().tick();
	}

	public static void tickHands(final Minecraft client, final LocalPlayer player) {
		client.gameRenderer.itemInHandRenderer.tick();
	}

	public static void refreshEnvironment(final Minecraft client, final ClientLevel level) {
		// 1.18.2 - 1.20.1 computes sky and fog color dynamically per frame in FogRenderer & LevelRenderer.
	}

	public static void resetEnvironmentProbe(final Minecraft client, final ClientLevel level) {
		FogRendererAccessor.nls$setBiomeChangedTime(-1L);
	}

	public static int countRenderedSections(final Minecraft client) {
		return client.levelRenderer.countRenderedChunks();
	}

	public static void prepareView(final Minecraft client) {
		client.gameRenderer.lightTexture().tick();
	}

	public static void ensureSky(final Minecraft client) {
		// Sky VBOs (skyBuffer, starBuffer, darkBuffer) are created in LevelRenderer#<init> in 1.18.2 - 1.20.1.
	}
}
