package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.mixin.GameRendererAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** 1.21.11 渲染器世界绑定、相机环境探针与视野刷新适配。 */
public final class SceneRenderer {
	private SceneRenderer() {}

	public static void setLevel(final Minecraft client, final @Nullable ClientLevel level) {
		client.levelRenderer.setLevel(level);
	}

	public static Vec3 cameraPosition(final Minecraft client) {
		return client.gameRenderer.getMainCamera().position();
	}

	public static void tickCamera(final Minecraft client) {
		((GameRendererAccessor) client.gameRenderer).nls$tickFov();
		client.gameRenderer.getMainCamera().tick();
	}

	public static void tickHands(final Minecraft client, final LocalPlayer player) {
		((GameRendererAccessor) client.gameRenderer).nls$hands().tick();
	}

	public static void refreshEnvironment(final Minecraft client, final ClientLevel level) {
		var camera = client.gameRenderer.getMainCamera();
		camera.attributeProbe().tick(level, camera.position());
	}

	public static void resetEnvironmentProbe(final Minecraft client, final ClientLevel level) {
		var camera = client.gameRenderer.getMainCamera();
		camera.attributeProbe().reset();
		camera.attributeProbe().tick(level, camera.position());
	}

	public static int countRenderedSections(final Minecraft client) {
		return client.levelRenderer.countRenderedSections();
	}

	public static void prepareView(final Minecraft client) {
		client.gameRenderer.lightTexture().tick();
	}

	public static void ensureSky(final Minecraft client) {
		// 1.21.11 在资源重载阶段已创建 SkyRenderer，无需手动初始化
	}
}
