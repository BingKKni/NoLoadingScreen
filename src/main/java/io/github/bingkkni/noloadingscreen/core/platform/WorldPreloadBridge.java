package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import java.io.IOException;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.ClockState;
import net.minecraft.world.clock.PackedClockStates;
import net.minecraft.world.clock.ServerClockManager;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.WeatherData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.WorldData;
import org.jspecify.annotations.Nullable;

/** 26.1+ 预加载版本差异桥接（时钟、天气与流编解码）。 */
final class WorldPreloadBridge {
	private WorldPreloadBridge() {}

	static WorldData worldDataOf(final WorldStem stem) {
		return stem.worldDataAndGenSettings().data();
	}

	static long worldSeedOf(final WorldStem stem) {
		return stem.worldDataAndGenSettings().genSettings().options().seed();
	}

	static long dayTimeOf(final ServerLevel level) {
		return level.getOverworldClockTime();
	}

	static long packChunkPos(final int x, final int z) {
		return ChunkPos.pack(x, z);
	}

	static int chunkX(final ChunkPos pos) {
		return pos.x();
	}

	static int chunkZ(final ChunkPos pos) {
		return pos.z();
	}

	static void seedConnectionClock(
		final ClientPacketListener listener,
		final RegistryAccess registries,
		final WorldPreloadPlatform.@Nullable WorldEnvironment env,
		final long gameTime,
		final long defaultTicks
	) {
		if (env == null) return;
		long ticks = env.hasClock() ? env.overworldTicks() : defaultTicks;
		try {
			Holder<WorldClock> clock = registries.lookupOrThrow(Registries.WORLD_CLOCK).getOrThrow(WorldClocks.OVERWORLD);
			listener.clockManager().handleUpdates(gameTime, Map.of(clock, new ClockNetworkState(ticks, 0.0F, 1.0F)));
		} catch (RuntimeException ignored) {
			// 登录完成后由真实时钟同步接管。
		}
	}

	static WorldPreloadPlatform.WorldEnvironment readEnvironment(
		final LevelStorageSource.LevelStorageAccess access,
		final RegistryAccess registries,
		final long defaultTicks
	) {
		long overworldTicks = defaultTicks;
		boolean hasClock = false;
		float rainLevel = 0.0F;
		float thunderLevel = 0.0F;

		try {
			Path path = ServerClockManager.TYPE.id().withSuffix(".dat").resolveAgainst(access.getLevelPath(LevelResource.DATA));
			CompoundTag data = NbtIo.readCompressed(path, NbtAccounter.defaultQuota()).getCompoundOrEmpty("data");
			var clock = registries.lookupOrThrow(Registries.WORLD_CLOCK).getOrThrow(WorldClocks.OVERWORLD);
			ClockState state = PackedClockStates.CODEC.parse(RegistryOps.create(NbtOps.INSTANCE, registries), data)
				.result().map(packed -> packed.clocks().get(clock)).orElse(null);
			if (state != null) {
				overworldTicks = state.totalTicks();
				hasClock = true;
			}
		} catch (IOException | RuntimeException ignored) {
			// 缺失时钟数据时回退正午。
		}

		try {
			Optional<WeatherData> weather = LevelStorageSource.readExistingSavedData(access, registries, WeatherData.TYPE).result();
			if (weather.isPresent()) {
				WeatherData data = weather.get();
				rainLevel = data.isRaining() ? 1.0F : 0.0F;
				thunderLevel = data.isThundering() ? 1.0F : 0.0F;
			}
		} catch (RuntimeException ignored) {
			// 缺失天气数据时回退晴天。
		}

		return new WorldPreloadPlatform.WorldEnvironment(overworldTicks, hasClock, rainLevel, thunderLevel);
	}

	static void writeHeightmapLongs(final RegistryFriendlyByteBuf buf, final long[] values) {
		ByteBufCodecs.LONG_ARRAY.encode(buf, values);
	}

	static void writeBlockEntityTag(final RegistryFriendlyByteBuf buf, final CompoundTag tag) {
		ByteBufCodecs.OPTIONAL_COMPOUND_TAG.encode(buf, Optional.of(tag));
	}

	static void writeLightSectionData(
		final RegistryFriendlyByteBuf buf,
		final BitSet skyYMask,
		final BitSet blockYMask,
		final BitSet emptySkyYMask,
		final BitSet emptyBlockYMask,
		final List<byte[]> skyUpdates,
		final List<byte[]> blockUpdates
	) {
		PreloadLightPacket.writeMask(buf, skyYMask);
		PreloadLightPacket.writeMask(buf, blockYMask);
		PreloadLightPacket.writeMask(buf, emptySkyYMask);
		PreloadLightPacket.writeMask(buf, emptyBlockYMask);
		buf.writeVarInt(skyUpdates.size());
		for (byte[] bytes : skyUpdates) buf.writeByteArray(bytes);
		buf.writeVarInt(blockUpdates.size());
		for (byte[] bytes : blockUpdates) buf.writeByteArray(bytes);
	}

	static void afterLightFlushed(final ClientLevel level) {
		WorldPreload.dirtyCommittedPromotionLight(level);
	}
}
