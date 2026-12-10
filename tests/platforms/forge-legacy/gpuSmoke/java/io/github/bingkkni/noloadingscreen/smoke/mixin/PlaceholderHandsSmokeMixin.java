package io.github.bingkkni.noloadingscreen.smoke.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bingkkni.noloadingscreen.smoke.PlaceholderHandsSmoke;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class PlaceholderHandsSmokeMixin {
	@Inject(method = "renderHandsWithItems", at = @At("HEAD"))
	private void nls$sampleHands(final float partialTick, final PoseStack pose, final MultiBufferSource.BufferSource buffers,
		final LocalPlayer player, final int light, final CallbackInfo ci) {
		PlaceholderHandsSmoke.sample(partialTick);
	}
}
