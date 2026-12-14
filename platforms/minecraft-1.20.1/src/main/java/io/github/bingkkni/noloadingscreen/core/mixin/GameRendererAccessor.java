package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** GameRenderer#tickFov 私有调用访问器。 */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
	@Invoker("tickFov")
	void nls$tickFov();
}
