package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.AnvilRegionReader;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderControls;
import io.github.bingkkni.noloadingscreen.core.PlaceholderMovement;
import io.github.bingkkni.noloadingscreen.core.PreloadMotionState;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.core.mixin.ClientPlayerEntityAccessor;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;
import javax.annotation.Nullable;
import net.minecraft.util.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.network.play.ClientPlayNetHandler;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Pose;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.nbt.CompoundNBT;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.ListNBT;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.SChunkDataPacket;
import net.minecraft.network.play.server.SJoinGamePacket;
import net.minecraft.network.play.server.SUpdateLightPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.tileentity.TileEntityType;
import net.minecraft.util.RegistryKey;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.vector.Vector3d;
import net.minecraft.util.registry.DynamicRegistries;
import net.minecraft.util.registry.Registry;
import net.minecraft.world.Dimension;
import net.minecraft.world.DimensionType;
import net.minecraft.world.GameType;
import net.minecraft.world.server.ServerWorld;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeContainer;
import net.minecraft.world.biome.BiomeManager;
import net.minecraft.world.biome.Biomes;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.gen.Heightmap;
import net.minecraft.world.gen.settings.DimensionGeneratorSettings;
import net.minecraft.world.storage.IServerConfiguration;
import net.minecraft.world.storage.SaveFormat;
import net.minecraftforge.common.util.Constants;
import org.objectweb.asm.Opcodes;

/** Read-only save inspection, Anvil region decoding, chunk mounting, and motion handoff (1.16.5). */
public final class WorldPreloadPlatform {
	private static final long NOON_TICKS = 6000L;
	private static final int SECTION_COUNT = 16;
	private static final int LIGHT_SECTION_COUNT = 18;
	private static final int BIOME_ARRAY_LENGTH = 1024;

	public static final class SpawnTarget {
		private final RegistryKey<World> dimension;
		private final String dimensionId;
		private final Vector3d pos;
		private final float yRot;
		private final float xRot;
		private final GameType gameType;
		private final boolean mayFly;
		private final boolean flying;
		private final boolean movementAllowed;
		private final Path regionDir;
		private final SaveFormat.LevelSave access;

		public SpawnTarget(
			final RegistryKey<World> dimension,
			final String dimensionId,
			final Vector3d pos,
			final float yRot,
			final float xRot,
			final GameType gameType,
			final boolean mayFly,
			final boolean flying,
			final boolean movementAllowed,
			final Path regionDir,
			final SaveFormat.LevelSave access
		) {
			this.dimension = dimension;
			this.dimensionId = dimensionId;
			this.pos = pos;
			this.yRot = yRot;
			this.xRot = xRot;
			this.gameType = gameType;
			this.mayFly = mayFly;
			this.flying = flying;
			this.movementAllowed = movementAllowed;
			this.regionDir = regionDir;
			this.access = access;
		}

		public RegistryKey<World> dimension() { return this.dimension; }
		public String dimensionId() { return this.dimensionId; }
		public Vector3d pos() { return this.pos; }
		public float yRot() { return this.yRot; }
		public float xRot() { return this.xRot; }
		public GameType gameType() { return this.gameType; }
		public boolean mayFly() { return this.mayFly; }
		public boolean flying() { return this.flying; }
		public boolean movementAllowed() { return this.movementAllowed; }
		public Path regionDir() { return this.regionDir; }
		public SaveFormat.LevelSave access() { return this.access; }
		public int chunkX() { return MathHelper.floor(this.pos.x) >> 4; }
		public int chunkZ() { return MathHelper.floor(this.pos.z) >> 4; }
	}

	public static final class WorldEnvironment {
		public static final WorldEnvironment DEFAULT = new WorldEnvironment(NOON_TICKS, false, 0.0F, 0.0F);
		private final long overworldTicks;
		private final boolean hasClock;
		private final float rainLevel;
		private final float thunderLevel;

		public WorldEnvironment(
			final long overworldTicks,
			final boolean hasClock,
			final float rainLevel,
			final float thunderLevel
		) {
			this.overworldTicks = overworldTicks;
			this.hasClock = hasClock;
			this.rainLevel = rainLevel;
			this.thunderLevel = thunderLevel;
		}

		public long overworldTicks() { return this.overworldTicks; }
		public boolean hasClock() { return this.hasClock; }
		public float rainLevel() { return this.rainLevel; }
		public float thunderLevel() { return this.thunderLevel; }
	}

	public static final class WorldStemSettings {
		private final DynamicRegistries.Impl registries;
		private final DimensionType dimensionType;
		private final boolean hardcore;
		private final boolean isFlat;
		private final boolean isDebug;
		private final long biomeZoomSeed;

