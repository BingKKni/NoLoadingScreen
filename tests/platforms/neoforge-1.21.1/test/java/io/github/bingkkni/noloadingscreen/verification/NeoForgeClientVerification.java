package io.github.bingkkni.noloadingscreen.verification;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.LoadingModList;
import org.spongepowered.asm.mixin.MixinEnvironment;

/** Entrypoint in NeoForge 1.21.1 (FML 4) transformed game layer before window creation. */
public final class NeoForgeClientVerification {
	private NeoForgeClientVerification() {}

	public static void main(final String[] args) throws Exception {
		if (FMLEnvironment.dist != Dist.CLIENT
			|| MixinEnvironment.getCurrentEnvironment().getSide() != MixinEnvironment.Side.CLIENT) {
			throw new AssertionError("Verification requires native CLIENT transformation");
		}
		if (LoadingModList.get().hasErrors()) {
			throw new AssertionError("NeoForge discovery failed: " + LoadingModList.get().getModLoadingIssues());
		}
		if (LoadingModList.get().getModFileById(NoLoadingScreen.MOD_ID) == null) {
			throw new AssertionError("NeoForge did not discover NoLoadingScreen");
		}
		ClientVerification.run();
	}
}
