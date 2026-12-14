package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.authlib.GameProfile;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.stats.StatsCounter;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.ServerLinks;
import net.minecraft.world.Difficulty;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PreloadLevelTarget;
import org.jspecify.annotations.Nullable;

/** 26.2+ 占位 ClientLevel、本地玩家与区块安装工厂。 */
public final class SceneFactory {
	private static final long NOON = 6000L;
	private SceneFactory() {}

	public record Scene(ClientLevel level, ClientPacketListener listener) {}

	public static Scene createLevel(final Minecraft minecraft, final Connection connection,
		final RegistryAccess.Frozen registries, final FeatureFlagSet enabledFeatures, final Holder<DimensionType> type,
		final @Nullable ResourceKey<Level> dimension, final int radius, final int seaLevel) {
		return createLevel(minecraft, connection, registries, enabledFeatures, type, dimension, radius, seaLevel, null);
	}

	public static Scene createLevel(final Minecraft minecraft, final Connection connection,
		final RegistryAccess.Frozen registries, final FeatureFlagSet enabledFeatures, final Holder<DimensionType> type,
		final @Nullable ResourceKey<Level> dimension, final int radius, final int seaLevel,
		final WorldPreloadPlatform.@Nullable WorldEnvironment environment) {
		return createLevel(
			minecraft, connection, registries, enabledFeatures, type, dimension,
			radius, radius, false, false, false, 0L, seaLevel, environment
		);
	}

	public static Scene createLevel(final Minecraft minecraft, final Connection connection,
		final RegistryAccess.Frozen registries, final FeatureFlagSet enabledFeatures, final Holder<DimensionType> type,
		final @Nullable ResourceKey<Level> dimension, final int chunkRadius, final int simDistance,
		final boolean hardcore, final boolean isFlat, final boolean isDebug, final long biomeZoomSeed, final int seaLevel,
		final WorldPreloadPlatform.@Nullable WorldEnvironment environment) {
		// 直接用本地会话构造档案，避免 Minecraft#getGameProfile 阻塞等待网络请求
		GameProfile profile = new GameProfile(minecraft.getUser().getProfileId(), minecraft.getUser().getName());
		CommonListenerCookie cookie = new CommonListenerCookie(
			new LevelLoadTracker(),
			profile,
			minecraft.getTelemetryManager().createWorldSessionManager(false, null, null, UUID.randomUUID()),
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
		// 必须在构造 ClientLevel 前写入主世界时钟，确保首次天空亮度采样正确
		setOverworldTicks(listener, registries, initialTicks);
		ClientLevel.ClientLevelData levelData = new ClientLevel.ClientLevelData(Difficulty.NORMAL, hardcore, isFlat);
		levelData.setGameTime(initialTicks);
		ClientLevel level = new ClientLevel(
			listener,
			levelData,
			dimension != null ? dimension : Level.OVERWORLD,
			type,
			chunkRadius,
			simDistance,
			minecraft.levelExtractor,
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

	// 使用独立统计与配方书创建占位玩家，与真实会话隔离
	public static LocalPlayer createPlayer(final MultiPlayerGameMode gameMode, final ClientLevel level) {
		return gameMode.createPlayer(level, new StatsCounter(), new ClientRecipeBook());
	}

	private static void setOverworldTicks(
		final ClientPacketListener listener, final RegistryAccess.Frozen registries, final long ticks
	) {
		try {
			Holder<WorldClock> clock = registries.lookupOrThrow(Registries.WORLD_CLOCK).getOrThrow(WorldClocks.OVERWORLD);
			listener.clockManager().handleUpdates(ticks, Map.of(clock, new ClockNetworkState(ticks, 0.0F, 1.0F)));
		} catch (RuntimeException e) {
			NoLoadingScreen.LOGGER.debug("Placeholder world keeps the default time of day", e);
		}
	}

	public static ClientboundLightUpdatePacketData installChunkData(
		final ClientLevel level, final ClientboundLevelChunkWithLightPacket packet
	) {
		int x = chunkX(packet);
		int z = chunkZ(packet);
		var data = packet.getChunkData();
		level.getChunkSource().replaceWithPacketData(
			x, z, data.getReadBuffer(), data.getHeightmaps(), data.getBlockEntitiesTagsConsumer(x, z)
		);
		return packet.getLightData();
	}

	public static int chunkX(final ClientboundLevelChunkWithLightPacket packet) {
		return packet.getX();
	}

	public static int chunkZ(final ClientboundLevelChunkWithLightPacket packet) {
		return packet.getZ();
	}

}
