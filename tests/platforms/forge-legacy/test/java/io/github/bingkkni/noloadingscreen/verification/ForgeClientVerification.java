package io.github.bingkkni.noloadingscreen.verification;

import cpw.mods.modlauncher.TransformingClassLoader;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;
import org.spongepowered.asm.mixin.MixinEnvironment;

/** Validates Forge discovery and delegates to the shared Java 17 era ClientVerification suite. */
public final class ForgeClientVerification {
	private ForgeClientVerification() {}

	public static void run() throws Exception {
		if (FMLLoader.getDist() != Dist.CLIENT
			|| MixinEnvironment.getCurrentEnvironment().getSide() != MixinEnvironment.Side.CLIENT) {
			throw new AssertionError("Verification requires native Forge CLIENT transformation");
		}
		if (LoadingModList.get() == null || !LoadingModList.get().getErrors().isEmpty()) {
			throw new AssertionError("Forge mod discovery errors: "
				+ (LoadingModList.get() == null ? "null" : LoadingModList.get().getErrors()));
		}
		if (LoadingModList.get().getModFileById(NoLoadingScreen.MOD_ID) == null) {
			throw new AssertionError("Forge did not discover NoLoadingScreen");
		}
		ClassLoader loader = ForgeClientVerification.class.getClassLoader();
		if (!(loader instanceof TransformingClassLoader)) {
			throw new AssertionError("Expected ModLauncher TransformingClassLoader, got " + loader);
		}
		ClientVerification.run();
	}
}
