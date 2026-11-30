package io.github.bingkkni.noloadingscreen.verification;

import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import io.github.bingkkni.noloadingscreen.compat.SodiumCompatibility;
import io.github.bingkkni.noloadingscreen.compat.WaveyCapesCompatibility;

/** Optional artifact compatibility checks without touching third-party internals. */
public final class NeoForgeOptionalVerification {
	public static void run() {
		if (SodiumCompatibility.enabled()) SodiumCompatibility.prepareClasses();
		EntityCullingCompatibility.prepareEntity(null);
		EntityCullingCompatibility.prepareBlockEntity(null);
		if (WaveyCapesCompatibility.capture(null) != null) {
			throw new AssertionError("WaveyCapesCompatibility.capture(null) must return null");
		}
		System.out.println("NeoForge non-intrusive compatibility verification passed");
	}
}
