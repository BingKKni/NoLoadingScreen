package io.github.bingkkni.noloadingscreen.verification.mixin;

import io.github.bingkkni.noloadingscreen.verification.ForgeClientVerification;
import net.minecraft.client.main.Main;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Runs under the native Forge CLIENT TransformingClassLoader on JDK 17 before GLFW window creation. */
@Mixin(Main.class)
public abstract class VerificationMainMixin {
	@Inject(method = "main", at = @At("HEAD"), remap = false)
	private static void nls$verify(final String[] args, final CallbackInfo ci) throws Exception {
		try {
			ForgeClientVerification.run();
			System.exit(0);
		} catch (Throwable failure) {
			failure.printStackTrace();
			System.exit(1);
		}
	}
}
