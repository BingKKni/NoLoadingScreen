package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.authlib.GameProfile;
import io.github.bingkkni.noloadingscreen.core.mixin.ClientPacketListenerAccessor;
import net.minecraft.client.ClientRecipeBook;
import io.github.bingkkni.noloadingscreen.core.PreloadLevelTarget;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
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
		return createLevel(
			minecraft, connection, registries, dimensionType, dimension,
			radius, radius, false, false, false, 0L, seaLevel, null
		);
	}

	public static Scene createLevel(
		final Minecraft minecraft,
		final Connection connection,
		final RegistryAccess.Frozen registries,
		final @Nullable Holder<DimensionType> dimensionType,
		final @Nullable ResourceKey<Level> dimension,
		final int chunkRadius,
		final int simDistance,
		final boolean hardcore,
		final boolean isFlat,
		final boolean isDebug,
		final long biomeZoomSeed,
		final int seaLevel,
		final WorldPreloadPlatform.@Nullable WorldEnvironment environment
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

		ClientLevel.ClientLevelData levelData = new ClientLevel.ClientLevelData(Difficulty.NORMAL, hardcore, isFlat);
		long initialTicks = environment != null ? environment.overworldTicks() : NOON;
		levelData.setGameTime(initialTicks);
		levelData.setDayTime(initialTicks);
		ClientLevel level = new ClientLevel(
			listener,
			levelData,
			dimension != null ? dimension : Level.OVERWORLD,
			type,
			chunkRadius,
			simDistance,
			minecraft::getProfiler,
			minecraft.levelRenderer,
			isDebug,
			biomeZoomSeed
		);
		if (environment != null) {
			level.setRainLevel(environment.rainLevel());
			level.setThunderLevel(environment.thunderLevel());
		}
		((PreloadLevelTarget) listener).nls$bindLevel(level);
		return new Scene(level, listener);
	}

	public static LocalPlayer createPlayer(final MultiPlayerGameMode gameMode, final ClientLevel level) {
		return gameMode.createPlayer(level, new StatsCounter(), new ClientRecipeBook());
	}
}
