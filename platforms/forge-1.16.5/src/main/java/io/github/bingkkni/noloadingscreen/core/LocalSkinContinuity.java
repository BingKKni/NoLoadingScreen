package io.github.bingkkni.noloadingscreen.core;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ResourceLocation;

/** Bridges the local player's remembered skin while a new server's skin lookup is still pending (1.16.5). */
public final class LocalSkinContinuity {
	@Nullable private static UUID profileId;
	@Nullable private static LocalSkinPreloader.SkinEntry remembered;

	private LocalSkinContinuity() {}

	public static LocalSkinPreloader.SkinEntry resolve(
		final UUID playerId,
		final LocalSkinPreloader.SkinEntry current,
		final boolean pending
	) {
		if (!pending || !hasDefaultBody(playerId, current)) {
			profileId = playerId;
			remembered = current;
			return current;
		}
		LocalSkinPreloader.SkinEntry previous = remembered;
		if (!playerId.equals(profileId) || previous == null) return current;
		return new LocalSkinPreloader.SkinEntry(
			previous.skin(),
			current.cape() != null ? current.cape() : previous.cape(),
			current.elytra() != null ? current.elytra() : previous.elytra(),
			previous.model()
		);
	}

	private static boolean hasDefaultBody(final UUID playerId, final LocalSkinPreloader.SkinEntry current) {
		ResourceLocation defaultSkin = DefaultPlayerSkin.getDefaultSkin(playerId);
		return defaultSkin.equals(current.skin());
	}

	public static void clear() {
		profileId = null;
		remembered = null;
	}
}
