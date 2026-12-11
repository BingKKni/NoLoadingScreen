package io.github.bingkkni.noloadingscreen.compat.mixin;

import io.netty.channel.Channel;
import net.minecraft.network.NetworkManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(NetworkManager.class)
public interface ReplayConnectionAccessor {
	@Accessor("channel")
	Channel nls$replayChannel();
}
