package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.network.play.ClientPlayNetHandler;
import net.minecraft.network.NetworkManager;
import net.minecraft.util.registry.DynamicRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientPlayNetHandler.class)
public interface ClientPlayNetHandlerAccessor {
	@Mutable
	@Accessor("connection")
	void nls$setConnection(NetworkManager connection);

	@Accessor("registryAccess")
	void nls$setRegistryAccess(DynamicRegistries registries);
}
