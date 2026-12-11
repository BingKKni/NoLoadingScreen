package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
	@Accessor("fov")
	float nls$getFov();

	@Accessor("fov")
	void nls$setFov(float value);

	@Accessor("oldFov")
	float nls$getOldFov();

	@Accessor("oldFov")
	void nls$setOldFov(float value);

	@Invoker("tickFov")
	void nls$tickFov();
}
