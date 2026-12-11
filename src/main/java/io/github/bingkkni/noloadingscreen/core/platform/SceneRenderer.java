package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.LightmapTarget;
import io.github.bingkkni.noloadingscreen.core.mixin.GameRendererAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.LevelRendererAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** API-family engine attachment and camera environment access (26.2). */
public final class SceneRenderer {
	private SceneRenderer() {}

	public static void setLevel(final Minecraft client, final @Nullable ClientLevel level) {
		client.levelExtractor.setLevel(level);
	}

	public static Vec3 cameraPosition(final Minecraft client) {
		return client.gameRenderer.mainCamera().position();
	}

	public static void tickCamera(final Minecraft client) {
		((LightmapTarget) client.gameRenderer).nls$tickLightmap();
		client.gameRenderer.mainCamera().tick();
	}

	public static void tickHands(final Minecraft client, final LocalPlayer player) {
		((GameRendererAccessor) client.gameRenderer).nls$hands().tick();
	}

	public static void refreshEnvironment(final Minecraft client, final ClientLevel level) {
		var camera = client.gameRenderer.mainCamera();
		camera.attributeProbe().tick(level, camera.position());
	}

	public static void resetEnvironmentProbe(final Minecraft client, final ClientLevel level) {
		var camera = client.gameRenderer.mainCamera();
		camera.attributeProbe().reset();
		camera.attributeProbe().tick(level, camera.position());
	}

	public static int countRenderedSections(final Minecraft client) {
		return client.levelExtractor.countRenderedSections();
	}

	public static void prepareView(final Minecraft client) {
		((LightmapTarget) client.gameRenderer).nls$tickLightmap();
		ensureSky(client);
	}

	/** Lazy 26.2 SkyRenderer must exist before LevelExtractor samples its first skybox. */
	public static void ensureSky(final Minecraft client) {
		LevelRendererAccessor renderer = (LevelRendererAccessor) client.levelRenderer;
		if (renderer.nls$skyRenderer() == null) {
			renderer.nls$setSkyRenderer(new SkyRenderer(
				client.getTextureManager(), client.getAtlasManager(), client.gameRenderer.mainRenderTarget()
			));
		}
	}
}
