package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.LevelLoadStatusManager;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 1.21.1 访问 ClientPacketListener 中的 LevelLoadStatusManager 字段。 */
@Mixin(ClientPacketListener.class)
public interface ClientPacketListenerStatusAccessor {
	@Accessor("levelLoadStatusManager")
	@Nullable LevelLoadStatusManager nls$statusManager();
}
