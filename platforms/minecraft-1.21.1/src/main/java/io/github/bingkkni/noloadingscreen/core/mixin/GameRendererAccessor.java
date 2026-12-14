package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 1.21.1 GameRenderer 手部渲染器与 FOV 更新访问器。 */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
	@Accessor("itemInHandRenderer") ItemInHandRenderer nls$hands();
	@Invoker("tickFov") void nls$tickFov();
}
