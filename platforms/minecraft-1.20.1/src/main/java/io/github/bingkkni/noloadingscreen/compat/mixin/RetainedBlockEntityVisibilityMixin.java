package io.github.bingkkni.noloadingscreen.compat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 渲染保留方块实体前向 EntityCulling 申请短暂可见宽限（1.18.2–1.20.1）。 */
@Mixin(value = BlockEntityRenderDispatcher.class, priority = 900)
public abstract class RetainedBlockEntityVisibilityMixin {
	// 方块实体渲染前标记 EntityCulling 可见宽限
	@Inject(method = "render", at = @At("HEAD"))
	private <E extends BlockEntity> void nls$requestBlockVisibilityGrace(
		final E blockEntity,
		final float partialTick,
		final PoseStack poseStack,
		final MultiBufferSource bufferSource,
		final CallbackInfo ci
	) {
		EntityCullingCompatibility.prepareBlockEntity(blockEntity);
	}
}
