package io.github.bingkkni.noloadingscreen.mpserver.mixin;

import io.github.bingkkni.noloadingscreen.mpserver.ServerControlDispatch;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class ProdServerTickMixin {
	@Inject(method = "tickServer(Ljava/util/function/BooleanSupplier;)V", at = @At("TAIL"), remap = false)
	private void nlsMpServer$afterTick(final BooleanSupplier hasTime, final CallbackInfo ci) {
		ServerControlDispatch.onServerTick((MinecraftServer) (Object) this);
	}
}
