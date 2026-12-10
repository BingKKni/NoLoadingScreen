package io.github.bingkkni.noloadingscreen.verification;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.registry.Bootstrap;
import net.minecraftforge.fml.common.Mod;

/** Production-only entry point, invoked before Minecraft creates a graphics window. */
@Mod("nls_save_verification")
public final class SavingProductionVerification {
	public static void run() throws Exception {
		Minecraft.class.getDeclaredMethod("func_213231_b", Screen.class);
		try {
			Minecraft.class.getDeclaredMethod("clearLevel", Screen.class);
			throw new AssertionError("Production verification must use SRG Minecraft");
		} catch (NoSuchMethodException expected) {
			// The release must work without development refmap translation.
		}
		Class.forName("io.github.bingkkni.noloadingscreen.internal.mixinextras.MixinExtrasBootstrap");
		try {
			Class.forName("com.llamalad7.mixinextras.MixinExtrasBootstrap");
			throw new AssertionError("Production verification must use only the private bundled runtime");
		} catch (ClassNotFoundException expected) {
			// No external MixinExtras dependency is present in this production fixture.
		}
		Bootstrap.bootStrap();
		SavingLifecycleVerification.run();
		System.out.println("SavingProductionVerification PASSED (SRG release, private MixinExtras, Java 8)");
	}
}
