package io.github.bingkkni.noloadingscreen.compat;

import io.github.bingkkni.noloadingscreen.core.JoinClassWarmup;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Detects Sodium and softly warms its common first-join classes without touching private internals. */
public final class SodiumCompatibility {
	public static final String MOD_ID = "sodium";

	private static final String[] COMMON_WARMUP_CLASSES = {
		"net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager",
		"net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildContext",
		"net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderCache",
		"net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.trigger.SortTriggering",
		"net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.trigger.DirectTriggers",
		"net.caffeinemc.mods.sodium.client.services.FluidRendererFactory"
	};

	private SodiumCompatibility() {}

	public static boolean enabled() {
		return CompatibilityProbe.isModLoaded(MOD_ID);
	}

	public static void prepareClasses() {
		Optional<String> version = CompatibilityProbe.modVersion(MOD_ID);
		if (version.isEmpty()) return;
		List<String> targets = new ArrayList<>(COMMON_WARMUP_CLASSES.length + 1);
		for (String name : COMMON_WARMUP_CLASSES) targets.add(name);
		String platformFluidRenderer = LoaderServices.sodiumFluidRenderer();
		if (platformFluidRenderer != null && !platformFluidRenderer.isBlank()) {
			targets.add(platformFluidRenderer);
		}
		int resolved = JoinClassWarmup.resolveAll(targets.toArray(String[]::new));
		if (resolved == targets.size()) {
			CompatibilityProbe.LOGGER.info(
				"Prepared {} Sodium ({}) first-join classes", resolved, version.get()
			);
		} else {
			CompatibilityProbe.LOGGER.warn(
				"Prepared {}/{} Sodium ({}) first-join classes; missing internal types were skipped",
				resolved,
				targets.size(),
				version.get()
			);
		}
	}
}