		public WorldStemSettings(
			final DynamicRegistries.Impl registries,
			final DimensionType dimensionType,
			final boolean hardcore,
			final boolean isFlat,
			final boolean isDebug,
			final long biomeZoomSeed
		) {
			this.registries = registries;
			this.dimensionType = dimensionType;
			this.hardcore = hardcore;
			this.isFlat = isFlat;
			this.isDebug = isDebug;
			this.biomeZoomSeed = biomeZoomSeed;
		}

		public DynamicRegistries.Impl registries() { return this.registries; }
		public DimensionType dimensionType() { return this.dimensionType; }
		public boolean hardcore() { return this.hardcore; }
		public boolean isFlat() { return this.isFlat; }
		public boolean isDebug() { return this.isDebug; }
		public long biomeZoomSeed() { return this.biomeZoomSeed; }
	}

	public static final class DecodedChunk {
		private final int chunkX;
		private final int chunkZ;
		private final int availableMask;
		private final int[] biomes;
		private final CompoundNBT heightmaps;
		private final byte[] sectionBytes;
		private final byte[][] skyLight;
		private final byte[][] blockLight;
		private final List<CompoundNBT> blockEntities;
		@Nullable private final SChunkDataPacket prebuiltChunkPacket;
		@Nullable private final SUpdateLightPacket prebuiltLightPacket;

		public DecodedChunk(
			final int chunkX,
			final int chunkZ,
			final int availableMask,
			final int[] biomes,
			final CompoundNBT heightmaps,
			final byte[] sectionBytes,
			final byte[][] skyLight,
			final byte[][] blockLight,
			final List<CompoundNBT> blockEntities,
			@Nullable final SChunkDataPacket prebuiltChunkPacket,
			@Nullable final SUpdateLightPacket prebuiltLightPacket
		) {
			this.chunkX = chunkX;
			this.chunkZ = chunkZ;
			this.availableMask = availableMask;
			this.biomes = biomes;
			this.heightmaps = heightmaps;
			this.sectionBytes = sectionBytes;
			this.skyLight = skyLight;
			this.blockLight = blockLight;
			this.blockEntities = blockEntities;
			this.prebuiltChunkPacket = prebuiltChunkPacket;
			this.prebuiltLightPacket = prebuiltLightPacket;
		}

		public int chunkX() { return this.chunkX; }
		public int chunkZ() { return this.chunkZ; }
		@Nullable public SChunkDataPacket prebuiltChunkPacket() { return this.prebuiltChunkPacket; }
		@Nullable public SUpdateLightPacket prebuiltLightPacket() { return this.prebuiltLightPacket; }
	}

	private static final class DecoderContext {
		final Registry<Biome> biomeRegistry;
		final int defaultBiomeId;

		DecoderContext(final DynamicRegistries.Impl registries) {
			this.biomeRegistry = registries.registryOrThrow(Registry.BIOME_REGISTRY);
			Biome plains = this.biomeRegistry.get(Biomes.PLAINS);
			this.defaultBiomeId = plains != null ? this.biomeRegistry.getId(plains) : 0;
		}
	}

	private WorldPreloadPlatform() {}

	public static int currentDataVersion() {
		return SharedConstants.getCurrentVersion().getWorldVersion();
	}

	public static String dimensionId(final RegistryKey<World> dimension) {
		return dimension.location().toString();
	}

	public static String dimensionId(final World level) {
		return level.dimension().location().toString();
	}

	public static String dimensionId(final ClientPlayerEntity player) {
		return dimensionId(player.level);
	}

	public static int renderDistance(@Nullable final Minecraft client) {
		return client != null && client.options != null ? client.options.renderDistance : WorldPreload.MAX_PRELOAD_RADIUS;
	}

	public static boolean isIntegratedServer(final MinecraftServer server) {
		return server instanceof IntegratedServer;
	}

	public static @Nullable SpawnTarget newWorldSpawn(final MinecraftServer server, final ServerWorld level) {
		BlockPos pos = level.getSharedSpawnPos();
		float yaw = level.getSharedSpawnAngle();
		float pitch = 0.0F;
		if (pos == null) return null;
		return new SpawnTarget(level.dimension(), dimensionId(level), new Vector3d(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5),
			yaw, pitch, server.getWorldData().getGameType(), false, false, false, null, null);
	}

	public static WorldEnvironment newWorldEnvironment(final ServerWorld level) {
		return new WorldEnvironment(level.getDayTime(), true, level.getRainLevel(1.0F), level.getThunderLevel(1.0F));
	}

