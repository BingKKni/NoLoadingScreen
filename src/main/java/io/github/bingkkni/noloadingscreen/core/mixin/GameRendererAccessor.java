package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 访问 GameRenderer 的第一人称手持渲染器。 */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
	@Accessor("itemInHandRenderer") ItemInHandRenderer nls$hands();
}
