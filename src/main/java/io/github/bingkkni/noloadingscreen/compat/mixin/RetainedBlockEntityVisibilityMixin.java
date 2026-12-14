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

/** 在 EntityCulling 裁剪前为保留场景方块实体续期可见宽限。 */
@Mixin(value = BlockEntityRenderDispatcher.class, priority = 900)
public abstract class RetainedBlockEntityVisibilityMixin {
	// 提取方块实体渲染状态前触发可见宽限
	@Inject(method = "tryExtractRenderState", at = @At("HEAD"))
	private void nls$requestBlockVisibilityGrace(
		final CallbackInfoReturnable<BlockEntityRenderState> cir,
		@Local(argsOnly = true) final BlockEntity entity
	) {
		EntityCullingCompatibility.prepareBlockEntity(entity);
	}
}
