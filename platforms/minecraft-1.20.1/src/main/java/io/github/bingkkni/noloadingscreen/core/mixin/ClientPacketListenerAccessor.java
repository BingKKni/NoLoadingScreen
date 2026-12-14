package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientRegistryLayer;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.world.flag.FeatureFlagSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 1.20.1 ClientPacketListener 字段访问器（connection、registryAccess、enabledFeatures）。 */
@Mixin(ClientPacketListener.class)
public interface ClientPacketListenerAccessor {
	@Accessor("connection")
	Connection nls$connection();

	@Mutable
	@Accessor("connection")
	void nls$setConnection(Connection connection);

	@Accessor("registryAccess")
	LayeredRegistryAccess<ClientRegistryLayer> nls$registryAccess();

	@Accessor("registryAccess")
	void nls$setRegistryAccess(LayeredRegistryAccess<ClientRegistryLayer> registryAccess);

	@Accessor("enabledFeatures")
	void nls$setEnabledFeatures(FeatureFlagSet features);
}
