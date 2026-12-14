package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SkyRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 读写 26.2 延迟创建的 SkyRenderer 以供首帧占位渲染使用。 */
@Mixin(LevelRenderer.class)
public interface LevelRendererAccessor {
	@Accessor("skyRenderer")
	SkyRenderer nls$skyRenderer();

	@Accessor("skyRenderer")
	void nls$setSkyRenderer(SkyRenderer skyRenderer);
}
