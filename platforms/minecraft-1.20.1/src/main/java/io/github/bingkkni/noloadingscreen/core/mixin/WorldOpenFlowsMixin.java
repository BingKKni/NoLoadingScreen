package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.WorldData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldOpenFlows.class)
public abstract class WorldOpenFlowsMixin {
	@Inject(method = "createFreshLevel", at = @At("HEAD"))
	private void nls$preparingFreshResources(final CallbackInfo ci) {
		NoLoadingScreen.onPreparingResources(null, null, true);
	}

	@Inject(method = "createLevelFromExistingSettings", at = @At("HEAD"))
	private void nls$preparingExistingResources(
		final LevelStorageSource.LevelStorageAccess access,
		final ReloadableServerResources resources,
		final LayeredRegistryAccess<RegistryLayer> registries,
		final WorldData worldData,
		final CallbackInfo ci
	) {
		NoLoadingScreen.onPreparingResources(access, null, true);
	}

	@Inject(
		method = "doLoadLevel(Lnet/minecraft/client/gui/screens/Screen;Ljava/lang/String;ZZ)V",
		at = @At("HEAD")
	)
	private void nls$preparingLoadedResources(final CallbackInfo ci) {
		NoLoadingScreen.onPreparingResources(null, null);
	}

	@Inject(
		method = "createWorldAccess(Ljava/lang/String;)Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;",
		at = @At("RETURN")
	)
	private void nls$beginPreloadFromAccess(
		final String levelId,
		final CallbackInfoReturnable<LevelStorageSource.LevelStorageAccess> cir
	) {
		LevelStorageSource.LevelStorageAccess access = cir.getReturnValue();
		if (access != null && NoLoadingScreen.preparingWorld()) {
			NoLoadingScreen.beginSingleplayerPreload(access, null);
		}
	}

	@WrapOperation(
		method = "loadWorldDataBlocking",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;managedBlock(Ljava/util/function/BooleanSupplier;)V"
		)
	)
	private void nls$interactiveResourceWait(
		final Minecraft minecraft, final BooleanSupplier done, final Operation<Void> original
	) {
		if (!NoLoadingScreen.preparingResources()) {
			original.call(minecraft, done);
			return;
		}
		LoadingWaitLoop.begin();
		try {
			original.call(minecraft, (BooleanSupplier) () -> {
				if (done.getAsBoolean()) return true;
				if (!NoLoadingScreen.preparationCancelled()) {
					LoadingWaitLoop.frameIfDue(minecraft);
				}
				return done.getAsBoolean();
			});
		} finally {
			LoadingWaitLoop.end();
		}
	}
}
