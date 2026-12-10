package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.authlib.GameProfile;
import java.util.Map;
import net.minecraft.client.ClientRecipeBook;
import io.github.bingkkni.noloadingscreen.core.PreloadLevelTarget;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.CommonListenerCookie;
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
import net.minecraft.world.level.dimension.DimensionType;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.jspecify.annotations.Nullable;

/** NeoForge 1.21.1 client construction with explicit ConnectionType.OTHER. */
public final class SceneFactory {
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
		return createLevel(
			minecraft, connection, registries, enabledFeatures, type, dimension,
			radius, radius, false, false, false, 0L, seaLevel, null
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
			profile,
			minecraft.getTelemetryManager().createWorldSessionManager(false, null, null),
			registries,
			enabledFeatures,
			"noloadingscreen:placeholder",
			null,
			null,
			Map.of(),
			null,
			false,
			Map.of(),
			ServerLinks.EMPTY,
			ConnectionType.OTHER
		);
		ClientPacketListener listener = new ClientPacketListener(minecraft, connection, cookie);
		ClientLevel.ClientLevelData data = new ClientLevel.ClientLevelData(Difficulty.NORMAL, hardcore, isFlat);
		long initialTicks = environment != null ? environment.overworldTicks() : 6000L;
		data.setGameTime(initialTicks);
		data.setDayTime(initialTicks);
		ClientLevel level = new ClientLevel(
			listener,
			data,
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
