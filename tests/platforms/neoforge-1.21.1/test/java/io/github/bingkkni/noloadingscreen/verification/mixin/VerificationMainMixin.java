package io.github.bingkkni.noloadingscreen.verification.mixin;

import io.github.bingkkni.noloadingscreen.verification.NeoForgeClientVerification;
import net.minecraft.client.main.Main;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Runs under NeoForge 1.21.1 FML 4 CLIENT launch target before GLFW window initialization. */
@Mixin(Main.class)
public abstract class VerificationMainMixin {
	@Inject(method = "main", at = @At("HEAD"))
	private static void nls$verify(final String[] args, final CallbackInfo ci) {
		try {
			NeoForgeClientVerification.main(args);
			System.exit(0);
		} catch (Throwable failure) {
			failure.printStackTrace();
			System.exit(1);
		}
	}
}
