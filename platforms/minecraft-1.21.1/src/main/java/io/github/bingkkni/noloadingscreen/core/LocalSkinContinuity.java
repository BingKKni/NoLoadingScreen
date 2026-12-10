package io.github.bingkkni.noloadingscreen.core;

import java.util.UUID;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import org.jspecify.annotations.Nullable;

/** Bridges the local player's remembered skin while a new server's skin lookup is still pending (1.21.1). */
public final class LocalSkinContinuity {
	private static @Nullable UUID profileId;
	private static @Nullable PlayerSkin skin;

	private LocalSkinContinuity() {}

	public static PlayerSkin resolve(final UUID playerId, final PlayerSkin current, final boolean pending) {
		if (!pending || !hasDefaultBody(playerId, current)) {
			profileId = playerId;
			skin = current;
			return current;
		}
		PlayerSkin previous = skin;
		if (!playerId.equals(profileId) || previous == null) return current;
		return new PlayerSkin(
			previous.texture(),
			previous.textureUrl(),
			current.capeTexture() != null ? current.capeTexture() : previous.capeTexture(),
			current.elytraTexture() != null ? current.elytraTexture() : previous.elytraTexture(),
			previous.model(),
			previous.secure()
		);
	}

	private static boolean hasDefaultBody(final UUID playerId, final PlayerSkin current) {
		return current.texture().equals(DefaultPlayerSkin.get(playerId).texture());
	}

	public static void clear() {
		profileId = null;
		skin = null;
	}
}
