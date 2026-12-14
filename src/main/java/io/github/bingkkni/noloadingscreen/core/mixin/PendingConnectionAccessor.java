package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 读写 Minecraft 待处理连接字段以驱动早期握手。 */
@Mixin(Minecraft.class)
public interface PendingConnectionAccessor {
	@Accessor("pendingConnection")
	@Nullable Connection nls$pendingConnection();

	@Accessor("pendingConnection")
	void nls$setPendingConnection(@Nullable Connection connection);
}
