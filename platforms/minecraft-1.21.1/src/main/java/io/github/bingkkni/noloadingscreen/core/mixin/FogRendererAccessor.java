package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 1.21.1 重置 FogRenderer 群系雾色过渡时间戳的访问器。 */
@Mixin(FogRenderer.class)
public interface FogRendererAccessor {
	@Accessor("biomeChangedTime")
	static void nls$setBiomeChangedTime(long time) {
		throw new AssertionError();
	}
}
