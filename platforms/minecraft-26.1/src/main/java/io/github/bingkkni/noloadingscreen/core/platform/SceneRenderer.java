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

/** 26.1 渲染引擎挂载、相机环境探针与天空渲染器初始化适配。 */
public final class SceneRenderer {
	private SceneRenderer() {}

	// 绑定或解绑 LevelRenderer 当前世界
	public static void setLevel(final Minecraft client, final @Nullable ClientLevel level) {
		client.levelRenderer.setLevel(level);
	}

	public static Vec3 cameraPosition(final Minecraft client) {
		return client.gameRenderer.getMainCamera().position();
	}

	// 推进光照图与主相机状态
	public static void tickCamera(final Minecraft client) {
		((LightmapTarget) client.gameRenderer).nls$tickLightmap();
		client.gameRenderer.getMainCamera().tick();
	}

	public static void tickHands(final Minecraft client, final LocalPlayer player) {
		((GameRendererAccessor) client.gameRenderer).nls$hands().tick();
	}

	// 按当前相机位置刷新环境属性探针
	public static void refreshEnvironment(final Minecraft client, final ClientLevel level) {
		var camera = client.gameRenderer.getMainCamera();
		camera.attributeProbe().tick(level, camera.position());
	}

	// 重置并立即重采环境属性探针
	public static void resetEnvironmentProbe(final Minecraft client, final ClientLevel level) {
		var camera = client.gameRenderer.getMainCamera();
		camera.attributeProbe().reset();
		camera.attributeProbe().tick(level, camera.position());
	}

	public static int countRenderedSections(final Minecraft client) {
		return client.levelRenderer.countRenderedSections();
	}

	// 首帧前更新光照图并确保天空渲染器已就绪
	public static void prepareView(final Minecraft client) {
		((LightmapTarget) client.gameRenderer).nls$tickLightmap();
		ensureSky(client);
	}

	// 在 LevelRenderer 提取首帧占位画面前补建 SkyRenderer
	public static void ensureSky(final Minecraft client) {
		LevelRendererAccessor renderer = (LevelRendererAccessor) client.levelRenderer;
		if (renderer.nls$skyRenderer() == null) {
			renderer.nls$setSkyRenderer(new SkyRenderer(client.getTextureManager(), client.getAtlasManager()));
		}
	}
}
