package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 暴露 26.1 Minecraft.renderFrame 供等待帧循环调用。 */
@Mixin(Minecraft.class)
public interface MinecraftFrameAccessor {
	@Invoker("renderFrame")
	void nls$renderFrame(boolean advanceGameTime);
}
