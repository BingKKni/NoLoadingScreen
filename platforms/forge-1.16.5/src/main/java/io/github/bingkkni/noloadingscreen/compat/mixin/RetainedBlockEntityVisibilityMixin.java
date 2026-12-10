package io.github.bingkkni.noloadingscreen.compat.mixin;

import com.mojang.blaze3d.matrix.MatrixStack;
import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import net.minecraft.client.renderer.IRenderTypeBuffer;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.tileentity.TileEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Requests brief visibility grace before EntityCulling's culling check on retained block entities. */
@Mixin(value = TileEntityRendererDispatcher.class, priority = 900)
public abstract class RetainedBlockEntityVisibilityMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private <E extends TileEntity> void nls$requestBlockVisibilityGrace(
		final E blockEntity,
		final float partialTicks,
		final MatrixStack poseStack,
		final IRenderTypeBuffer bufferSource,
		final CallbackInfo ci
	) {
		EntityCullingCompatibility.prepareBlockEntity(blockEntity);
	}
}
