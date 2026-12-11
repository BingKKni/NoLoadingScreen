package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.mixin.GameRendererAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.WorldRendererAccessor;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.vector.Vector3d;

/** Renderer attachment and chunk-mesh readiness queries for Minecraft 1.16.5. */
public final class SceneRenderer {
	private SceneRenderer() {}

	public static void setLevel(final Minecraft client, @Nullable final ClientWorld level) {
		client.levelRenderer.setLevel(level);
		TileEntityRendererDispatcher.instance.setLevel(level);
	}

	public static Vector3d cameraPosition(final Minecraft client) {
		return client.gameRenderer.getMainCamera().getPosition();
	}

	public static void tickCamera(final Minecraft client) {
		((GameRendererAccessor) client.gameRenderer).nls$tickFov();
		client.gameRenderer.lightTexture().tick();
		client.gameRenderer.getMainCamera().tick();
	}

	public static void prepareView(final Minecraft client) {
		GameRendererAccessor accessor = (GameRendererAccessor) client.gameRenderer;
		if (accessor.nls$getFov() <= 0.0F) accessor.nls$setFov(1.0F);
		if (accessor.nls$getOldFov() <= 0.0F) accessor.nls$setOldFov(1.0F);
		accessor.nls$tickFov();
		client.gameRenderer.lightTexture().tick();
		if (client.levelRenderer != null) {
			markCloudsForRebuild(client);
		}
	}

	public static void tickHands(final Minecraft client) {
		client.gameRenderer.itemInHandRenderer.tick();
	}

	public static int countRenderedSections(final Minecraft client) {
		return ((WorldRendererAccessor) client.levelRenderer).nls$countRenderedChunks();
	}

	public static boolean hasRenderedAllSections(final Minecraft client) {
		return client.levelRenderer.hasRenderedAllChunks();
	}

	public static void markCloudsForRebuild(final Minecraft client) {
		((WorldRendererAccessor) client.levelRenderer).nls$setGenerateClouds(true);
	}
}
