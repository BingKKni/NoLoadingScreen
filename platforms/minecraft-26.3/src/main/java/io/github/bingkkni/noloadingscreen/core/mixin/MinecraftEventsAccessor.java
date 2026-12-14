package io.github.bingkkni.noloadingscreen.core.mixin;

import com.mojang.blaze3d.platform.SDLEventHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 暴露 26.3 的 SDLEventHandler，供本地等待帧轮询事件。 */
@Mixin(Minecraft.class)
public interface MinecraftEventsAccessor {
	@Accessor("sdlEventHandler") SDLEventHandler nls$eventHandler();
}
