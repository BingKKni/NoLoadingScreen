package io.github.bingkkni.noloadingscreen.verification.mixin;

import io.github.bingkkni.noloadingscreen.verification.ForgeClientVerification;
import net.minecraft.client.main.Main;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Runs under the real Forge 1.16.5 CLIENT launch target on Java 8 before window creation. */
@Mixin(Main.class)
public abstract class VerificationMainMixin {
	@Inject(method = "main", at = @At("HEAD"))
	private static void nls$verify(final String[] args, final CallbackInfo ci) throws Exception {
		ForgeClientVerification.main(args);
		System.exit(0);
	}
}
