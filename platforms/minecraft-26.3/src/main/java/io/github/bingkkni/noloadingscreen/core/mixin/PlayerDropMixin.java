package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.PlaceholderItems;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 26.3 占位玩家丢弃物品拦截（26.3 新增 Prediction 参数）。 */
@Mixin(LivingEntity.class)
public abstract class PlayerDropMixin {
	// 占位玩家丢弃物品仅在本地模拟，不进入原版逻辑
	@Inject(method = "drop", at = @At("HEAD"), cancellable = true)
	private void nls$localDrop(ItemStack stack, boolean scatter, Prediction prediction, CallbackInfoReturnable<ItemEntity> cir) {
		if ((Object) this instanceof LocalPlayer player && PlaceholderWorld.owns(player)) {
			PlaceholderItems.drop(player, stack);
			cir.setReturnValue(null);
		}
	}
}
