package io.github.bingkkni.noloadingscreen.core.mixin;

import java.util.function.Supplier;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 读取 PlayerInfo 的皮肤查询供应器以判断加载状态。 */
@Mixin(PlayerInfo.class)
public interface PlayerInfoAccessor {
	@Accessor("skinLookup") @Nullable Supplier<PlayerSkin> nls$skinLookup();
}
