package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.serialization.Dynamic;
import io.github.bingkkni.noloadingscreen.core.AnvilRegionReader;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderControls;
import io.github.bingkkni.noloadingscreen.core.PlaceholderMovement;
import io.github.bingkkni.noloadingscreen.core.PreloadMotionState;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.RetainedLightQueue;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.core.mixin.LocalPlayerAccessor;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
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
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.ClockState;
import net.minecraft.world.clock.PackedClockStates;
import net.minecraft.world.clock.ServerClockManager;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.chunk.LevelChunk;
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

/** Read-only save inspection, Anvil region decoding, chunk mounting, and motion handoff (26.2+). */
public final class WorldPreloadPlatform {
	private static final long NOON_TICKS = 6000L;

	public record SpawnTarget(
		ResourceKey<Level> dimension,
		String dimensionId,
		Vec3 pos,
		float yRot,
		float xRot,
		GameType gameType,
		boolean mayFly,
		boolean flying,
		boolean movementAllowed,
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

	public record BlockEntitySeed(BlockPos pos, BlockEntityType<?> type, CompoundTag tag) {}

	public record DecodedChunk(
		int chunkX,
		int chunkZ,
		byte[] sectionBytes,
		Map<Heightmap.Types, long[]> heightmaps,
		int minLightSection,
		@Nullable DataLayer[] skyLight,
		@Nullable DataLayer[] blockLight,
		List<BlockEntitySeed> blockEntities,
		@Nullable ClientboundLevelChunkWithLightPacket prebuiltPacket
	) {}

	private WorldPreloadPlatform() {}

	public static int currentDataVersion() {
		return SharedConstants.getCurrentVersion().dataVersion().version();
	}

	public static String dimensionId(final ResourceKey<Level> dimension) {
		return dimension.identifier().toString();
	}

	public static String dimensionId(final Level level) {
		return level.dimension().identifier().toString();
	}

	public static String dimensionId(final LocalPlayer player) {
		return dimensionId(player.level());
	}

	public static String dimensionId(final ServerPlayer player) {
		return dimensionId(player.level());
	}

	public static int renderDistance(final Minecraft client) {
		return client != null && client.options != null ? client.options.renderDistance().get() : WorldPreload.MAX_PRELOAD_RADIUS;
	}

	public static int simulationDistance(final Minecraft client) {
		return client != null && client.options != null ? client.options.simulationDistance().get() : WorldPreload.MAX_PRELOAD_RADIUS;
	}

	public static WorldData worldDataOf(final WorldStem stem) {
		return stem.worldDataAndGenSettings().data();
	}

	public static boolean isIntegratedServer(final MinecraftServer server) {
		return server instanceof IntegratedServer;
	}

	public static @Nullable SpawnTarget newWorldSpawn(final MinecraftServer server, final ServerLevel level) {
		var respawn = server.getWorldData().overworldData().getRespawnData();
		if (!level.dimension().equals(respawn.dimension())) return null;
		BlockPos pos = respawn.pos();
		float yaw = respawn.yaw();
		float pitch = respawn.pitch();
		if (pos == null) return null;
		return new SpawnTarget(level.dimension(), dimensionId(level), new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5),
			yaw, pitch, server.getWorldData().getGameType(), false, false, false, null, null);
	}

	public static WorldEnvironment newWorldEnvironment(final ServerLevel level) {
		return new WorldEnvironment(level.getOverworldClockTime(), true, level.getRainLevel(1.0F), level.getThunderLevel(1.0F));
	}

	public static @Nullable DecodedChunk snapshotGeneratedChunk(final ServerLevel level, final int x, final int z) {
		var source = level.getChunkSource();
		long column = ChunkPos.pack(x, z);
		LevelChunk chunk = source.chunkMap.getChunkToSend(column);
		var lightEngine = source.getLightEngine();
		if (chunk == null || !chunk.isLightCorrect() || !lightEngine.lightOnInColumn(SectionPos.getZeroNode(x, z))) return null;
		return new DecodedChunk(x, z, null, Map.of(), 0, null, null, List.of(),
			new ClientboundLevelChunkWithLightPacket(chunk, lightEngine, null, null));
	}

	public static boolean isSingleplayerOwner(final MinecraftServer server, final ServerPlayer player) {
		return server instanceof IntegratedServer integrated && integrated.isSingleplayerOwner(player.nameAndId());
	}

	public static boolean isSingleplayerOwner(final ServerPlayer player) {
		return isSingleplayerOwner(player.level().getServer(), player);
	}

