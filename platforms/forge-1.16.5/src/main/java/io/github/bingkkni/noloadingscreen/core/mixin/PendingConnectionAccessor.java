package io.github.bingkkni.noloadingscreen.core.mixin;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.network.NetworkManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Minecraft.class)
public interface PendingConnectionAccessor {
	@Nullable
	@Accessor("pendingConnection")
	NetworkManager nls$pendingConnection();

	@Accessor("pendingConnection")
	void nls$setPendingConnection(@Nullable NetworkManager connection);
}
