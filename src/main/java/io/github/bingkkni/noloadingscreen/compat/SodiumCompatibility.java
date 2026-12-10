package io.github.bingkkni.noloadingscreen.compat;

import io.github.bingkkni.noloadingscreen.core.JoinClassWarmup;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Detects Sodium or its Forge ports and softly warms first-join classes without touching internals. */
public final class SodiumCompatibility {
	public static final String MOD_ID = "sodium";
	static final String[] RENDERER_MOD_IDS = {"sodium", "embeddium", "rubidium"};

	private static final String[] MODERN_WARMUP_CLASSES = {
		"net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager",
		"net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildContext",
		"net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderCache",
		"net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.trigger.SortTriggering",
		"net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.trigger.DirectTriggers",
		"net.caffeinemc.mods.sodium.client.services.FluidRendererFactory"
	};

	private static final String[] LEGACY_WARMUP_CLASSES = {
		"me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager",
		"me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildContext",
		"me.jellysquid.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderCache"
	};

	private SodiumCompatibility() {}

	public static boolean enabled() {
		for (String modId : RENDERER_MOD_IDS) {
			if (CompatibilityProbe.isModLoaded(modId)) return true;
		}
		return false;
	}

	private static String activeModId() {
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
		boolean modernNamespace = hasClass(MODERN_WARMUP_CLASSES[0]);
		String[] candidates = modernNamespace ? MODERN_WARMUP_CLASSES : LEGACY_WARMUP_CLASSES;
		List<String> targets = new ArrayList<String>(candidates.length + 1);
		for (String name : candidates) targets.add(name);
		if (modernNamespace) {
			String platformFluidRenderer = LoaderServices.sodiumFluidRenderer();
			if (platformFluidRenderer != null && !platformFluidRenderer.trim().isEmpty()) {
				targets.add(platformFluidRenderer);
			}
		}
		int resolved = JoinClassWarmup.resolveAll(targets.toArray(new String[0]));
		if (resolved == targets.size()) {
			CompatibilityProbe.LOGGER.info(
				"Prepared {} {} ({}) first-join classes", resolved, modId, version.get()
			);
		} else {
			CompatibilityProbe.LOGGER.warn(
				"Prepared {}/{} {} ({}) first-join classes; missing internal types were skipped",
				resolved,
				targets.size(),
				modId,
				version.get()
			);
		}
	}

	private static boolean hasClass(final String className) {
		try {
			Class.forName(className, false, SodiumCompatibility.class.getClassLoader());
			return true;
		} catch (Throwable ignored) {
			return false;
		}
	}
}
