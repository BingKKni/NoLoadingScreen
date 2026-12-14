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
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.ItemActivation;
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

/** 26.3 占位世界、协议监听器与临时玩家构造工厂。 */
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

	// 组装隔离的 26.3 占位 ClientPacketListener 与 ClientLevel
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
			minecraft.getTelemetryManager().createWorldSessionManager(false, null, null, UUID.randomUUID()),
			registries,
			enabledFeatures,
			"noloadingscreen:placeholder",
			// 隔离加载器会话附件，离线连接不会访问该保留域名
			new ServerData("NoLoadingScreen placeholder", "placeholder.noloadingscreen.invalid", ServerData.Type.OTHER),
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
		// 26.3 ClientLevel 关联 levelExtractor 而非 levelRenderer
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

	// 创建隔离统计、配方簿与图腾激活态的临时玩家（26.3 新增 ItemActivation）
	public static LocalPlayer createPlayer(final MultiPlayerGameMode gameMode, final ClientLevel level) {
		return gameMode.createPlayer(level, new StatsCounter(), new ClientRecipeBook(), new ItemActivation());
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

	// 直接替换区块数据并返回对应光照数据包（26.3 记录风格访问器）
	public static ClientboundLightUpdatePacketData installChunkData(
		final ClientLevel level, final ClientboundLevelChunkWithLightPacket packet
	) {
		level.getChunkSource().replaceWithPacketData(packet.x(), packet.z(), packet.chunkData());
		return packet.lightData();
	}

	public static int chunkX(final ClientboundLevelChunkWithLightPacket packet) {
		return packet.x();
	}

	public static int chunkZ(final ClientboundLevelChunkWithLightPacket packet) {
		return packet.z();
	}

}
