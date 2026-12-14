package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 读写监听器底层 Connection，用于保留场景切换至离线连接。 */
@Mixin(ClientCommonPacketListenerImpl.class)
public interface ClientCommonPacketListenerImplAccessor {
	@Accessor("connection")
	Connection nls$connection();

	@Mutable
	@Accessor("connection")
	void nls$setConnection(Connection connection);
}
