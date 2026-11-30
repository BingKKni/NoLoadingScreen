package io.github.bingkkni.noloadingscreen.verification;

import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import io.github.bingkkni.noloadingscreen.compat.SodiumCompatibility;
import io.github.bingkkni.noloadingscreen.compat.WaveyCapesCompatibility;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import java.lang.reflect.Method;
import java.util.Arrays;

/** Verifies non-intrusive compatibility bindings for optional third-party optimization mods. */
public final class OptionalModVerification {
    private OptionalModVerification() {}

    public static void run() throws ReflectiveOperationException {
        boolean sodium = SodiumCompatibility.enabled();
        boolean culling = EntityCullingCompatibility.enabled();
        boolean wavey = LoaderServices.isModLoaded(WaveyCapesCompatibility.MOD_ID);

        if (Boolean.getBoolean("nls.verify.compatibility") && !sodium && !culling && !wavey) {
            throw new AssertionError("Compatibility run requires at least one optional third-party mod artifact");
        }

        if (sodium) {
            SodiumCompatibility.prepareClasses();
            assertHasHook(findRendererTarget(), "nls$detachBeforeWorldReplacement");
            System.out.println("Verified non-intrusive Sodium handoff hook (" + LoaderServices.modVersion(SodiumCompatibility.MOD_ID).orElse("?") + ")");
        }
        if (culling) {
            assertHasHook(findRendererTarget(), "nls$requestEntityVisibilityGrace");
            assertHasHook("net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher", "nls$requestBlockVisibilityGrace");
            EntityCullingCompatibility.prepareEntity(null);
            EntityCullingCompatibility.prepareBlockEntity(null);
            System.out.println("Verified non-intrusive EntityCulling hooks (" + LoaderServices.modVersion(EntityCullingCompatibility.MOD_ID).orElse("?") + ")");
        }
        if (wavey) {
            if (WaveyCapesCompatibility.capture(null) != null) throw new AssertionError("WaveyCapes null probe must return null");
            System.out.println("Verified non-intrusive WaveyCapes binding (" + LoaderServices.modVersion(WaveyCapesCompatibility.MOD_ID).orElse("?") + ")");
        }
    }

    private static String findRendererTarget() {
        try {
            Class.forName("net.minecraft.client.renderer.extract.LevelExtractor", false, OptionalModVerification.class.getClassLoader());
            return "net.minecraft.client.renderer.extract.LevelExtractor";
        } catch (ClassNotFoundException ignored) {
            return "net.minecraft.client.renderer.LevelRenderer";
        }
    }

    private static void assertHasHook(String className, String fragment) throws ReflectiveOperationException {
        Class<?> type = Class.forName(className, false, OptionalModVerification.class.getClassLoader());
        if (Arrays.stream(type.getDeclaredMethods()).map(Method::getName).noneMatch(name -> name.contains(fragment))) {
            throw new AssertionError(className + " missing compat hook " + fragment);
        }
    }
}
