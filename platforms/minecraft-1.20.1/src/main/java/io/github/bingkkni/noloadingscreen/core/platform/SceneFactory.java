package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.authlib.GameProfile;
import io.github.bingkkni.noloadingscreen.core.mixin.ClientPacketListenerAccessor;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientRegistryLayer;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceKey;
import net.minecraft.stats.StatsCounter;
import net.minecraft.world.Difficulty;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import org.jspecify.annotations.Nullable;

/** Era-specific placeholder level and player construction for Minecraft 1.20.1. */
public final class SceneFactory {
	private static final long NOON = 6000L;

	private SceneFactory() {}

	public record Scene(ClientLevel level, ClientPacketListener listener) {}

	public static Scene createLevel(
		final Minecraft minecraft,
		final Connection connection,
		final RegistryAccess.Frozen registries,
		final @Nullable Holder<DimensionType> dimensionType,
		final @Nullable ResourceKey<Level> dimension,
		final int radius,
		final int seaLevel
	) {
		Holder<DimensionType> type = dimensionType != null
			? dimensionType
			: registries.registryOrThrow(Registries.DIMENSION_TYPE).getHolderOrThrow(BuiltinDimensionTypes.OVERWORLD);
		GameProfile profile = new GameProfile(minecraft.getUser().getProfileId(), minecraft.getUser().getName());
		ClientPacketListener listener = new ClientPacketListener(
			minecraft,
			null,
			connection,
			null,
			profile,
			minecraft.getTelemetryManager().createWorldSessionManager(false, null, null)
		);
		ClientPacketListenerAccessor accessor = (ClientPacketListenerAccessor) listener;
		accessor.nls$setRegistryAccess(
			accessor.nls$registryAccess().replaceFrom(ClientRegistryLayer.STATIC, registries, RegistryAccess.EMPTY)
		);
		accessor.nls$setEnabledFeatures(FeatureFlags.DEFAULT_FLAGS);

		ClientLevel.ClientLevelData levelData = new ClientLevel.ClientLevelData(Difficulty.NORMAL, false, false);
		levelData.setGameTime(NOON);
		levelData.setDayTime(NOON);
		ClientLevel level = new ClientLevel(
			listener,
			levelData,
			dimension != null ? dimension : Level.OVERWORLD,
			type,
			radius,
			radius,
			minecraft::getProfiler,
			minecraft.levelRenderer,
			false,
			0L
		);
		return new Scene(level, listener);
	}

	public static LocalPlayer createPlayer(final MultiPlayerGameMode gameMode, final ClientLevel level) {
		return gameMode.createPlayer(level, new StatsCounter(), new ClientRecipeBook());
	}
}
