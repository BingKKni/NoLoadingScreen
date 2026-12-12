package io.github.bingkkni.noloadingscreen.compat;

import io.github.bingkkni.noloadingscreen.core.JoinClassWarmup;
import java.util.Optional;

/** Detects Sodium/Embeddium/Rubidium/Magnesium on Forge 1.16.5 and warms first-join classes non-intrusively. */
public final class SodiumCompatibility {
	public static final String MOD_ID = "sodium";
	static final String[] RENDERER_MOD_IDS = {"embeddium", "rubidium", "magnesium", "sodium"};

	private SodiumCompatibility() {}

	public static boolean enabled() {
		return activeModId() != null;
	}

	public static String activeModId() {
		for (String modId : RENDERER_MOD_IDS) {
			if (CompatibilityProbe.isModLoaded(modId)) return modId;
		}
		return null;
	}

	public static void prepareClasses() {
		String modId = activeModId();
		if (modId == null) return;
		Optional<String> version = CompatibilityProbe.modVersion(modId);
		if (!version.isPresent()) return;
		String[] targets = SodiumWarmupTargets.legacy(SodiumWarmupTargets::hasClass);
		int resolved = JoinClassWarmup.resolveAll(targets);
		if (resolved == targets.length) {
			CompatibilityProbe.LOGGER.info(
				"Prepared {} {} ({}) first-join classes",
				Integer.valueOf(resolved),
				modId,
				version.get()
			);
		} else {
			CompatibilityProbe.LOGGER.warn(
				"Prepared {}/{} {} ({}) first-join classes; missing internal types were skipped",
				Integer.valueOf(resolved),
				Integer.valueOf(targets.length),
				modId,
				version.get()
			);
		}
	}
}
