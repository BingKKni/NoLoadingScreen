package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.serialization.Dynamic;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.WorldStem;
import net.minecraft.util.Mth;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.ServerClockManager;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.saveddata.WeatherData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.WorldData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Read-only save inspection, Anvil region decoding, and chunk mounting for 26.2 singleplayer preloading. */
public final class WorldPreloadPlatform {
	private static final int SECTOR_BYTES = 4096;
	private static final int CHUNK_HEADER_BYTES = 5;
	private static final int EXTERNAL_STREAM_FLAG = 0x80;
	private static final long NOON_TICKS = 6000L;

	public record SpawnTarget(
		ResourceKey<Level> dimension,
		Vec3 pos,
		float yRot,
		float xRot,
		GameType gameType,
		boolean mayFly,
		boolean flying,
		Path regionDir,
		LevelStorageSource.LevelStorageAccess access
	) {
		public int chunkX() {
			return Mth.floor(this.pos.x) >> 4;
		}

		public int chunkZ() {
			return Mth.floor(this.pos.z) >> 4;
		}
	}

	public record WorldEnvironment(long overworldTicks, boolean hasClock, float rainLevel, float thunderLevel) {
		public static final WorldEnvironment DEFAULT = new WorldEnvironment(NOON_TICKS, false, 0.0F, 0.0F);
	}

	public record WorldStemSettings(
		RegistryAccess.Frozen registries,
		FeatureFlagSet features,
		Holder<DimensionType> dimensionType,
		boolean hardcore,
		boolean isFlat,
		boolean isDebug,
		long biomeZoomSeed,
		int seaLevel
	) {}

	public record RawChunk(int compressionId, byte[] compressedBytes) {}

	public record BlockEntitySeed(BlockPos pos, BlockEntityType<?> type, CompoundTag tag) {}

	public record DecodedChunk(
		int chunkX,
		int chunkZ,
		byte[] sectionBytes,
		Map<Heightmap.Types, long[]> heightmaps,
		int minLightSection,
		@Nullable DataLayer[] skyLight,
		@Nullable DataLayer[] blockLight,
		List<BlockEntitySeed> blockEntities
	) {}

	private WorldPreloadPlatform() {}

	public static int currentDataVersion() {
		return SharedConstants.getCurrentVersion().dataVersion().version();
	}

	public static @Nullable SpawnTarget readSpawnTarget(
		final LevelStorageSource.@Nullable LevelStorageAccess access,
		final @Nullable Dynamic<?> levelDataTag,
		final @Nullable Minecraft minecraft
	) {
		if (access == null || levelDataTag == null) return null;
		int expectedVersion = currentDataVersion();
		int dataVersion = levelDataTag.get("DataVersion").asInt(-1);
		if (dataVersion != expectedVersion) {
			NoLoadingScreen.LOGGER.debug("[preload] skipping world with DataVersion {} (expected {})", dataVersion, expectedVersion);
			return null;
		}

		CompoundTag playerTag = readPlayerTag(access, levelDataTag, minecraft);
		if (playerTag == null) return null;

		ListTag posList = playerTag.getListOrEmpty("Pos");
		if (posList.size() < 3) return null;
		double x = posList.getDoubleOr(0, Double.NaN);
		double y = posList.getDoubleOr(1, Double.NaN);
		double z = posList.getDoubleOr(2, Double.NaN);
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return null;

		ListTag rotList = playerTag.getListOrEmpty("Rotation");
		float yRot = rotList.size() >= 1 ? rotList.getFloatOr(0, 0.0F) : 0.0F;
		float xRot = rotList.size() >= 2 ? rotList.getFloatOr(1, 0.0F) : 0.0F;
		if (!Float.isFinite(yRot)) yRot = 0.0F;
		if (!Float.isFinite(xRot)) xRot = 0.0F;

		String dimRaw = playerTag.getStringOr("Dimension", "minecraft:overworld");
		Identifier dimId = Identifier.tryParse(dimRaw);
		if (dimId == null) return null;
		ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, dimId);