	public static @Nullable DecodedChunk snapshotGeneratedChunk(final ServerWorld level, final int x, final int z) {
		Chunk chunk = level.getChunkSource().getChunkNow(x, z);
		if (chunk == null) return null;
		return new DecodedChunk(x, z, 0, null, null, null, null, null, Collections.emptyList(),
			new SChunkDataPacket(chunk, 0xFFFF), new SUpdateLightPacket(chunk.getPos(), level.getChunkSource().getLightEngine(), true));
	}

	public static boolean isSingleplayerOwner(final MinecraftServer server, final ServerPlayerEntity player) {
		if (!(server instanceof IntegratedServer)) return false;
		return ((IntegratedServer) server).isSingleplayerOwner(player.getGameProfile());
	}

	public static boolean isSingleplayerOwner(final ServerPlayerEntity player) {
		return isSingleplayerOwner(player.getLevel().getServer(), player);
	}

	public static void applyCreationSpawnAnchor(
		final ServerPlayerEntity player, final double x, final double y, final double z
	) {
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
		player.absMoveTo(x, y, z, player.yRot, player.xRot);
		player.fallDistance = 0.0F;
	}

	@Nullable
	public static SpawnTarget readSpawnTarget(
		@Nullable final SaveFormat.LevelSave access,
		@Nullable final Minecraft minecraft
	) {
		if (access == null) return null;
		Path levelDat = access.getLevelPath(new net.minecraft.world.storage.FolderName("level.dat"));
		if (!Files.isRegularFile(levelDat)) return null;
		CompoundNBT root;
		try {
			root = CompressedStreamTools.readCompressed(levelDat.toFile());
		} catch (IOException | RuntimeException e) {
			NoLoadingScreen.LOGGER.debug("[preload] failed to read level.dat", e);
			return null;
		}
		CompoundNBT data = root.getCompound("Data");
		int expectedVersion = currentDataVersion();
		int dataVersion = data.contains("DataVersion", Constants.NBT.TAG_ANY_NUMERIC) ? data.getInt("DataVersion") : -1;
		if (dataVersion != expectedVersion) {
			NoLoadingScreen.LOGGER.debug("[preload] skipping world with DataVersion {} (expected {})", Integer.valueOf(dataVersion), Integer.valueOf(expectedVersion));
			return null;
		}

		CompoundNBT playerTag = readPlayerTag(access, data, minecraft);
		if (playerTag == null) return null;

		ListNBT posList = playerTag.getList("Pos", Constants.NBT.TAG_DOUBLE);
		if (posList.size() < 3) return null;
		double x = posList.getDouble(0);
		double y = posList.getDouble(1);
		double z = posList.getDouble(2);
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return null;

		ListNBT rotList = playerTag.getList("Rotation", Constants.NBT.TAG_FLOAT);
		float yRot = rotList.size() >= 1 ? rotList.getFloat(0) : 0.0F;
		float xRot = rotList.size() >= 2 ? rotList.getFloat(1) : 0.0F;
		if (!Float.isFinite(yRot)) yRot = 0.0F;
		if (!Float.isFinite(xRot)) xRot = 0.0F;

		String dimRaw = playerTag.contains("Dimension", Constants.NBT.TAG_STRING)
			? playerTag.getString("Dimension")
			: "minecraft:overworld";
		ResourceLocation dimId = ResourceLocation.tryParse(dimRaw);
		if (dimId == null) return null;
		RegistryKey<World> dimension = RegistryKey.create(Registry.DIMENSION_REGISTRY, dimId);

		int gameTypeId = playerTag.contains("playerGameType", Constants.NBT.TAG_ANY_NUMERIC)
			? playerTag.getInt("playerGameType")
			: GameType.SURVIVAL.getId();
		GameType gameType = GameType.byId(gameTypeId);
		CompoundNBT abilities = playerTag.contains("abilities", Constants.NBT.TAG_COMPOUND)
			? playerTag.getCompound("abilities")
			: new CompoundNBT();
		// Respect world NBT flight permissions rather than inferring flight from Creative mode.
		boolean mayFly = abilities.contains("mayfly")
			? abilities.getBoolean("mayfly")
			: gameType == GameType.SPECTATOR;
		boolean flying = mayFly && (abilities.contains("flying")
			? abilities.getBoolean("flying")
			: gameType == GameType.SPECTATOR);
		float health = playerTag.contains("Health", Constants.NBT.TAG_ANY_NUMERIC) ? playerTag.getFloat("Health") : 20.0F;
		boolean movementAllowed = !playerTag.contains("RootVehicle")
			&& !playerTag.contains("SleepingX")
			&& health > 0.0F;

		Path dimDir = access.getDimensionPath(dimension).toPath();
		Path regionDir = dimDir.resolve("region");
		if (!Files.isDirectory(regionDir)) return null;

		return new SpawnTarget(
			dimension,
			dimId.toString(),
			new Vector3d(x, y, z),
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

	@Nullable
	private static CompoundNBT readPlayerTag(
		final SaveFormat.LevelSave access,
		final CompoundNBT levelData,
		@Nullable final Minecraft minecraft
	) {
		UUID profileUuid = minecraft != null
			&& minecraft.getUser() != null
			&& minecraft.getUser().getGameProfile() != null
			? minecraft.getUser().getGameProfile().getId()
			: null;
		if (profileUuid != null) {
			Path playerFile = access.getLevelPath(new net.minecraft.world.storage.FolderName("playerdata"))
				.resolve(profileUuid + ".dat");
			if (Files.isRegularFile(playerFile)) {
				try {
					return CompressedStreamTools.readCompressed(playerFile.toFile());
				} catch (IOException | RuntimeException e) {
					NoLoadingScreen.LOGGER.debug("[preload] failed to read player data {}", playerFile.getFileName(), e);
				}
			}
		}
		if (levelData.contains("Player", Constants.NBT.TAG_COMPOUND)) {
			return levelData.getCompound("Player");
		}
		return null;
	}

	@Nullable
	public static DimensionType resolveDimensionType(
		final DynamicRegistries.Impl registries,
		final RegistryKey<World> dimension
	) {
		Registry<DimensionType> types = registries.registryOrThrow(Registry.DIMENSION_TYPE_REGISTRY);
		if (World.OVERWORLD.equals(dimension)) {
			return types.get(DimensionType.OVERWORLD_LOCATION);
		} else if (World.NETHER.equals(dimension)) {
			return types.get(DimensionType.NETHER_LOCATION);
		} else if (World.END.equals(dimension)) {
			return types.get(DimensionType.END_LOCATION);
		}
		return null;
	}

	@Nullable
	public static WorldStemSettings extractWorldStemSettings(
		@Nullable final DynamicRegistries.Impl registries,
		@Nullable final IServerConfiguration worldData,
		final RegistryKey<World> dimension
	) {
		if (registries == null || worldData == null) return null;
		DimensionGeneratorSettings gen = worldData.worldGenSettings();
		DimensionType dimType = null;
		RegistryKey<Dimension> stemKey = RegistryKey.create(Registry.LEVEL_STEM_REGISTRY, dimension.location());
		Dimension stemEntry = gen.dimensions().get(stemKey);
		if (stemEntry != null) {
			dimType = stemEntry.type();
		}
		if (dimType == null) {
			dimType = resolveDimensionType(registries, dimension);
		}
		if (dimType == null) return null;

		long biomeZoomSeed = BiomeManager.obfuscateSeed(gen.seed());
		return new WorldStemSettings(
			registries,
			dimType,
			worldData.isHardcore(),
			gen.isFlatWorld(),
			gen.isDebug(),
			biomeZoomSeed
		);
	}

	public static WorldEnvironment readEnvironment(final SaveFormat.LevelSave access) {
		long overworldTicks = NOON_TICKS;
		boolean hasClock = false;
		float rainLevel = 0.0F;
		float thunderLevel = 0.0F;
		Path levelDat = access.getLevelPath(new net.minecraft.world.storage.FolderName("level.dat"));
		if (!Files.isRegularFile(levelDat)) {
			return WorldEnvironment.DEFAULT;
		}
		try {
			CompoundNBT root = CompressedStreamTools.readCompressed(levelDat.toFile());
			CompoundNBT data = root.getCompound("Data");
			if (data.contains("DayTime", Constants.NBT.TAG_ANY_NUMERIC)) {
				overworldTicks = data.getLong("DayTime");
				hasClock = true;
			} else if (data.contains("Time", Constants.NBT.TAG_ANY_NUMERIC)) {
				overworldTicks = data.getLong("Time");
				hasClock = true;
			}
			rainLevel = data.getBoolean("raining") ? 1.0F : 0.0F;
			thunderLevel = data.getBoolean("thundering") ? 1.0F : 0.0F;
		} catch (IOException | RuntimeException ignored) {
			// Default noon clear sky remains safe when level.dat is unreadable.
		}
		return new WorldEnvironment(overworldTicks, hasClock, rainLevel, thunderLevel);
	}

	public static Object createDecoderContext(final WorldStemSettings settings) {
		return new DecoderContext(settings.registries());
	}

	@Nullable
	public static DecodedChunk decodeChunk(
		final int chunkX,
		final int chunkZ,
		final AnvilRegionReader.RawChunk raw,
		final WorldStemSettings settings,
		final Object decoderContext,
		final int expectedDataVersion
	) {
		CompoundNBT chunkTag;
		try (InputStream wrapped = decompressStream(raw.compressionId, raw.compressedBytes);
			DataInputStream input = wrapped != null ? new DataInputStream(wrapped) : null) {
			if (input == null) return null;
			chunkTag = CompressedStreamTools.read(input);
		} catch (IOException | RuntimeException e) {
			NoLoadingScreen.LOGGER.debug("[preload] failed to decompress chunk {},{}", Integer.valueOf(chunkX), Integer.valueOf(chunkZ), e);
			return null;
		}

		if (chunkTag.getInt("DataVersion") != expectedDataVersion) {
			return null;
		}
		CompoundNBT levelTag = chunkTag.getCompound("Level");
		if (levelTag.getInt("xPos") != chunkX || levelTag.getInt("zPos") != chunkZ) {
			return null;
		}
		String statusName = levelTag.getString("Status");
		if (statusName.isEmpty() || !ChunkStatus.byName(statusName).isOrAfter(ChunkStatus.FULL)) {
			return null;
		}
		if (!levelTag.getBoolean("isLightOn")) {
			return null;
		}

		DecoderContext context = (DecoderContext) decoderContext;
		int[] biomes = sanitizeBiomes(levelTag.getIntArray("Biomes"), context);

		ChunkSection[] sections = new ChunkSection[SECTION_COUNT];
		byte[][] skyLight = new byte[LIGHT_SECTION_COUNT][];
		byte[][] blockLight = new byte[LIGHT_SECTION_COUNT][];
		int availableMask = 0;

		ListNBT sectionList = levelTag.getList("Sections", Constants.NBT.TAG_COMPOUND);
		for (int i = 0; i < sectionList.size(); i++) {
			CompoundNBT sectionTag = sectionList.getCompound(i);
			int sectionY = sectionTag.getByte("Y");
			if (sectionY >= 0 && sectionY < SECTION_COUNT && sectionTag.contains("Palette", Constants.NBT.TAG_LIST)) {
				ChunkSection section = new ChunkSection(sectionY << 4);
				section.getStates().read(
					sectionTag.getList("Palette", Constants.NBT.TAG_COMPOUND),
					sectionTag.getLongArray("BlockStates")
				);
				section.recalcBlockCounts();
				if (!ChunkSection.isEmpty(section)) {
					sections[sectionY] = section;
					availableMask |= (1 << sectionY);
				}
			}
			int lightIndex = sectionY + 1;
			if (lightIndex >= 0 && lightIndex < LIGHT_SECTION_COUNT) {
				if (sectionTag.contains("SkyLight", Constants.NBT.TAG_BYTE_ARRAY)) {
					byte[] skyBytes = sectionTag.getByteArray("SkyLight");
					if (skyBytes.length == 2048) skyLight[lightIndex] = skyBytes;
				}
				if (sectionTag.contains("BlockLight", Constants.NBT.TAG_BYTE_ARRAY)) {
					byte[] blockBytes = sectionTag.getByteArray("BlockLight");
					if (blockBytes.length == 2048) blockLight[lightIndex] = blockBytes;
				}
			}
		}

		byte[] sectionBytes;
		ByteBuf rawBuf = Unpooled.buffer();
		try {
			PacketBuffer buf = new PacketBuffer(rawBuf);
			for (int y = 0; y < SECTION_COUNT; y++) {
				if ((availableMask & (1 << y)) != 0 && sections[y] != null) {
					sections[y].write(buf);
				}
			}
			sectionBytes = new byte[rawBuf.readableBytes()];
			rawBuf.readBytes(sectionBytes);
		} finally {
			rawBuf.release();
		}

		CompoundNBT heightmapsTag = new CompoundNBT();
		if (levelTag.contains("Heightmaps", Constants.NBT.TAG_COMPOUND)) {
			CompoundNBT sourceHeightmaps = levelTag.getCompound("Heightmaps");
			for (Heightmap.Type type : Heightmap.Type.values()) {
				if (type.sendToClient() && sourceHeightmaps.contains(type.getSerializationKey(), Constants.NBT.TAG_LONG_ARRAY)) {
					heightmapsTag.putLongArray(type.getSerializationKey(), sourceHeightmaps.getLongArray(type.getSerializationKey()));
				}
			}
		}

		List<CompoundNBT> blockEntities = extractSafeBlockEntities(
			chunkX, chunkZ, levelTag.getList("TileEntities", Constants.NBT.TAG_COMPOUND)
		);

		SChunkDataPacket chunkPacket = buildChunkPacket(chunkX, chunkZ, availableMask, biomes, heightmapsTag, sectionBytes, blockEntities, true);
		SUpdateLightPacket lightPacket = buildLightPacket(chunkX, chunkZ, settings.dimensionType().hasSkyLight(), skyLight, blockLight);

		return new DecodedChunk(
			chunkX,
			chunkZ,
			availableMask,
			biomes,
			heightmapsTag,
			sectionBytes,
			skyLight,
			blockLight,
			blockEntities,
			chunkPacket,
			lightPacket
		);
	}

	@Nullable
	private static InputStream decompressStream(final int compressionId, final byte[] bytes) throws IOException {
		ByteArrayInputStream bais = new ByteArrayInputStream(bytes);
		if (compressionId == 1) return new GZIPInputStream(bais);
		if (compressionId == 2) return new InflaterInputStream(bais);
		if (compressionId == 3) return bais;
		return null;
	}

	private static int[] sanitizeBiomes(final int[] source, final DecoderContext context) {
		int[] result = new int[BIOME_ARRAY_LENGTH];
		if (source.length == BIOME_ARRAY_LENGTH) {
			for (int i = 0; i < BIOME_ARRAY_LENGTH; i++) {
				result[i] = context.biomeRegistry.byId(source[i]) != null ? source[i] : context.defaultBiomeId;
			}
		} else {
			for (int i = 0; i < BIOME_ARRAY_LENGTH; i++) {
				result[i] = context.defaultBiomeId;
			}
		}
		return result;
	}

	private static List<CompoundNBT> extractSafeBlockEntities(
		final int chunkX,
		final int chunkZ,
		final ListNBT tags
	) {
		List<CompoundNBT> result = new ArrayList<CompoundNBT>();
		for (int i = 0; i < tags.size(); i++) {
			CompoundNBT tag = tags.getCompound(i);
			String idStr = tag.getString("id");
			if (idStr.isEmpty()) continue;
			ResourceLocation id = ResourceLocation.tryParse(idStr);
			if (id == null || !"minecraft".equals(id.getNamespace())) continue;
			if (!Registry.BLOCK_ENTITY_TYPE.getOptional(id).isPresent()) continue;
			int x = tag.getInt("x");
			int y = tag.getInt("y");
			int z = tag.getInt("z");
			if ((x >> 4) != chunkX || (z >> 4) != chunkZ || y < 0 || y >= 256) continue;
			result.add(tag.copy());
		}
		return result;
	}

	private static SChunkDataPacket buildChunkPacket(
		final int chunkX,
		final int chunkZ,
		final int availableMask,
		final int[] biomes,
		final CompoundNBT heightmaps,
		final byte[] sectionBytes,
		final List<CompoundNBT> blockEntities,
		final boolean includeBlockEntities
	) {
		ByteBuf raw = Unpooled.buffer();
		try {
			PacketBuffer buf = new PacketBuffer(raw);
			buf.writeInt(chunkX);
			buf.writeInt(chunkZ);
			buf.writeBoolean(true);
			buf.writeVarInt(availableMask);
			buf.writeNbt(heightmaps);
			buf.writeVarIntArray(biomes);
			buf.writeVarInt(sectionBytes.length);
			buf.writeBytes(sectionBytes);
			if (includeBlockEntities) {
				buf.writeVarInt(blockEntities.size());
				for (CompoundNBT tag : blockEntities) {
					buf.writeNbt(tag);
				}
			} else {
				buf.writeVarInt(0);
			}
			SChunkDataPacket packet = new SChunkDataPacket();
			packet.read(buf);
			return packet;
		} catch (IOException e) {
			throw new IllegalStateException("Failed to build SChunkDataPacket", e);
		} finally {
			raw.release();
		}
	}

	private static SUpdateLightPacket buildLightPacket(
		final int chunkX,
		final int chunkZ,
		final boolean hasSkyLight,
		final byte[][] sky,
		final byte[][] block
	) {
		ByteBuf raw = Unpooled.buffer();
		try {
			PacketBuffer buf = new PacketBuffer(raw);
			buf.writeVarInt(chunkX);
			buf.writeVarInt(chunkZ);
			buf.writeBoolean(true);

			int skyMask = 0;
			int blockMask = 0;
			int emptySkyMask = 0;
			int emptyBlockMask = 0;
			List<byte[]> skyUpdates = new ArrayList<byte[]>(LIGHT_SECTION_COUNT);
			List<byte[]> blockUpdates = new ArrayList<byte[]>(LIGHT_SECTION_COUNT);

			int highestSkyIndex = -1;
			if (hasSkyLight) {
				for (int i = LIGHT_SECTION_COUNT - 1; i >= 0; i--) {
					if (sky[i] != null && !isAllZero(sky[i])) {
						highestSkyIndex = i;
						break;
					}
				}
			}

			for (int i = 0; i < LIGHT_SECTION_COUNT; i++) {
				if (hasSkyLight) {
					byte[] skyLayer = sky[i];
					if (skyLayer != null && !isAllZero(skyLayer)) {
						skyMask |= (1 << i);
						skyUpdates.add(skyLayer);
					} else if (skyLayer != null) {
						emptySkyMask |= (1 << i);
					}
				}
				byte[] blockLayer = block[i];
				if (blockLayer != null && !isAllZero(blockLayer)) {
					blockMask |= (1 << i);
					blockUpdates.add(blockLayer);
				} else if (blockLayer != null) {
					emptyBlockMask |= (1 << i);
				}
			}

			buf.writeVarInt(skyMask);
			buf.writeVarInt(blockMask);
			buf.writeVarInt(emptySkyMask);
			buf.writeVarInt(emptyBlockMask);
			for (byte[] bytes : skyUpdates) {
				buf.writeByteArray(bytes);
			}
			for (byte[] bytes : blockUpdates) {
				buf.writeByteArray(bytes);
			}

			SUpdateLightPacket packet = new SUpdateLightPacket();
			packet.read(buf);
			return packet;
		} catch (IOException e) {
			throw new IllegalStateException("Failed to build SUpdateLightPacket", e);
		} finally {
			raw.release();
		}
	}

	private static boolean isAllZero(final byte[] bytes) {
		for (int i = 0; i < bytes.length; i++) {
			if (bytes[i] != 0) return false;
		}
		return true;
	}

	public static boolean mountChunk(
		@Nullable final ClientPlayNetHandler listener,
		final ClientWorld level,
		final DecodedChunk chunk,
		final boolean includeBlockEntities
	) {
		if (listener == null) return false;
		SChunkDataPacket chunkPacket = includeBlockEntities && chunk.prebuiltChunkPacket() != null
			? chunk.prebuiltChunkPacket()
			: buildChunkPacket(chunk.chunkX, chunk.chunkZ, chunk.availableMask, chunk.biomes, chunk.heightmaps, chunk.sectionBytes, chunk.blockEntities, includeBlockEntities);
		SUpdateLightPacket lightPacket = chunk.prebuiltLightPacket() != null
			? chunk.prebuiltLightPacket()
			: buildLightPacket(chunk.chunkX, chunk.chunkZ, level.dimensionType().hasSkyLight(), chunk.skyLight, chunk.blockLight);
		WorldPreload.beginPacketInjection();
		try {
			listener.handleLevelChunk(chunkPacket);
			listener.handleLightUpdatePacked(lightPacket);
		} finally {
			WorldPreload.endPacketInjection();
		}
		return level.getChunkSource().hasChunk(chunk.chunkX, chunk.chunkZ);
	}

	public static void flushLightUpdates(final ClientWorld level) {
		((io.github.bingkkni.noloadingscreen.core.RetainedLightQueue) level).nls$flushLightQueue();
		level.getChunkSource().getLightEngine().runUpdates(Integer.MAX_VALUE, true, true);
	}

	public static boolean matchesLoginMetadata(
		final ClientWorld candidate,
		final WorldStemSettings settings,
		final Object packetObj
	) {
		if (!(packetObj instanceof SJoinGamePacket)) return false;
		SJoinGamePacket packet = (SJoinGamePacket) packetObj;
		DimensionType incomingType = packet.getDimensionType();
		boolean matches = candidate.dimension().equals(packet.getDimension())
			&& candidate.dimensionType().hasSkyLight() == incomingType.hasSkyLight()
			&& candidate.isDebug() == packet.isDebug()
			&& settings.isFlat() == packet.isFlat()
			&& settings.hardcore() == packet.isHardcore()
			&& settings.biomeZoomSeed() == packet.getSeed();
		if (!matches) {
			NoLoadingScreen.LOGGER.info(
				"[preload] login metadata diverged (dim={} sky={} debug={} flat={} hardcore={} seed={}); rebuilding",
				Boolean.valueOf(candidate.dimension().equals(packet.getDimension())),
				Boolean.valueOf(candidate.dimensionType().hasSkyLight() == incomingType.hasSkyLight()),
				Boolean.valueOf(candidate.isDebug() == packet.isDebug()),
				Boolean.valueOf(settings.isFlat() == packet.isFlat()),
				Boolean.valueOf(settings.hardcore() == packet.isHardcore()),
				Boolean.valueOf(settings.biomeZoomSeed() == packet.getSeed())
			);
		}
		return matches;
	}

	public static boolean applyServerMotionSync(
		final ServerPlayerEntity player,
		final PreloadMotionState snap,
		final double maxHorizontalDistance
	) {
		if (!snap.isFinite()
			|| !dimensionId(player.getLevel()).equals(snap.dimensionId)
			|| player.isSleeping()
			|| player.isDeadOrDying()
			|| player.isPassenger()) {
			return false;
		}
		if (!snap.movementAllowed) {
			player.absMoveTo(player.getX(), player.getY(), player.getZ(), snap.yRot, snap.xRot);
			player.setYHeadRot(snap.yRot);
			return true;
		}
		double dx = snap.x - player.getX();
		double dz = snap.z - player.getZ();
		if (dx * dx + dz * dz > maxHorizontalDistance * maxHorizontalDistance
			|| !player.getLevel().getWorldBorder().isWithinBounds(new BlockPos(snap.x, snap.y, snap.z))) {
			player.absMoveTo(player.getX(), player.getY(), player.getZ(), snap.yRot, snap.xRot);
			player.setYHeadRot(snap.yRot);
			return true;
		}
		player.absMoveTo(snap.x, snap.y, snap.z, snap.yRot, snap.xRot);
		player.setYHeadRot(snap.yRot);
		player.setSprinting(snap.sprinting);
		player.setShiftKeyDown(snap.crouching);
		player.setOnGround(snap.onGround);
		player.setDeltaMovement(snap.vx, snap.vy, snap.vz);
		if (snap.flying || snap.onGround || snap.vy >= -0.08) {
			player.fallDistance = 0.0F;
		}
		return true;
	}

	public static PreloadMotionState captureClientMotionState(
		final ClientPlayerEntity player,
		final String dimensionId,
		@Nullable final PlaceholderMovement movement,
		@Nullable final PlaceholderControls controls,
		final boolean movementAllowed
	) {
		double x = movement != null ? movement.currentX() : player.getX();
		double y = movement != null ? movement.currentY() : player.getY();
		double z = movement != null ? movement.currentZ() : player.getZ();
		double oldX = movement != null ? movement.oldX() : player.xo;
		double oldY = movement != null ? movement.oldY() : player.yo;
		double oldZ = movement != null ? movement.oldZ() : player.zo;
		Vector3d delta = player.getDeltaMovement();
		double vx = movement != null ? movement.velocityX() : delta.x;
		double vy = movement != null ? movement.velocityY() : delta.y;
		double vz = movement != null ? movement.velocityZ() : delta.z;
		boolean sprinting = controls != null ? controls.sprinting() : player.isSprinting();
		boolean flying = controls != null ? controls.flying() : player.abilities.flying;
		boolean onGround = movement != null ? movement.onGround() : player.isOnGround();
		return new PreloadMotionState(
			dimensionId,
			x, y, z,
			oldX, oldY, oldZ,
			vx, vy, vz,
			player.yRot, player.xRot,
			player.bob, player.oBob,
			player.xBob, player.yBob, player.xBobO, player.yBobO,
			sprinting,
			player.isCrouching(),
			onGround,
			player.abilities.mayfly,
			flying,
			movementAllowed
		);
	}

	public static void applyClientMotionState(
		final ClientPlayerEntity player,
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
			player.abilities.mayfly = state.mayFly;
			player.abilities.flying = state.mayFly && state.flying;
		}
		player.yRot = state.yRot;
		player.xRot = state.xRot;
		player.yRotO = state.yRot;
		player.xRotO = state.xRot;
		player.yHeadRot = state.yRot;
		player.yHeadRotO = state.yRot;
		player.yBodyRot = state.yRot;
		player.yBodyRotO = state.yRot;
		player.bob = state.bob;
		player.oBob = state.oBob;
		player.xBob = state.xBob;
		player.yBob = state.yBob;
		player.xBobO = state.xBobO;
		player.yBobO = state.yBobO;
		player.setSprinting(state.sprinting);
		player.setShiftKeyDown(state.crouching);
		((ClientPlayerEntityAccessor) player).nls$setCrouching(state.crouching);
		player.setPose(state.crouching && !player.abilities.flying ? Pose.CROUCHING : Pose.STANDING);
		if (player.input != null) {
			player.input.tick(player.isMovingSlowly());
		}
	}

	public static void applyClientLook(
		final ClientPlayerEntity player,
		final float yRot,
		final float xRot,
		final float xBob,
		final float yBob,
		final float xBobO,
		final float yBobO
	) {
		if (!Float.isFinite(yRot) || !Float.isFinite(xRot)) return;
		player.yRot = yRot;
		player.xRot = xRot;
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

	public static void applyClientPosition(final ClientPlayerEntity player, final double x, final double y, final double z) {
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
		player.setPos(x, y, z);
		player.xo = x;
		player.yo = y;
		player.zo = z;
		player.xOld = x;
		player.yOld = y;
		player.zOld = z;
	}

	public static void ensureSprintingModifierAfterAttributes(final ClientPlayerEntity player) {
		if (player.isSprinting()) {
			player.setSprinting(true);
		}
	}
}
