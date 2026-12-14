package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 在新建世界服务端生成出生区期间采集区块快照供客户端预览。 */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
	// prepareLevels 循环中采集已就绪的新建世界出生区块
	@Inject(method = "prepareLevels", at = {
		@At("HEAD"),
		@At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;waitUntilNextTick()V", shift = At.Shift.AFTER),
		@At("RETURN")
	})
	private void nls$observeSpawnChunks(final CallbackInfo ci) {
		WorldPreload.observeNewWorld((MinecraftServer) (Object) this);
	}

	// createLevels 返回后补采首批出生区块
	@Inject(method = "createLevels", at = @At("RETURN"), require = 0)
	private void nls$observeInitialSpawn(final CallbackInfo ci) {
		WorldPreload.observeNewWorld((MinecraftServer) (Object) this);
	}
}