		GameType gameType = GameType.byId(playerTag.getIntOr("playerGameType", GameType.SURVIVAL.getId()));
		CompoundTag abilities = playerTag.getCompoundOrEmpty("abilities");
		// Never blindly grant flight from Creative mode; respect mods/rules that revoke abilities.mayfly.
		boolean mayFly = abilities.contains("mayfly")
			? abilities.getBooleanOr("mayfly", false)
			: gameType == GameType.SPECTATOR;
		boolean flying = mayFly && abilities.getBooleanOr("flying", false);

		Path regionDir = access.getDimensionPath(dimension).resolve("region");
		if (!Files.isDirectory(regionDir)) return null;

		return new SpawnTarget(dimension, new Vec3(x, y, z), yRot, xRot, gameType, mayFly, flying, regionDir, access);
	}

	private static @Nullable CompoundTag readPlayerTag(
		final LevelStorageSource.LevelStorageAccess access,
		final Dynamic<?> levelDataTag,
		final @Nullable Minecraft minecraft
	) {
		UUID profileUuid = minecraft != null && minecraft.getUser() != null ? minecraft.getUser().getProfileId() : null;
		UUID savedUuid = levelDataTag.get("singleplayer_uuid")
			.flatMap(UUIDUtil.CODEC::parse)
			.result()
			.orElse(null);

		List<Path> candidates = new ArrayList<Path>(4);
		Path playerDir = access.getLevelPath(LevelResource.PLAYER_DATA_DIR);
		Path oldPlayerDir = access.getLevelPath(LevelResource.PLAYER_OLD_DATA_DIR);
		if (profileUuid != null) candidates.add(playerDir.resolve(profileUuid + ".dat"));
		if (savedUuid != null && !savedUuid.equals(profileUuid)) candidates.add(playerDir.resolve(savedUuid + ".dat"));
		if (profileUuid != null) candidates.add(oldPlayerDir.resolve(profileUuid + ".dat"));
		if (savedUuid != null && !savedUuid.equals(profileUuid)) candidates.add(oldPlayerDir.resolve(savedUuid + ".dat"));

		for (Path candidate : candidates) {
			if (!Files.isRegularFile(candidate)) continue;
			try {
				return NbtIo.readCompressed(candidate, NbtAccounter.unlimitedHeap());
			} catch (IOException | RuntimeException e) {
				NoLoadingScreen.LOGGER.debug("[preload] failed to read player data {}", candidate.getFileName(), e);
			}
		}

		Optional<?> legacyPlayer = levelDataTag.get("Player").result().map(Dynamic::getValue);
		if (legacyPlayer.isPresent() && legacyPlayer.get() instanceof CompoundTag tag) {
			return tag;
		}
		return null;
	}

	public static @Nullable Holder<DimensionType> resolveDimensionType(
		final RegistryAccess registries,
		final ResourceKey<Level> dimension
	) {
		Optional<Registry<LevelStem>> stems = registries.lookup(Registries.LEVEL_STEM);
		if (stems.isPresent()) {
			ResourceKey<LevelStem> stemKey = ResourceKey.create(Registries.LEVEL_STEM, dimension.identifier());
			Optional<Holder.Reference<LevelStem>> stem = stems.get().get(stemKey);
			if (stem.isPresent()) {
				return stem.get().value().type();
			}
		}

		Optional<Registry<DimensionType>> types = registries.lookup(Registries.DIMENSION_TYPE);
		if (types.isEmpty()) return null;
		ResourceKey<DimensionType> typeKey;
		if (Level.OVERWORLD.equals(dimension)) {
			typeKey = BuiltinDimensionTypes.OVERWORLD;
		} else if (Level.NETHER.equals(dimension)) {
			typeKey = BuiltinDimensionTypes.NETHER;
		} else if (Level.END.equals(dimension)) {
			typeKey = BuiltinDimensionTypes.END;
		} else {
			return null;
		}
		return types.get().get(typeKey).orElse(null);
	}

	public static @Nullable WorldStemSettings extractWorldStemSettings(
		final @Nullable WorldStem stem,
		final ResourceKey<Level> dimension
	) {
		if (stem == null) return null;
		RegistryAccess.Frozen registries = stem.registries().compositeAccess();
		WorldData data = stem.worldDataAndGenSettings().data();
		WorldGenSettings gen = stem.worldDataAndGenSettings().genSettings();

		Holder<DimensionType> dimType = null;
		int seaLevel = 63;
		Optional<Registry<LevelStem>> stems = registries.lookup(Registries.LEVEL_STEM);
		if (stems.isPresent()) {
			ResourceKey<LevelStem> stemKey = ResourceKey.create(Registries.LEVEL_STEM, dimension.identifier());
			Optional<Holder.Reference<LevelStem>> stemHolder = stems.get().get(stemKey);
			if (stemHolder.isPresent()) {
				dimType = stemHolder.get().value().type();
				seaLevel = stemHolder.get().value().generator().getSeaLevel();
			}
		}
		if (dimType == null) {
			dimType = resolveDimensionType(registries, dimension);
		}
		if (dimType == null) return null;

		long biomeZoomSeed = BiomeManager.obfuscateSeed(gen.options().seed());
		return new WorldStemSettings(
			registries,
			data.enabledFeatures(),
			dimType,
			data.isHardcore(),
			data.isFlatWorld(),
			data.isDebugWorld(),
			biomeZoomSeed,
			seaLevel
		);
	}

	public static void seedConnectionClock(
		final ClientPacketListener listener,
		final RegistryAccess registries,
		final @Nullable WorldEnvironment env
	) {
		if (env == null || !env.hasClock()) return;
		try {
			Holder<WorldClock> clock = registries.lookupOrThrow(Registries.WORLD_CLOCK).getOrThrow(WorldClocks.OVERWORLD);
			listener.clockManager().handleUpdates(
				env.overworldTicks(),
				Map.of(clock, new ClockNetworkState(env.overworldTicks(), 0.0F, 1.0F))
			);
		} catch (RuntimeException ignored) {
			// Real server clock sync updates the connection shortly after login.
		}
	}

	public static WorldEnvironment readEnvironment(
		final LevelStorageSource.LevelStorageAccess access,
		final RegistryAccess registries
	) {
		long overworldTicks = NOON_TICKS;
		boolean hasClock = false;
		float rainLevel = 0.0F;
		float thunderLevel = 0.0F;

		try {
			Optional<ServerClockManager> clocks = LevelStorageSource.readExistingSavedData(access, registries, ServerClockManager.TYPE).result();
			if (clocks.isPresent()) {
				Optional<Holder.Reference<WorldClock>> overworld = registries.lookupOrThrow(Registries.WORLD_CLOCK).get(WorldClocks.OVERWORLD);
				if (overworld.isPresent()) {
					overworldTicks = clocks.get().getTotalTicks(overworld.get());
					hasClock = true;
				}
			}
		} catch (RuntimeException ignored) {
			// Default noon clock remains safe when saved clock data is absent.
		}

		try {
			Optional<WeatherData> weather = LevelStorageSource.readExistingSavedData(access, registries, WeatherData.TYPE).result();
			if (weather.isPresent()) {
				WeatherData data = weather.get();
				rainLevel = data.isRaining() ? 1.0F : 0.0F;
				thunderLevel = data.isThundering() ? 1.0F : 0.0F;
			}
		} catch (RuntimeException ignored) {
			// Default clear weather remains safe when weather data is absent.
		}

		return new WorldEnvironment(overworldTicks, hasClock, rainLevel, thunderLevel);
	}

	/** Reads compressed chunk payloads strictly read-only and closes the channel before returning. */
	public static Map<ChunkPos, RawChunk> readRegionRawChunks(
		final Path regionDir,
		final int regionX,
		final int regionZ,
		final List<ChunkPos> targets,
		final BooleanSupplier cancelled
	) {
		Map<ChunkPos, RawChunk> result = new HashMap<ChunkPos, RawChunk>();
		if (targets.isEmpty() || cancelled.getAsBoolean()) return result;

		Path regionFile = regionDir.resolve("r." + regionX + "." + regionZ + ".mca");
		if (!Files.isRegularFile(regionFile)) return result;

		try (FileChannel channel = FileChannel.open(regionFile, StandardOpenOption.READ)) {
			long fileSize = channel.size();
			if (fileSize < SECTOR_BYTES) return result;

			ByteBuffer header = ByteBuffer.allocate(SECTOR_BYTES);
			if (!readFully(channel, header, 0L)) return result;
			header.flip();

			ByteBuffer chunkHeader = ByteBuffer.allocate(CHUNK_HEADER_BYTES);
			for (ChunkPos pos : targets) {
				if (cancelled.getAsBoolean()) break;
				int localX = pos.x() & 31;
				int localZ = pos.z() & 31;
				int entry = header.getInt((localX + localZ * 32) * 4);
				if (entry == 0) continue;

				int sectorOffset = entry >>> 8;
				int sectorCount = entry & 0xFF;
				if (sectorOffset < 2 || sectorCount <= 0) continue;

				long byteOffset = (long) sectorOffset * SECTOR_BYTES;
				if (byteOffset + CHUNK_HEADER_BYTES > fileSize) continue;

				chunkHeader.clear();
				if (!readFully(channel, chunkHeader, byteOffset)) continue;
				chunkHeader.flip();

				int length = chunkHeader.getInt();
				byte versionByte = chunkHeader.get();
				boolean external = (versionByte & EXTERNAL_STREAM_FLAG) != 0;
				int compressionId = versionByte & ~EXTERNAL_STREAM_FLAG;

				if (external) {
					Path extFile = regionDir.resolve("c." + pos.x() + "." + pos.z() + ".mcc");
					if (Files.isRegularFile(extFile)) {
						byte[] extBytes = Files.readAllBytes(extFile);
						if (extBytes.length > 0) {
							result.put(pos, new RawChunk(compressionId, extBytes));
						}
					}
					continue;
				}

				int payloadLen = length - 1;
				long maxLen = Math.min((long) sectorCount * SECTOR_BYTES - CHUNK_HEADER_BYTES, fileSize - (byteOffset + CHUNK_HEADER_BYTES));
				if (payloadLen <= 0 || payloadLen > maxLen) continue;

				ByteBuffer payload = ByteBuffer.allocate(payloadLen);
				if (!readFully(channel, payload, byteOffset + CHUNK_HEADER_BYTES)) continue;
				result.put(pos, new RawChunk(compressionId, payload.array()));
			}
		} catch (IOException e) {
			NoLoadingScreen.LOGGER.debug("[preload] failed to read region r.{}.{}.mca", regionX, regionZ, e);
		}
		return result;
	}

	private static boolean readFully(final FileChannel channel, final ByteBuffer buffer, final long position) throws IOException {
		long offset = position;
		while (buffer.hasRemaining()) {
			int read = channel.read(buffer, offset);
			if (read < 0) return false;
			offset += read;
		}
		return true;
	}

	public static @Nullable DecodedChunk decodeChunk(
		final int chunkX,
		final int chunkZ,
		final int compressionId,
		final byte[] compressedBytes,
		final DimensionType dimensionType,
		final PalettedContainerFactory containerFactory,
		final int expectedDataVersion
	) {
		RegionFileVersion version = RegionFileVersion.fromId(compressionId);
		if (version == null) return null;

		CompoundTag chunkTag;
		try (InputStream wrapped = version.wrap(new ByteArrayInputStream(compressedBytes));
			DataInputStream input = new DataInputStream(wrapped)) {
			chunkTag = NbtIo.read(input, NbtAccounter.unlimitedHeap());
		} catch (IOException | RuntimeException e) {
			NoLoadingScreen.LOGGER.debug("[preload] failed to decompress chunk {},{}", chunkX, chunkZ, e);
			return null;
		}

		if (chunkTag.getIntOr("DataVersion", -1) != expectedDataVersion) {
			return null;
		}

		LevelHeightAccessor heightAccessor = LevelHeightAccessor.create(dimensionType.minY(), dimensionType.height());
		SerializableChunkData parsed;
		try {
			parsed = SerializableChunkData.parse(heightAccessor, containerFactory, chunkTag);
		} catch (RuntimeException e) {
			NoLoadingScreen.LOGGER.debug("[preload] failed to parse chunk {},{}", chunkX, chunkZ, e);
			return null;
		}
		if (parsed == null || !parsed.chunkStatus().isOrAfter(ChunkStatus.FULL)) {
			return null;
		}
		if (parsed.chunkPos().x() != chunkX || parsed.chunkPos().z() != chunkZ) {
			return null;
		}

		int sectionCount = heightAccessor.getSectionsCount();
		int minSectionY = heightAccessor.getMinSectionY();
		int minLightSection = minSectionY - 1;
		int lightSectionCount = sectionCount + 2;

		LevelChunkSection[] sections = new LevelChunkSection[sectionCount];
		DataLayer[] skyLight = new DataLayer[lightSectionCount];
		DataLayer[] blockLight = new DataLayer[lightSectionCount];

		for (SerializableChunkData.SectionData sectionData : parsed.sectionData()) {
			int sectionIndex = sectionData.y() - minSectionY;
			if (sectionIndex >= 0 && sectionIndex < sectionCount && sectionData.chunkSection() != null) {
				sections[sectionIndex] = sectionData.chunkSection();
			}
			int lightIndex = sectionData.y() - minLightSection;
			if (lightIndex >= 0 && lightIndex < lightSectionCount) {
				if (sectionData.skyLight() != null) skyLight[lightIndex] = sectionData.skyLight();
				if (sectionData.blockLight() != null) blockLight[lightIndex] = sectionData.blockLight();
			}
		}

		byte[] sectionBytes;
		ByteBuf rawBuf = Unpooled.buffer();
		try {
			FriendlyByteBuf buf = new FriendlyByteBuf(rawBuf);
			for (int i = 0; i < sectionCount; i++) {
				LevelChunkSection section = sections[i];
				if (section == null) {
					section = new LevelChunkSection(containerFactory);
				}
				section.write(buf);
			}
			sectionBytes = new byte[rawBuf.readableBytes()];
			rawBuf.readBytes(sectionBytes);
		} finally {
			rawBuf.release();
		}

		Map<Heightmap.Types, long[]> heightmaps = new EnumMap<Heightmap.Types, long[]>(Heightmap.Types.class);
		for (Map.Entry<Heightmap.Types, long[]> entry : parsed.heightmaps().entrySet()) {
			if (entry.getKey().sendToClient() && entry.getValue() != null) {
				heightmaps.put(entry.getKey(), entry.getValue().clone());
			}
		}

		List<BlockEntitySeed> blockEntities = extractSafeBlockEntities(
			chunkX, chunkZ, heightAccessor, parsed.blockEntities()
		);

		return new DecodedChunk(
			chunkX,
			chunkZ,
			sectionBytes,
			heightmaps,
			minLightSection,
			skyLight,
			blockLight,
			blockEntities
		);
	}

	private static List<BlockEntitySeed> extractSafeBlockEntities(
		final int chunkX,
		final int chunkZ,
		final LevelHeightAccessor heightAccessor,
		final List<CompoundTag> tags
	) {
		if (tags.isEmpty()) return List.of();
		List<BlockEntitySeed> seeds = new ArrayList<BlockEntitySeed>();
		for (CompoundTag tag : tags) {
			String idStr = tag.getStringOr("id", "");
			if (idStr.isEmpty()) continue;
			Identifier id = Identifier.tryParse(idStr);
			if (id == null || !"minecraft".equals(id.getNamespace())) continue;
			Optional<BlockEntityType<?>> type = BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(id);
			if (type.isEmpty()) continue;
			int x = tag.getIntOr("x", Integer.MIN_VALUE);
			int y = tag.getIntOr("y", Integer.MIN_VALUE);
			int z = tag.getIntOr("z", Integer.MIN_VALUE);
			if ((x >> 4) != chunkX || (z >> 4) != chunkZ || heightAccessor.isOutsideBuildHeight(y)) continue;
			seeds.add(new BlockEntitySeed(new BlockPos(x, y, z), type.get(), tag.copy()));
		}
		return seeds;
	}

	public static ClientboundLevelChunkWithLightPacket buildChunkPacket(
		final RegistryAccess registries,
		final boolean hasSkyLight,
		final DecodedChunk chunk,
		final boolean includeBlockEntities
	) {
		ByteBuf raw = Unpooled.buffer();
		try {
			RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(raw, registries);
			buf.writeInt(chunk.chunkX());
			buf.writeInt(chunk.chunkZ());

			Map<Heightmap.Types, long[]> heightmaps = chunk.heightmaps();
			buf.writeVarInt(heightmaps.size());
			for (Map.Entry<Heightmap.Types, long[]> entry : heightmaps.entrySet()) {
				Heightmap.Types.STREAM_CODEC.encode(buf, entry.getKey());
				buf.writeLongArray(entry.getValue());
			}

			buf.writeVarInt(chunk.sectionBytes().length);
			buf.writeBytes(chunk.sectionBytes());

			List<BlockEntitySeed> entities = includeBlockEntities ? chunk.blockEntities() : List.of();
			buf.writeVarInt(entities.size());
			for (BlockEntitySeed seed : entities) {
				int packedXZ = ((seed.pos().getX() & 15) << 4) | (seed.pos().getZ() & 15);
				buf.writeByte(packedXZ);
				buf.writeShort(seed.pos().getY());
				ByteBufCodecs.registry(Registries.BLOCK_ENTITY_TYPE).encode(buf, seed.type());
				buf.writeNbt(seed.tag());
			}

			DataLayer[] sky = chunk.skyLight();
			DataLayer[] block = chunk.blockLight();
			int lightCount = sky != null ? sky.length : (block != null ? block.length : 0);
			BitSet skyYMask = new BitSet(lightCount);
			BitSet blockYMask = new BitSet(lightCount);
			BitSet emptySkyYMask = new BitSet(lightCount);
			BitSet emptyBlockYMask = new BitSet(lightCount);
			List<byte[]> skyUpdates = new ArrayList<byte[]>(hasSkyLight ? lightCount : 0);
			List<byte[]> blockUpdates = new ArrayList<byte[]>(lightCount);

			for (int i = 0; i < lightCount; i++) {
				if (hasSkyLight) {
					DataLayer skyLayer = sky != null ? sky[i] : null;
					if (skyLayer != null && !skyLayer.isEmpty()) {
						skyYMask.set(i);
						skyUpdates.add(skyLayer.getData());
					} else {
						emptySkyYMask.set(i);
					}
				}
				DataLayer blockLayer = block != null ? block[i] : null;
				if (blockLayer != null && !blockLayer.isEmpty()) {
					blockYMask.set(i);
					blockUpdates.add(blockLayer.getData());
				} else {
					emptyBlockYMask.set(i);
				}
			}

			buf.writeBitSet(skyYMask);
			buf.writeBitSet(blockYMask);
			buf.writeBitSet(emptySkyYMask);
			buf.writeBitSet(emptyBlockYMask);
			buf.writeCollection(skyUpdates, (out, bytes) -> out.writeByteArray(bytes));
			buf.writeCollection(blockUpdates, (out, bytes) -> out.writeByteArray(bytes));

			return ClientboundLevelChunkWithLightPacket.STREAM_CODEC.decode(buf);
		} finally {
			raw.release();
		}
	}

	public static boolean mountChunk(
		final @Nullable ClientPacketListener listener,
		final ClientLevel level,
		final DecodedChunk chunk,
		final boolean includeBlockEntities
	) {
		if (listener == null) return false;
		ClientboundLevelChunkWithLightPacket packet = buildChunkPacket(
			level.registryAccess(),
			level.dimensionType().hasSkyLight(),
			chunk,
			includeBlockEntities
		);
		WorldPreload.beginPacketInjection();
		try {
			listener.handleLevelChunkWithLight(packet);
		} finally {
			WorldPreload.endPacketInjection();
		}
		level.pollLightUpdates();
		level.getChunkSource().getLightEngine().runLightUpdates();
		return level.getChunkSource().hasChunk(chunk.chunkX(), chunk.chunkZ());
	}
}
