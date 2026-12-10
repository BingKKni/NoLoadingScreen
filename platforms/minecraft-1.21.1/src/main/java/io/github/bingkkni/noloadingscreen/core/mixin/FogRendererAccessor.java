package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(FogRenderer.class)
public interface FogRendererAccessor {
	@Accessor("biomeChangedTime")
	static void nls$setBiomeChangedTime(long time) {
		throw new AssertionError();
	}
}
