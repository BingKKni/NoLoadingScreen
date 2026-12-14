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
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** 1.21.1 放行占位本地玩家跳过缺失区块网格，并拆分保留实体的渲染时钟。 */
@Mixin(LevelRenderer.class)
public abstract class LevelExtractorMixin {
	// 无地形网格时仍允许渲染占位本地玩家
	@WrapOperation(
		method = "renderLevel",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;isSectionCompiled(Lnet/minecraft/core/BlockPos;)Z"
		)
	)
	private boolean nls$showLocalPlayerWithoutTerrain(
		final LevelRenderer renderer,
		final BlockPos pos,
		final Operation<Boolean> original,
		@Local final Entity entity
	) {
		return entity instanceof LocalPlayer player && PlaceholderWorld.owns(player)
			|| original.call(renderer, pos);
	}

	// 为保留实体与本地占位实体分别应用插值时间步
	@ModifyVariable(method = "renderEntity", at = @At("HEAD"), argsOnly = true)
	private float nls$splitRenderedEntityClock(final float partialTick, final Entity entity) {
		return PlaceholderWorld.entityPartialTick(entity, partialTick);
	}
}
