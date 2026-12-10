package io.github.bingkkni.noloadingscreen.core;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.SkinManager;
import net.minecraft.util.ResourceLocation;

/** Preloads the local player's skin/cape/elytra textures via vanilla SkinManager on startup (1.16.5). */
public final class LocalSkinPreloader {
	public static final class SkinEntry {
		private final ResourceLocation skin;
		@Nullable private final ResourceLocation cape;
		@Nullable private final ResourceLocation elytra;
		private final String model;

		public SkinEntry(
			final ResourceLocation skin,
			@Nullable final ResourceLocation cape,
			@Nullable final ResourceLocation elytra,
			final String model
		) {
			this.skin = skin;
			this.cape = cape;
			this.elytra = elytra;
			this.model = model;
		}

		public ResourceLocation skin() { return this.skin; }
		@Nullable public ResourceLocation cape() { return this.cape; }
		@Nullable public ResourceLocation elytra() { return this.elytra; }
		public String model() { return this.model; }
	}

	@Nullable private static volatile UUID localProfileId;
	@Nullable private static volatile ResourceLocation skinLocation;
	@Nullable private static volatile ResourceLocation capeLocation;
	@Nullable private static volatile ResourceLocation elytraLocation;
	@Nullable private static volatile String skinModel;

	private LocalSkinPreloader() {}

	public static void preload(final GameProfile profile, final SkinManager skinManager) {
		if (profile == null || profile.getId() == null || skinManager == null) return;
		final UUID id = profile.getId();
		localProfileId = id;
		try {
			skinManager.registerSkins(profile, new SkinManager.ISkinAvailableCallback() {
				@Override
				public void onSkinTextureAvailable(
					final MinecraftProfileTexture.Type type,
					final ResourceLocation location,
					final MinecraftProfileTexture profileTexture
				) {
					if (!id.equals(localProfileId)) return;
					if (type == MinecraftProfileTexture.Type.SKIN) {
						skinLocation = location;
						String metadata = profileTexture.getMetadata("model");
						skinModel = metadata != null ? metadata : "default";
					} else if (type == MinecraftProfileTexture.Type.CAPE) {
						capeLocation = location;
					} else if (type == MinecraftProfileTexture.Type.ELYTRA) {
						elytraLocation = location;
					}
				}
			}, true);
		} catch (Throwable failure) {
			NoLoadingScreen.LOGGER.warn("Could not preload local player skin; keeping vanilla fallback", failure);
		}
	}

	public static boolean isLocalProfile(@Nullable final UUID playerId) {
		return playerId != null && playerId.equals(localProfileId);
	}

	@Nullable
	public static SkinEntry get(@Nullable final UUID playerId) {
		if (!isLocalProfile(playerId)) return null;
		ResourceLocation skin = skinLocation;
		ResourceLocation cape = capeLocation;
		ResourceLocation elytra = elytraLocation;
		if (skin == null && cape == null && elytra == null) return null;
		ResourceLocation resolvedSkin = skin != null ? skin : DefaultPlayerSkin.getDefaultSkin(playerId);
		String resolvedModel = skinModel != null ? skinModel : DefaultPlayerSkin.getSkinModelName(playerId);
		return new SkinEntry(resolvedSkin, cape, elytra, resolvedModel);
	}
}
