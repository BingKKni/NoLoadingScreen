package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Minecraft#runTick 私有调用访问器，供同步等待循环驱帧。 */
@Mixin(Minecraft.class)
public interface MinecraftFrameAccessor {
	@Invoker("runTick")
	void nls$runTick(boolean renderLevel);
}
