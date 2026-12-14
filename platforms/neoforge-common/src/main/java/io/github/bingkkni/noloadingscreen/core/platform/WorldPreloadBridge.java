package io.github.bingkkni.noloadingscreen.core.platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.WorldData;
import org.jspecify.annotations.Nullable;

/** 1.21.11 预加载版本差异桥接（level.dat 时间天气与旧版缓冲区编码）。 */
final class WorldPreloadBridge {
	private WorldPreloadBridge() {}

	static WorldData worldDataOf(final WorldStem stem) {
		return stem.worldData();
	}

	static long worldSeedOf(final WorldStem stem) {
		return stem.worldData().worldGenOptions().seed();
	}

	static long dayTimeOf(final ServerLevel level) {
		return level.getDayTime();
	}

	static long packChunkPos(final int x, final int z) {
		return ChunkPos.asLong(x, z);
	}

	static int chunkX(final ChunkPos pos) {
		return pos.x;
	}

	static int chunkZ(final ChunkPos pos) {
		return pos.z;
	}

	static void seedConnectionClock(
		final ClientPacketListener listener,
		final RegistryAccess registries,
		final WorldPreloadPlatform.@Nullable WorldEnvironment env,
		final long gameTime,
		final long defaultTicks
	) {
		// 1.21.11 直接经由 SceneFactory 的 ClientLevelData 注入时间。
	}

	static WorldPreloadPlatform.WorldEnvironment readEnvironment(
		final LevelStorageSource.LevelStorageAccess access,
		final RegistryAccess registries,
		final long defaultTicks
	) {
		long dayTime = defaultTicks;
		boolean hasTime = false;
		float rainLevel = 0.0F;
		float thunderLevel = 0.0F;
		try {
			Path levelDat = access.getLevelPath(LevelResource.LEVEL_DATA_FILE);
			if (Files.isRegularFile(levelDat)) {
				CompoundTag root = NbtIo.readCompressed(levelDat, NbtAccounter.unlimitedHeap());
				CompoundTag data = root.getCompoundOrEmpty("Data");
				if (data.contains("DayTime")) {
					dayTime = data.getLongOr("DayTime", defaultTicks);
					hasTime = true;
				}
				rainLevel = data.getBooleanOr("raining", false) ? 1.0F : 0.0F;
				thunderLevel = data.getBooleanOr("thundering", false) ? 1.0F : 0.0F;
			}
		} catch (IOException | RuntimeException ignored) {
			// level.dat 不可读时回退正午晴天。
		}
		return new WorldPreloadPlatform.WorldEnvironment(dayTime, hasTime, rainLevel, thunderLevel);
	}

	static void writeHeightmapLongs(final RegistryFriendlyByteBuf buf, final long[] values) {
		buf.writeLongArray(values);
	}

	static void writeBlockEntityTag(final RegistryFriendlyByteBuf buf, final CompoundTag tag) {
		buf.writeNbt(tag);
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
		buf.writeBitSet(skyYMask);
		buf.writeBitSet(blockYMask);
		buf.writeBitSet(emptySkyYMask);
		buf.writeBitSet(emptyBlockYMask);
		buf.writeCollection(skyUpdates, (out, bytes) -> out.writeByteArray(bytes));
		buf.writeCollection(blockUpdates, (out, bytes) -> out.writeByteArray(bytes));
	}

	static void afterLightFlushed(final ClientLevel level) {}
}
