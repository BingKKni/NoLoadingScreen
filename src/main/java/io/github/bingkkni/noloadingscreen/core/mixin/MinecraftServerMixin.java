package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
	@Inject(method = "prepareLevels", at = {
		@At("HEAD"),
		@At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;waitUntilNextTick()V", shift = At.Shift.AFTER),
		@At("RETURN")
	})
	private void nls$observeSpawnChunks(final CallbackInfo ci) {
		WorldPreload.observeNewWorld((MinecraftServer) (Object) this);
	}

	@Inject(method = "createLevels", at = @At("RETURN"), require = 0)
	private void nls$observeInitialSpawn(final CallbackInfo ci) {
		WorldPreload.observeNewWorld((MinecraftServer) (Object) this);
	}
}
