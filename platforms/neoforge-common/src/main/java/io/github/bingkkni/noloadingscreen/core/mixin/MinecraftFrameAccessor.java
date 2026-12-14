package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Minecraft 单帧渲染循环调用访问器。 */
@Mixin(Minecraft.class)
public interface MinecraftFrameAccessor {
	@Invoker("runTick") void nls$runFrame(boolean advanceGameTime);
}
