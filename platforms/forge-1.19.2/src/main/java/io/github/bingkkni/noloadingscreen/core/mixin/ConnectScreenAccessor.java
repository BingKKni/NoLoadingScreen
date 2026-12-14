package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 1.19.3 之前 ConnectScreen 字段访问器（无 ChannelFuture 字段）。 */
@Mixin(ConnectScreen.class)
public interface ConnectScreenAccessor {
	@Accessor("connection")
	@Nullable Connection nls$connection();

	@Accessor("aborted")
	boolean nls$aborted();

	@Accessor("aborted")
	void nls$setAborted(boolean aborted);

	@Accessor("parent")
	Screen nls$parent();
}
