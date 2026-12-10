package io.github.bingkkni.noloadingscreen.core;

import io.github.bingkkni.noloadingscreen.compat.SodiumCompatibility;

/** Resolves 1.16.5 first-join class definitions and signatures before entering a world. */
public final class JoinClassWarmup {
	private static boolean attempted;
	private static final String[] VANILLA = {
		"net.minecraft.network.NetworkManager",
		"net.minecraft.client.network.play.ClientPlayNetHandler",
		"net.minecraft.client.world.ClientWorld",
		"net.minecraft.client.multiplayer.ClientChunkProvider",
		"net.minecraft.client.multiplayer.PlayerController",
		"net.minecraft.client.entity.player.ClientPlayerEntity",
		"net.minecraft.util.palette.PalettedContainer",
		"net.minecraft.world.chunk.ChunkSection",
		"net.minecraft.world.chunk.Chunk",
		"net.minecraft.world.chunk.EmptyChunk",
		"net.minecraft.world.biome.BiomeContainer",
		"net.minecraft.world.biome.Biome",
		"net.minecraft.network.datasync.EntityDataManager",
		"net.minecraft.item.crafting.RecipeBookStatus",
		"net.minecraft.client.util.ClientRecipeBook",
		"net.minecraft.world.border.WorldBorder",
		"net.minecraft.potion.PotionBrewing",
		"it.unimi.dsi.fastutil.longs.LongAVLTreeSet",
		"it.unimi.dsi.fastutil.longs.LongSets"
	};

	private JoinClassWarmup() {}

	public static void prepare() {
		if (attempted || !NoLoadingScreenConfig.get().enabled) return;
		attempted = true;
		long start = System.nanoTime();
		resolveAll(VANILLA);
		SodiumCompatibility.prepareClasses();
		NoLoadingScreen.LOGGER.info(
			"Prepared first-join class definitions in {} ms before world entry",
			Long.valueOf((System.nanoTime() - start) / 1_000_000L)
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
		for (Class<?> nested : type.getDeclaredClasses()) {
			resolveSignatures(nested);
		}
	}

	private static void resolveSignatures(final Class<?> type) {
		type.getDeclaredConstructors();
		type.getDeclaredMethods();
		type.getDeclaredFields();
	}
}
