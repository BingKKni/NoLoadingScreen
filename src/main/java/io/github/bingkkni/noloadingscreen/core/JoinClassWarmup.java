package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.SodiumCompatibility;
import io.github.bingkkni.noloadingscreen.core.platform.EnvironmentWarmup;

/** Resolves first-join class definitions and signatures before entering a world. */
public final class JoinClassWarmup {
	private static boolean attempted;
	private static final String[] VANILLA = {
		"net.minecraft.network.Connection",
		"net.minecraft.client.multiplayer.ClientPacketListener",
		"net.minecraft.client.multiplayer.ClientLevel",
		"net.minecraft.client.multiplayer.ClientChunkCache",
		"net.minecraft.client.multiplayer.MultiPlayerGameMode",
		"net.minecraft.client.player.LocalPlayer",
		"net.minecraft.world.level.chunk.PalettedContainerFactory",
		"net.minecraft.world.level.chunk.PalettedContainer",
		"net.minecraft.world.level.chunk.LevelChunkSection",
		"net.minecraft.world.level.chunk.LevelChunk",
		"net.minecraft.world.level.chunk.EmptyLevelChunk",
		"net.minecraft.world.level.entity.EntitySectionStorage",
		"net.minecraft.world.level.entity.TransientEntitySectionManager",
		"net.minecraft.network.syncher.SynchedEntityData",
		"net.minecraft.world.level.biome.Biome",
		"net.minecraft.stats.RecipeBookSettings",
		"net.minecraft.client.ClientRecipeBook",
		"net.minecraft.world.level.border.WorldBorder",
		"it.unimi.dsi.fastutil.longs.LongAVLTreeSet",
		"it.unimi.dsi.fastutil.longs.LongSets"
	};

	private JoinClassWarmup() {}

	public static void prepare() {
		if (attempted || !NoLoadingScreenConfig.get().enabled) return;
		attempted = true;
		long start = System.nanoTime();
		resolveAll(VANILLA);
		resolveAll(EnvironmentWarmup.types());
		SodiumCompatibility.prepareClasses();
		NoLoadingScreen.LOGGER.info(
			"Prepared first-join class definitions in {} ms before world entry",
			(System.nanoTime() - start) / 1_000_000L
		);
	}

	public static int resolveAll(final String[] names) {
		int resolved = 0;
		for (String name : names) {
			try {
				resolve(name);
				resolved++;
			} catch (ClassNotFoundException | LinkageError failure) {
				NoLoadingScreen.LOGGER.warn(
					"Could not prepare first-join type {}; leaving normal first use intact",
					name,
					failure
				);
			}
		}
		return resolved;
	}

	static void resolve(final String name) throws ClassNotFoundException {
		Class<?> type = Class.forName(name, false, JoinClassWarmup.class.getClassLoader());
		resolveSignatures(type);
		for (Class<?> nested : type.getDeclaredClasses()) resolveSignatures(nested);
	}

	private static void resolveSignatures(final Class<?> type) {
		type.getDeclaredConstructors();
		type.getDeclaredMethods();
		type.getDeclaredFields();
	}
}
