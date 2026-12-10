package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientPacketListener.class)
public interface ClientPacketListenerAccessor {
	@Mutable
	@Accessor("connection")
	void nls$setConnection(Connection connection);

	@Accessor("registryAccess")
	void nls$setRegistryAccess(RegistryAccess.Frozen registryAccess);
}
