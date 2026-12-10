package io.github.bingkkni.noloadingscreen.core;

import java.util.UUID;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

/** Bridges the local player's remembered skin texture and model while a new server's lookup is pending (1.18.2 - 1.20.1). */
public final class LocalSkinContinuity {
	private static @Nullable UUID profileId;
	private static @Nullable ResourceLocation skinTexture;
	private static @Nullable ResourceLocation capeTexture;
	private static @Nullable ResourceLocation elytraTexture;
	private static @Nullable String modelName;

	private LocalSkinContinuity() {}

	public static ResourceLocation resolveSkin(final UUID playerId, final ResourceLocation current, final String currentModel, final boolean pending) {
		ResourceLocation defaultSkin = DefaultPlayerSkin.getDefaultSkin(playerId);
		if (!pending || !current.equals(defaultSkin)) {
			profileId = playerId;
			skinTexture = current;
			modelName = currentModel;
			return current;
		}
		if (!playerId.equals(profileId) || skinTexture == null) return current;
		return skinTexture;
	}

	public static String resolveModel(final UUID playerId, final String current, final boolean pending) {
		if (!pending) return current;
		return playerId.equals(profileId) && modelName != null ? modelName : current;
	}

	public static @Nullable ResourceLocation resolveCape(final UUID playerId, final @Nullable ResourceLocation current, final boolean pending) {
		if (!pending || current != null) {
			if (playerId.equals(profileId) && current != null) capeTexture = current;
			return current;
		}
		return playerId.equals(profileId) ? capeTexture : null;
	}

	public static @Nullable ResourceLocation resolveElytra(final UUID playerId, final @Nullable ResourceLocation current, final boolean pending) {
		if (!pending || current != null) {
			if (playerId.equals(profileId) && current != null) elytraTexture = current;
			return current;
		}
		return playerId.equals(profileId) ? elytraTexture : null;
	}

	public static void clear() {
		profileId = null;
		skinTexture = null;
		capeTexture = null;
		elytraTexture = null;
		modelName = null;
	}
}
