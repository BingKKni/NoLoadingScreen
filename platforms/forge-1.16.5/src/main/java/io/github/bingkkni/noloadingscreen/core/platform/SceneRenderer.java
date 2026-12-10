package io.github.bingkkni.noloadingscreen.core.platform;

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
		client.gameRenderer.getMainCamera().tick();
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
