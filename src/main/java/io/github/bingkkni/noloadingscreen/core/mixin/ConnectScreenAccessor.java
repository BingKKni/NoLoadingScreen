package io.github.bingkkni.noloadingscreen.core.mixin;

import io.netty.channel.ChannelFuture;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 访问 ConnectScreen 连接、通道 Future、中止标志与上级界面。 */
@Mixin(ConnectScreen.class)
public interface ConnectScreenAccessor {
	@Accessor("connection")
	@Nullable Connection nls$connection();

	@Accessor("channelFuture")
	@Nullable ChannelFuture nls$channelFuture();

	@Accessor("channelFuture")
	void nls$setChannelFuture(@Nullable ChannelFuture future);

	@Accessor("aborted")
	boolean nls$aborted();

	@Accessor("aborted")
	void nls$setAborted(boolean aborted);

	@Accessor("parent")
	Screen nls$parent();
}
