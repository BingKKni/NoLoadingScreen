package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.authlib.GameProfile;
import java.util.Map;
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

/** 26.1 占位世界、协议监听器与临时玩家构造工厂。 */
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

	// 组装隔离的占位 ClientPacketListener 与 ClientLevel
	public static Scene createLevel(final Minecraft minecraft, final Connection connection,
		final RegistryAccess.Frozen registries, final FeatureFlagSet enabledFeatures, final Holder<DimensionType> type,
		final @Nullable ResourceKey<Level> dimension, final int chunkRadius, final int simDistance,
		final boolean hardcore, final boolean isFlat, final boolean isDebug, final long biomeZoomSeed, final int seaLevel,
		final WorldPreloadPlatform.@Nullable WorldEnvironment environment) {
		// 直接用本地会话构建 GameProfile，避免阻塞等待远端资料请求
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
		// 须在构造 ClientLevel 前写入时钟，保证首次天空亮度采样正确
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

	// 创建全新统计与配方簿的临时玩家，不与真实会话共享状态
	public static LocalPlayer createPlayer(final MultiPlayerGameMode gameMode, final ClientLevel level) {
		return gameMode.createPlayer(level, new StatsCounter(), new ClientRecipeBook());
	}

	// 写入主世界时钟初始刻，失败时保持默认时间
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

	public static int chunkX(final ClientboundLevelChunkWithLightPacket packet) {
		return packet.getX();
	}

	public static int chunkZ(final ClientboundLevelChunkWithLightPacket packet) {
		return packet.getZ();
	}

}
