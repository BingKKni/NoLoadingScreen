package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import net.minecraft.util.concurrent.ThreadTaskExecutor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Runs GLFW input callbacks inline during synchronous LoadingWaitLoop polling without conflicting with ViaForge. */
@Mixin(ThreadTaskExecutor.class)
public abstract class ThreadTaskExecutorMixin {
	@Inject(method = "execute", at = @At("HEAD"), cancellable = true)
	private void nls$dispatchPolledClientInput(final Runnable task, final CallbackInfo ci) {
		if (LoadingWaitLoop.shouldRunPolledInputInline((ThreadTaskExecutor<?>) (Object) this)) {
			task.run();
			ci.cancel();
		}
	}
}
