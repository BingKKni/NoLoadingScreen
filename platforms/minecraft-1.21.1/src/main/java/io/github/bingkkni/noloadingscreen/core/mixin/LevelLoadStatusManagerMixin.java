package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.LevelLoadStatusManager;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelLoadStatusManager.class)
public abstract class LevelLoadStatusManagerMixin {
	@Inject(method = "<init>", at = @At("RETURN"))
	private void nls$onLoadStart(
		final LocalPlayer player,
		final ClientLevel level,
		final LevelRenderer renderer,
		final CallbackInfo ci
	) {
		NoLoadingScreen.onLoadStart((LevelLoadStatusManager) (Object) this);
	}

	@Inject(method = "loadingPacketsReceived", at = @At("HEAD"))
	private void nls$onLoadingPacketsReceived(final CallbackInfo ci) {
		NoLoadingScreen.onLoadingPacketsReceived();
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void nls$onTick(final CallbackInfo ci) {
		NoLoadingScreen.onStatusManagerTick((LevelLoadStatusManager) (Object) this);
	}

	@WrapOperation(
		method = "tick",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;isSectionCompiled(Lnet/minecraft/core/BlockPos;)Z"
		)
	)
	private boolean nls$releaseChunkReadiness(
		final LevelRenderer renderer, final BlockPos pos, final Operation<Boolean> original
	) {
		if (ImmersiveLoading.active()) return false;
		if (NoLoadingScreen.canReleaseTerrain()) {
			NoLoadingScreen.onGateReleased();
			return true;
		}
		return original.call(renderer, pos);
	}

	@Inject(method = "tick", at = @At("RETURN"))
	private void nls$notifyReadyAfterTick(final CallbackInfo ci) {
		if (!PlaceholderWorld.active() && ((LevelLoadStatusManager) (Object) this).levelReady()) {
			NoLoadingScreen.onLevelReady();
		}
	}

	@Inject(method = "levelReady", at = @At("RETURN"), cancellable = true)
	private void nls$holdImmersiveReadiness(final CallbackInfoReturnable<Boolean> cir) {
		if (ImmersiveLoading.active()) {
			cir.setReturnValue(false);
		}
	}
}