	public static void applyCreationSpawnAnchor(
		final ServerPlayer player, final double x, final double y, final double z
	) {
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
		player.absSnapTo(x, y, z, player.getYRot(), player.getXRot());
		player.resetFallDistance();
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
		// Respect world NBT flight permissions rather than inferring flight from Creative mode.
		boolean mayFly = abilities.contains("mayfly")
			? abilities.getBooleanOr("mayfly", false)
			: gameType == GameType.SPECTATOR;
		boolean flying = mayFly && (abilities.contains("flying")
			? abilities.getBooleanOr("flying", false)
			: gameType == GameType.SPECTATOR);
		boolean movementAllowed = !playerTag.contains("RootVehicle")
			&& !playerTag.contains("SleepingX")
			&& playerTag.getFloatOr("Health", 20.0F) > 0.0F;

		Path regionDir = access.getDimensionPath(dimension).resolve("region");
		if (!Files.isDirectory(regionDir)) return null;

		return new SpawnTarget(
			dimension,
			dimId.toString(),
			new Vec3(x, y, z),
			yRot,
			xRot,
			gameType,
			mayFly,
			flying,
			movementAllowed,
			regionDir,
			access
		);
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
		final @Nullable WorldEnvironment env,
		final long gameTime
	) {
		if (env == null) return;
		long overworldTicks = env.hasClock() ? env.overworldTicks() : NOON_TICKS;
		try {
			Holder<WorldClock> clock = registries.lookupOrThrow(Registries.WORLD_CLOCK).getOrThrow(WorldClocks.OVERWORLD);
			listener.clockManager().handleUpdates(
				gameTime,
				Map.of(clock, new ClockNetworkState(overworldTicks, 0.0F, 1.0F))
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

	public static Object createDecoderContext(final WorldStemSettings settings) {
		return PalettedContainerFactory.create(settings.registries());
	}

	public static @Nullable DecodedChunk decodeChunk(
		final int chunkX,
		final int chunkZ,
		final AnvilRegionReader.RawChunk raw,
		final WorldStemSettings settings,
		final Object decoderContext,
		final int expectedDataVersion
	) {
		return decodeChunk(
			chunkX,
			chunkZ,
			raw.compressionId,
			raw.compressedBytes,
			settings.registries(),
			settings.dimensionType().value(),
			(PalettedContainerFactory) decoderContext,
			expectedDataVersion
		);
	}

	public static @Nullable DecodedChunk decodeChunk(
		final int chunkX,
		final int chunkZ,
		final int compressionId,
		final byte[] compressedBytes,
		final RegistryAccess registries,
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
		if (parsed == null || !parsed.lightCorrect() || !parsed.chunkStatus().isOrAfter(ChunkStatus.FULL)) {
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

		DecodedChunk decoded = new DecodedChunk(
			chunkX,
			chunkZ,
			sectionBytes,
			heightmaps,
			minLightSection,
			skyLight,
			blockLight,
			blockEntities,
			null
		);
		ClientboundLevelChunkWithLightPacket packet = buildChunkPacket(
			registries, dimensionType.hasSkyLight(), decoded, true
		);
		return new DecodedChunk(
			chunkX,
			chunkZ,
			sectionBytes,
			heightmaps,
			minLightSection,
			skyLight,
			blockLight,
			blockEntities,
			packet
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
				ByteBufCodecs.LONG_ARRAY.encode(buf, entry.getValue());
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
				ByteBufCodecs.OPTIONAL_COMPOUND_TAG.encode(buf, Optional.of(seed.tag()));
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
					} else if (skyLayer != null) {
						emptySkyYMask.set(i);
					}
				}
				DataLayer blockLayer = block != null ? block[i] : null;
				if (blockLayer != null && !blockLayer.isEmpty()) {
					blockYMask.set(i);
					blockUpdates.add(blockLayer.getData());
				} else if (blockLayer != null) {
					emptyBlockYMask.set(i);
				}
			}

			PreloadLightPacket.writeMask(buf, skyYMask);
			PreloadLightPacket.writeMask(buf, blockYMask);
			PreloadLightPacket.writeMask(buf, emptySkyYMask);
			PreloadLightPacket.writeMask(buf, emptyBlockYMask);
			buf.writeVarInt(skyUpdates.size());
			for (byte[] bytes : skyUpdates) buf.writeByteArray(bytes);
			buf.writeVarInt(blockUpdates.size());
			for (byte[] bytes : blockUpdates) buf.writeByteArray(bytes);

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
		ClientboundLevelChunkWithLightPacket packet = includeBlockEntities && chunk.prebuiltPacket() != null
			? chunk.prebuiltPacket()
			: buildChunkPacket(level.registryAccess(), level.dimensionType().hasSkyLight(), chunk, includeBlockEntities);
		WorldPreload.beginPacketInjection();
		try {
			PreloadChunkTarget.install(listener, packet);
		} finally {
			WorldPreload.endPacketInjection();
		}
		return level.getChunkSource().hasChunk(chunk.chunkX(), chunk.chunkZ());
	}

	public static void flushLightBeforeRegions(final @Nullable ClientLevel level) {
		if (level != null && (LoadingWork.active() || WorldPreload.hasPendingPromotionLight(level))) {
			flushLightUpdates(level);
		}
	}

	public static void flushLightUpdates(final ClientLevel level) {
		((RetainedLightQueue) level).nls$flushLightQueue();
		level.getChunkSource().getLightEngine().runLightUpdates();
		WorldPreload.dirtyCommittedPromotionLight(level);
	}

	public static boolean isUnverifiedSeed(final ChunkPos pos, final WorldPreload.SeedChecker checker) {
		return checker.contains(pos.x(), pos.z());
	}

	public static boolean matchesLoginMetadata(
		final ClientLevel candidate,
		final WorldStemSettings settings,
		final Object packetObj
	) {
		if (!(packetObj instanceof ClientboundLoginPacket packet)) return false;
		var spawn = packet.commonPlayerSpawnInfo();
		boolean matches = candidate.dimension().equals(spawn.dimension())
			&& candidate.dimensionType().minY() == spawn.dimensionType().value().minY()
			&& candidate.dimensionType().height() == spawn.dimensionType().value().height()
			&& candidate.dimensionType().hasSkyLight() == spawn.dimensionType().value().hasSkyLight()
			&& candidate.isDebug() == spawn.isDebug()
			&& settings.isFlat() == spawn.isFlat()
			&& settings.seaLevel() == spawn.seaLevel()
			&& settings.hardcore() == packet.hardcore()
			&& settings.biomeZoomSeed() == spawn.seed();
		if (!matches) {
			NoLoadingScreen.LOGGER.info(
				"[preload] login metadata diverged (dim={} minY={} height={} sky={} debug={} flat={} sea={} hardcore={} seed={}); rebuilding",
				Boolean.valueOf(candidate.dimension().equals(spawn.dimension())),
				Boolean.valueOf(candidate.dimensionType().minY() == spawn.dimensionType().value().minY()),
				Boolean.valueOf(candidate.dimensionType().height() == spawn.dimensionType().value().height()),
				Boolean.valueOf(candidate.dimensionType().hasSkyLight() == spawn.dimensionType().value().hasSkyLight()),
				Boolean.valueOf(candidate.isDebug() == spawn.isDebug()),
				Boolean.valueOf(settings.isFlat() == spawn.isFlat()),
				Boolean.valueOf(settings.seaLevel() == spawn.seaLevel()),
				Boolean.valueOf(settings.hardcore() == packet.hardcore()),
				Boolean.valueOf(settings.biomeZoomSeed() == spawn.seed())
			);
		}
		return matches;
	}

	public static boolean applyServerMotionSync(
		final ServerPlayer player,
		final PreloadMotionState snap,
		final double maxHorizontalDistance
	) {
		if (!snap.isFinite()
			|| !dimensionId(player.level()).equals(snap.dimensionId)
			|| player.isSleeping()
			|| player.isDeadOrDying()
			|| player.isPassenger()) {
			return false;
		}
		if (!snap.movementAllowed) {
			player.absSnapTo(player.getX(), player.getY(), player.getZ(), snap.yRot, snap.xRot);
			player.setYHeadRot(snap.yRot);
			return true;
		}
		double dx = snap.x - player.getX();
		double dz = snap.z - player.getZ();
		if (dx * dx + dz * dz > maxHorizontalDistance * maxHorizontalDistance
			|| !player.level().getWorldBorder().isWithinBounds(snap.x, snap.z)) {
			player.absSnapTo(player.getX(), player.getY(), player.getZ(), snap.yRot, snap.xRot);
			player.setYHeadRot(snap.yRot);
			return true;
		}
		player.absSnapTo(snap.x, snap.y, snap.z, snap.yRot, snap.xRot);
		player.setYHeadRot(snap.yRot);
		player.setSprinting(snap.sprinting);
		player.setShiftKeyDown(snap.crouching);
		player.setOnGround(snap.onGround);
		player.setDeltaMovement(snap.vx, snap.vy, snap.vz);
		if (snap.flying || snap.onGround || snap.vy >= -0.08) {
			player.resetFallDistance();
		}
		return true;
	}

	public static PreloadMotionState captureClientMotionState(
		final LocalPlayer player,
		final String dimensionId,
		final @Nullable PlaceholderMovement movement,
		final @Nullable PlaceholderControls controls,
		final boolean movementAllowed
	) {
		double x = movement != null ? movement.currentX() : player.getX();
		double y = movement != null ? movement.currentY() : player.getY();
		double z = movement != null ? movement.currentZ() : player.getZ();
		double oldX = movement != null ? movement.oldX() : player.xo;
		double oldY = movement != null ? movement.oldY() : player.yo;
		double oldZ = movement != null ? movement.oldZ() : player.zo;
		Vec3 delta = player.getDeltaMovement();
		double vx = movement != null ? movement.velocityX() : delta.x;
		double vy = movement != null ? movement.velocityY() : delta.y;
		double vz = movement != null ? movement.velocityZ() : delta.z;
		boolean sprinting = controls != null ? controls.sprinting() : player.isSprinting();
		boolean flying = controls != null ? controls.flying() : player.getAbilities().flying;
		boolean onGround = movement != null ? movement.onGround() : player.onGround();
		return new PreloadMotionState(
			dimensionId,
			x, y, z,
			oldX, oldY, oldZ,
			vx, vy, vz,
			player.getYRot(), player.getXRot(),
			0.0F, 0.0F,
			player.xBob, player.yBob, player.xBobO, player.yBobO,
			sprinting,
			player.isCrouching(),
			onGround,
			player.getAbilities().mayfly,
			flying,
			movementAllowed
		);
	}

	public static void applyClientMotionState(
		final LocalPlayer player,
		final PreloadMotionState state,
		final boolean keepPosition,
		final boolean applyAbilities
	) {
		if (!state.isFinite()) return;
		if (keepPosition && state.movementAllowed) {
			player.setPos(state.x, state.y, state.z);
			player.xo = state.oldX;
			player.yo = state.oldY;
			player.zo = state.oldZ;
			player.xOld = state.oldX;
			player.yOld = state.oldY;
			player.zOld = state.oldZ;
			player.setDeltaMovement(state.vx, state.vy, state.vz);
			player.setOnGround(state.onGround);
		}
		if (applyAbilities) {
			player.getAbilities().mayfly = state.mayFly;
			player.getAbilities().flying = state.mayFly && state.flying;
		}
		player.setYRot(state.yRot);
		player.setXRot(state.xRot);
		player.yRotO = state.yRot;
		player.xRotO = state.xRot;
		player.yHeadRot = state.yRot;
		player.yHeadRotO = state.yRot;
		player.yBodyRot = state.yRot;
		player.yBodyRotO = state.yRot;
		player.xBob = state.xBob;
		player.yBob = state.yBob;
		player.xBobO = state.xBobO;
		player.yBobO = state.yBobO;
		player.setSprinting(state.sprinting);
		player.setShiftKeyDown(state.crouching);
		((LocalPlayerAccessor) player).nls$setCrouching(state.crouching);
		player.setPose(state.crouching && !player.getAbilities().flying ? Pose.CROUCHING : Pose.STANDING);
		if (player.input != null) {
			player.input.tick();
		}
	}

	public static void applyClientLook(
		final LocalPlayer player,
		final float yRot,
		final float xRot,
		final float xBob,
		final float yBob,
		final float xBobO,
		final float yBobO
	) {
		if (!Float.isFinite(yRot) || !Float.isFinite(xRot)) return;
		player.setYRot(yRot);
		player.setXRot(xRot);
		player.yRotO = yRot;
		player.xRotO = xRot;
		player.yHeadRot = yRot;
		player.yHeadRotO = yRot;
		player.yBodyRot = yRot;
		player.yBodyRotO = yRot;
		player.xBob = xBob;
		player.yBob = yBob;
		player.xBobO = xBobO;
		player.yBobO = yBobO;
	}

	public static void applyClientPosition(final LocalPlayer player, final double x, final double y, final double z) {
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
		player.setPos(x, y, z);
		player.xo = x;
		player.yo = y;
		player.zo = z;
		player.xOld = x;
		player.yOld = y;
		player.zOld = z;
	}

	public static void ensureSprintingModifierAfterAttributes(final LocalPlayer player) {
		if (player.isSprinting()) {
			player.setSprinting(true);
		}
	}
}
