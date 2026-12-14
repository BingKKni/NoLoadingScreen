package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 写入 LocalPlayer 潜行状态字段。 */
@Mixin(LocalPlayer.class)
public interface LocalPlayerAccessor {
	@Accessor("crouching") void nls$setCrouching(boolean crouching);
}
