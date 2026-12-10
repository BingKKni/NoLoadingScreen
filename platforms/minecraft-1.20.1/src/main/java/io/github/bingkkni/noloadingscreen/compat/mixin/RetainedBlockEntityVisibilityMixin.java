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

/** Requests brief visibility grace before EntityCulling's culling check on retained block entities (1.18.2 - 1.20.1). */
@Mixin(value = BlockEntityRenderDispatcher.class, priority = 900)
public abstract class RetainedBlockEntityVisibilityMixin {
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
