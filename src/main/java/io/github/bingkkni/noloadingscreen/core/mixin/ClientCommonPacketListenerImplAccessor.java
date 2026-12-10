package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes the listener's connection so adopted scenes can detach onto {@code PlaceholderConnection}. */
@Mixin(ClientCommonPacketListenerImpl.class)
public interface ClientCommonPacketListenerImplAccessor {
	@Accessor("connection")
	Connection nls$connection();

	@Mutable
	@Accessor("connection")
	void nls$setConnection(Connection connection);
}
