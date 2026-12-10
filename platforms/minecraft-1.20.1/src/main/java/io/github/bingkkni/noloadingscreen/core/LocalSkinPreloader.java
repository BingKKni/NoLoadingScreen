package io.github.bingkkni.noloadingscreen.core;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftSessionService;
import io.github.bingkkni.noloadingscreen.core.platform.ClientRuntime;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.resources.SkinManager;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/** Preloads the local player's skin texture via vanilla SkinManager without blocking startup (1.18.2 - 1.20.1). */
public final class LocalSkinPreloader {
	private static volatile @Nullable UUID profileId;
	private static volatile @Nullable ResourceLocation skinLocation;
	private static volatile @Nullable ResourceLocation capeLocation;
	private static volatile @Nullable ResourceLocation elytraLocation;
	private static volatile @Nullable String modelName;

	private LocalSkinPreloader() {}

	public static void preload(
		final GameProfile baseProfile,
		final MinecraftSessionService sessionService,
		final SkinManager skinManager,
		final Executor clientExecutor
	) {
		if (baseProfile == null || baseProfile.getId() == null) return;
		UUID targetId = baseProfile.getId();
		profileId = targetId;
		CompletableFuture.supplyAsync(() -> {
			if (!baseProfile.getProperties().containsKey("textures")) {
				try {
					return sessionService.fillProfileProperties(baseProfile, false);
				} catch (RuntimeException ignored) {
					return baseProfile;
				}
			}
			return baseProfile;
		}, ClientRuntime.backgroundExecutor()).thenAcceptAsync(filled -> {
			if (filled == null || !targetId.equals(filled.getId())) return;
			skinManager.registerSkins(filled, (type, location, profileTexture) -> {
				if (!targetId.equals(profileId)) return;
				if (type == MinecraftProfileTexture.Type.SKIN) {
					skinLocation = location;
					String meta = profileTexture.getMetadata("model");
					modelName = meta != null ? meta : "default";
				} else if (type == MinecraftProfileTexture.Type.CAPE) {
					capeLocation = location;
				} else if (type == MinecraftProfileTexture.Type.ELYTRA) {
					elytraLocation = location;
				}
			}, false);
		}, clientExecutor).exceptionally(failure -> {
			NoLoadingScreen.LOGGER.warn("Could not preload the local player skin; keeping vanilla fallback", failure);
			return null;
		});
	}

	public static boolean isLocalProfile(final UUID playerId) {
		return playerId != null && playerId.equals(profileId);
	}

	public static @Nullable ResourceLocation skinLocation(final UUID playerId) {
		return isLocalProfile(playerId) ? skinLocation : null;
	}

	public static @Nullable ResourceLocation capeLocation(final UUID playerId) {
		return isLocalProfile(playerId) ? capeLocation : null;
	}

	public static @Nullable ResourceLocation elytraLocation(final UUID playerId) {
		return isLocalProfile(playerId) ? elytraLocation : null;
	}

	public static @Nullable String modelName(final UUID playerId) {
		return isLocalProfile(playerId) ? modelName : null;
	}
}
