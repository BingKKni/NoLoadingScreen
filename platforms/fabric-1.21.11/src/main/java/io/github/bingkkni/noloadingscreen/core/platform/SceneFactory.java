package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.authlib.GameProfile;
import java.util.Map;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.ServerLinks;
import net.minecraft.stats.StatsCounter;
import net.minecraft.world.Difficulty;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.Level;
import io.github.bingkkni.noloadingscreen.core.PreloadLevelTarget;
import net.minecraft.world.level.dimension.DimensionType;
import org.jspecify.annotations.Nullable;

/** Vanilla 1.21.11 client construction with a non-networked listener. */
public final class SceneFactory {
	private static final long NOON = 6000L;
	private SceneFactory() {}

	public record Scene(ClientLevel level, ClientPacketListener listener) {}

	public static Scene createLevel(
		final Minecraft minecraft,
		final Connection connection,
		final RegistryAccess.Frozen registries,
		final FeatureFlagSet enabledFeatures,
		final Holder<DimensionType> type,
		final @Nullable ResourceKey<Level> dimension,
		final int radius,
		final int seaLevel
	) {
		return createLevel(minecraft, connection, registries, enabledFeatures, type, dimension, radius, seaLevel, null);
	}

	public static Scene createLevel(
		final Minecraft minecraft,
		final Connection connection,
		final RegistryAccess.Frozen registries,
		final FeatureFlagSet enabledFeatures,
		final Holder<DimensionType> type,
		final @Nullable ResourceKey<Level> dimension,
		final int radius,
		final int seaLevel,
		final WorldPreloadPlatform.@Nullable WorldEnvironment environment
	) {
		return createLevel(
			minecraft, connection, registries, enabledFeatures, type, dimension,
			radius, radius, false, false, false, 0L, seaLevel, environment
		);
	}

	public static Scene createLevel(
		final Minecraft minecraft,
		final Connection connection,
		final RegistryAccess.Frozen registries,
		final FeatureFlagSet enabledFeatures,
		final Holder<DimensionType> type,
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
		GameProfile profile = new GameProfile(minecraft.getUser().getProfileId(), minecraft.getUser().getName());
		CommonListenerCookie cookie = new CommonListenerCookie(
			new LevelLoadTracker(),
			profile,
			minecraft.getTelemetryManager().createWorldSessionManager(false, null, null),
			registries,
			enabledFeatures,
			"noloadingscreen:placeholder",
			null,
			null,
			Map.of(),
			null,
			Map.of(),
			ServerLinks.EMPTY,
			Map.of(),
			true
		);
		ClientPacketListener listener = new ClientPacketListener(minecraft, connection, cookie);
		long initialTicks = environment != null && environment.hasClock() ? environment.overworldTicks() : NOON;
		ClientLevel.ClientLevelData data = new ClientLevel.ClientLevelData(Difficulty.NORMAL, hardcore, isFlat);
		data.setGameTime(initialTicks);
		data.setDayTime(initialTicks);
		ClientLevel level = new ClientLevel(
			listener,
			data,
			dimension != null ? dimension : Level.OVERWORLD,
			type,
			chunkRadius,
			simDistance,
			minecraft.levelRenderer,
			isDebug,
			biomeZoomSeed,
			seaLevel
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
