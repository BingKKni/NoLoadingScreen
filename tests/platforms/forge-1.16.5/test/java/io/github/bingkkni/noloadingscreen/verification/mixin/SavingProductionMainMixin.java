package io.github.bingkkni.noloadingscreen.verification.mixin;

import io.github.bingkkni.noloadingscreen.verification.SavingProductionVerification;
import net.minecraft.client.main.Main;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Main.class)
public abstract class SavingProductionMainMixin {
	@Inject(method = "main", at = @At("HEAD"), remap = false)
	private static void nls$verifySavingProduction(final String[] args, final CallbackInfo ci) throws Exception {
		SavingProductionVerification.run();
		System.exit(0);
	}
}
