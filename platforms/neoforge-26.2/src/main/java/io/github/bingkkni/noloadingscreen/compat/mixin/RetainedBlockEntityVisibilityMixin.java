package io.github.bingkkni.noloadingscreen.compat.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** NeoForge 26.2/26.3 方块实体可见性宽限，拦截含 Frustum 的最终重载。 */
@Mixin(value = BlockEntityRenderDispatcher.class, priority = 900)
public abstract class RetainedBlockEntityVisibilityMixin {
	// 提取方块实体渲染状态前通知 EntityCulling 宽限可见性
	@Inject(
		method = "tryExtractRenderState(Lnet/minecraft/world/level/block/entity/BlockEntity;FLnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;ZLnet/minecraft/client/renderer/culling/Frustum;)Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;",
		at = @At("HEAD")
	)
	private void nls$requestBlockVisibilityGrace(
		final CallbackInfoReturnable<BlockEntityRenderState> cir,
		@Local(argsOnly = true) final BlockEntity entity
	) {
		EntityCullingCompatibility.prepareBlockEntity(entity);
	}
}
