package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 1.21.11 仅放行占位本地玩家跳过缺失区块网格检查，其余沿用原版视锥剔除。 */
@Mixin(LevelRenderer.class)
public abstract class LevelExtractorMixin {
	// 无地形网格时仍允许提取占位本地玩家实体
	@WrapOperation(method = "extractVisibleEntities", at = @At(value = "INVOKE", target =
		"Lnet/minecraft/client/renderer/LevelRenderer;isSectionCompiledAndVisible(Lnet/minecraft/core/BlockPos;)Z"))
	private boolean nls$showLocalPlayerWithoutTerrain(final LevelRenderer renderer, final BlockPos pos,
		final Operation<Boolean> original, @Local final Entity entity) {
		return entity instanceof LocalPlayer player
			&& PlaceholderWorld.owns(player)
			|| original.call(renderer, pos);
	}
}
