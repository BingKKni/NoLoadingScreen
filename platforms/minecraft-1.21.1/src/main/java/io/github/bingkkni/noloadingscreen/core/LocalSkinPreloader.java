package io.github.bingkkni.noloadingscreen.core;

import com.mojang.authlib.GameProfile;
import io.github.bingkkni.noloadingscreen.core.platform.ProfileLookup;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.SkinManager;
import org.jspecify.annotations.Nullable;

/** Preloads and retains the local player skin across joins and menus (1.21.1). */
public final class LocalSkinPreloader {
	private static @Nullable UUID profileId;
	private static CompletableFuture<@Nullable PlayerSkin> skin = CompletableFuture.completedFuture(null);

	private LocalSkinPreloader() {}

	public static void preload(
		final UUID playerId,
		final CompletableFuture<?> profileFuture,
		final SkinManager skinManager,
		final Executor clientExecutor
	) {
		profileId = playerId;
		skin = profileFuture.thenComposeAsync(result -> {
			GameProfile profile = ProfileLookup.profile(result);
			if (profile == null || !playerId.equals(profile.getId())) {
				return CompletableFuture.<PlayerSkin>completedFuture(null);
			}
			return skinManager.getOrLoad(profile);
		}, clientExecutor).exceptionally(failure -> {
			NoLoadingScreen.LOGGER.warn("Could not preload the local player skin; keeping vanilla fallback", failure);
			return null;
		});
	}

	public static boolean isLocalProfile(final UUID playerId) {
		return playerId.equals(profileId);
	}

	public static @Nullable PlayerSkin get(final UUID playerId) {
		return playerId.equals(profileId) ? skin.getNow(null) : null;
	}
}
