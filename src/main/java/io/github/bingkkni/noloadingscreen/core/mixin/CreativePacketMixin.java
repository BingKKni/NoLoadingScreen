package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 占位场景阻止创造模式物品同步发包，仅保留本地界面操作。 */
@Mixin(MultiPlayerGameMode.class)
public abstract class CreativePacketMixin {
	// 占位玩家取消创造模式添加与丢弃物品发包
	@Inject(method = {"handleCreativeModeItemAdd", "handleCreativeModeItemDrop"}, at = @At("HEAD"), cancellable = true)
	private void nls$localCreative(final CallbackInfo ci) {
		if (PlaceholderWorld.owns(Minecraft.getInstance().player)) ci.cancel();
	}
}
