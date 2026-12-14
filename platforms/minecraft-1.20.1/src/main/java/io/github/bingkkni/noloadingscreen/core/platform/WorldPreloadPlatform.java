package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.serialization.Dynamic;
import io.github.bingkkni.noloadingscreen.core.AnvilRegionReader;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderControls;
import io.github.bingkkni.noloadingscreen.core.PlaceholderMovement;
import io.github.bingkkni.noloadingscreen.core.PreloadMotionState;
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
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.WorldData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** 1.18.2–1.20.1 只读存档解析、Anvil 区块解码、挂载与运动交接。 */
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
		CompoundTag heightmaps,
		int minLightSection,
		@Nullable DataLayer[] skyLight,
		@Nullable DataLayer[] blockLight,
		List<BlockEntitySeed> blockEntities,
		@Nullable ClientboundLevelChunkWithLightPacket prebuiltPacket
	) {}

	private WorldPreloadPlatform() {}

	public static int currentDataVersion() {
		return WorldPreloadBridge.currentDataVersion();
	}

	public static String dimensionId(final ResourceKey<Level> dimension) {
		return dimension.location().toString();
	}

	public static String dimensionId(final Level level) {
		return level.dimension().location().toString();
	}

	public static String dimensionId(final LocalPlayer player) {
		return dimensionId(LevelAccess.entityLevel(player));
	}

	public static String dimensionId(final ServerPlayer player) {
		return dimensionId(LevelAccess.entityLevel(player));
	}

	public static int renderDistance(final Minecraft client) {
		return client != null && client.options != null ? WorldPreloadBridge.renderDistance(client) : WorldPreload.MAX_PRELOAD_RADIUS;
	}

	public static int simulationDistance(final Minecraft client) {
		return client != null && client.options != null ? WorldPreloadBridge.simulationDistance(client) : WorldPreload.MAX_PRELOAD_RADIUS;
	}

	public static WorldData worldDataOf(final WorldStem stem) {
		return stem.worldData();
	}

	public static boolean isIntegratedServer(final MinecraftServer server) {
		return server instanceof IntegratedServer;
	}

	public static @Nullable SpawnTarget newWorldSpawn(final MinecraftServer server, final ServerLevel level) {
		BlockPos pos = level.getSharedSpawnPos();
		float yaw = level.getSharedSpawnAngle();
		if (pos == null) return null;
		return new SpawnTarget(level.dimension(), dimensionId(level), new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5),
			yaw, 0.0F, server.getWorldData().getGameType(), false, false, false, null, null);
	}

	public static WorldEnvironment newWorldEnvironment(final ServerLevel level) {
		return new WorldEnvironment(level.getDayTime(), true, level.getRainLevel(1.0F), level.getThunderLevel(1.0F));
	}

	public static @Nullable DecodedChunk snapshotGeneratedChunk(final ServerLevel level, final int x, final int z) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
		if (chunk == null) return null;
		return new DecodedChunk(x, z, null, null, 0, null, null, List.of(),
			WorldPreloadBridge.chunkPacket(level, chunk));
	}

	public static boolean isSingleplayerOwner(final MinecraftServer server, final ServerPlayer player) {
		return server instanceof IntegratedServer integrated && integrated.isSingleplayerOwner(player.getGameProfile());
	}

	public static boolean isSingleplayerOwner(final ServerPlayer player) {
		return isSingleplayerOwner(LevelAccess.entityLevel(player).getServer(), player);
	}

	public static void applyCreationSpawnAnchor(
		final ServerPlayer player, final double x, final double y, final double z
	) {
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
		player.absMoveTo(x, y, z, player.getYRot(), player.getXRot());
		player.resetFallDistance();
	}

	// 只读解析旧档玩家位置、维度、能力与区域目录
	public static @Nullable SpawnTarget readSpawnTarget(
		final LevelStorageSource.@Nullable LevelStorageAccess access,
		final @Nullable Dynamic<?> providedLevelDataTag,
		final @Nullable Minecraft minecraft
	) {
		if (access == null) return null;
		Dynamic<?> levelDataTag = providedLevelDataTag != null ? providedLevelDataTag : readLevelDataDynamic(access);
		if (levelDataTag == null) return null;

		int expectedVersion = currentDataVersion();
		int dataVersion = levelDataTag.get("DataVersion").asInt(-1);
		if (dataVersion != expectedVersion) {
			NoLoadingScreen.LOGGER.debug("[preload] skipping world with DataVersion {} (expected {})", dataVersion, expectedVersion);
			return null;
		}

		CompoundTag playerTag = readPlayerTag(access, levelDataTag, minecraft);
		if (playerTag == null) return null;

		ListTag posList = playerTag.getList("Pos", Tag.TAG_DOUBLE);
		if (posList.size() < 3) return null;
		double x = posList.getDouble(0);
		double y = posList.getDouble(1);
		double z = posList.getDouble(2);
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return null;

		ListTag rotList = playerTag.getList("Rotation", Tag.TAG_FLOAT);
		float yRot = rotList.size() >= 1 ? rotList.getFloat(0) : 0.0F;
		float xRot = rotList.size() >= 2 ? rotList.getFloat(1) : 0.0F;
		if (!Float.isFinite(yRot)) yRot = 0.0F;
		if (!Float.isFinite(xRot)) xRot = 0.0F;

		String dimRaw = playerTag.contains("Dimension", Tag.TAG_STRING)
			? playerTag.getString("Dimension")
			: "minecraft:overworld";
		ResourceLocation dimId = ResourceLocation.tryParse(dimRaw);
		if (dimId == null) return null;
		ResourceKey<Level> dimension = WorldPreloadBridge.dimensionKey(dimId);

		int gameTypeId = playerTag.contains("playerGameType", Tag.TAG_ANY_NUMERIC)
			? playerTag.getInt("playerGameType")
			: GameType.SURVIVAL.getId();
		GameType gameType = GameType.byId(gameTypeId);
		CompoundTag abilities = playerTag.contains("abilities", Tag.TAG_COMPOUND)
			? playerTag.getCompound("abilities")
			: new CompoundTag();
		// 严格按存档 NBT 的 mayfly/flying 判断飞行权限，不按创造模式反推
		boolean mayFly = abilities.contains("mayfly")
			? abilities.getBoolean("mayfly")
			: gameType == GameType.SPECTATOR;
		boolean flying = mayFly && (abilities.contains("flying")
			? abilities.getBoolean("flying")
			: gameType == GameType.SPECTATOR);
		float health = playerTag.contains("Health", Tag.TAG_ANY_NUMERIC) ? playerTag.getFloat("Health") : 20.0F;
		boolean movementAllowed = !playerTag.contains("RootVehicle")
			&& !playerTag.contains("SleepingX")
			&& health > 0.0F;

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

	private static @Nullable Dynamic<?> readLevelDataDynamic(final LevelStorageSource.LevelStorageAccess access) {
		Path levelDat = access.getLevelPath(LevelResource.LEVEL_DATA_FILE);
		if (!Files.isRegularFile(levelDat)) return null;
		try {
			CompoundTag root = NbtIo.readCompressed(levelDat.toFile());
			if (root.contains("Data", Tag.TAG_COMPOUND)) {
				return new Dynamic<>(NbtOps.INSTANCE, root.getCompound("Data"));
			}
		} catch (IOException | RuntimeException e) {
			NoLoadingScreen.LOGGER.debug("[preload] failed to read level.dat {}", levelDat.getFileName(), e);
		}
		return null;
	}

	private static @Nullable CompoundTag readPlayerTag(
		final LevelStorageSource.LevelStorageAccess access,
		final Dynamic<?> levelDataTag,
		final @Nullable Minecraft minecraft
	) {
		for (Path candidate : WorldPreloadBridge.playerDataCandidates(access, levelDataTag, minecraft)) {
			if (!Files.isRegularFile(candidate)) continue;
			try {
				return NbtIo.readCompressed(candidate.toFile());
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
		return WorldPreloadBridge.resolveDimensionType(registries, dimension);
	}

	public static RegistryAccess.Frozen registriesOf(final WorldStem stem) {
		return WorldPreloadBridge.registriesOf(stem);
	}

	public static @Nullable WorldStemSettings extractWorldStemSettings(
		final @Nullable WorldStem stem,
		final ResourceKey<Level> dimension
	) {
		return stem == null ? null : WorldPreloadBridge.extractWorldStemSettings(stem, dimension);
	}

	public static void seedConnectionClock(
		final ClientPacketListener listener,
		final RegistryAccess registries,
		final @Nullable WorldEnvironment env,
		final long gameTime
	) {
		// 1.18.2–1.20.1 经由 ClientLevelData 直接同步昼夜时间。
	}

	// 读取 level.dat 昼夜时间与天气状态
	public static WorldEnvironment readEnvironment(
		final LevelStorageSource.LevelStorageAccess access,
		final RegistryAccess registries
	) {
		long overworldTicks = NOON_TICKS;
		boolean hasClock = false;
		float rainLevel = 0.0F;
		float thunderLevel = 0.0F;
		Path levelDat = access.getLevelPath(LevelResource.LEVEL_DATA_FILE);
		if (!Files.isRegularFile(levelDat)) {
			return WorldEnvironment.DEFAULT;
		}
		try {
			CompoundTag root = NbtIo.readCompressed(levelDat.toFile());
			CompoundTag data = root.getCompound("Data");
			if (data.contains("DayTime", Tag.TAG_ANY_NUMERIC)) {
				overworldTicks = data.getLong("DayTime");
				hasClock = true;
			} else if (data.contains("Time", Tag.TAG_ANY_NUMERIC)) {
				overworldTicks = data.getLong("Time");
				hasClock = true;
			}
			rainLevel = data.getBoolean("raining") ? 1.0F : 0.0F;
			thunderLevel = data.getBoolean("thundering") ? 1.0F : 0.0F;
		} catch (IOException | RuntimeException ignored) {
			// level.dat 不可读时回退默认正午晴天
		}
		return new WorldEnvironment(overworldTicks, hasClock, rainLevel, thunderLevel);
	}

	public static Object createDecoderContext(final WorldStemSettings settings) {
		return WorldPreloadBridge.createDecoderContext(settings.registries());
	}

	// 后台解压并解码 Anvil 区块 NBT，预构造带光照区块包
	public static @Nullable DecodedChunk decodeChunk(
		final int chunkX,
		final int chunkZ,
		final AnvilRegionReader.RawChunk raw,
		final WorldStemSettings settings,
		final Object decoderContext,
		final int expectedDataVersion
	) {
		RegionFileVersion version = RegionFileVersion.fromId(raw.compressionId);
		if (version == null) return null;

		CompoundTag chunkTag;
		try (InputStream wrapped = version.wrap(new ByteArrayInputStream(raw.compressedBytes));
			DataInputStream input = new DataInputStream(wrapped)) {
			chunkTag = NbtIo.read(input);
		} catch (IOException | RuntimeException e) {
			NoLoadingScreen.LOGGER.debug("[preload] failed to decompress chunk {},{}", chunkX, chunkZ, e);
			return null;
		}

		if (chunkTag.getInt("DataVersion") != expectedDataVersion) {
			return null;
		}
		if (chunkTag.getInt("xPos") != chunkX || chunkTag.getInt("zPos") != chunkZ) {
			return null;
		}
		String statusName = chunkTag.getString("Status");
		if (statusName.isEmpty() || !ChunkStatus.byName(statusName).isOrAfter(ChunkStatus.FULL)) {
			return null;
		}
		if (!chunkTag.getBoolean("isLightOn")) {
			return null;
		}

		DimensionType dimensionType = settings.dimensionType().value();
		LevelHeightAccessor heightAccessor = LevelHeightAccessor.create(dimensionType.minY(), dimensionType.height());
		int sectionCount = heightAccessor.getSectionsCount();
		int minSectionY = heightAccessor.getMinSection();
		int minLightSection = minSectionY - 1;
		int lightSectionCount = sectionCount + 2;

		LevelChunkSection[] sections = new LevelChunkSection[sectionCount];
		DataLayer[] skyLight = new DataLayer[lightSectionCount];
		DataLayer[] blockLight = new DataLayer[lightSectionCount];

		ListTag sectionList = chunkTag.getList("sections", Tag.TAG_COMPOUND);
		for (int i = 0; i < sectionList.size(); i++) {
			CompoundTag sectionTag = sectionList.getCompound(i);
			int sectionY = sectionTag.getByte("Y");
			int sectionIndex = sectionY - minSectionY;
			if (sectionIndex >= 0 && sectionIndex < sectionCount && sectionTag.contains("block_states", Tag.TAG_COMPOUND)) {
				LevelChunkSection decodedSection = WorldPreloadBridge.decodeSection(decoderContext, sectionY, sectionTag);
				if (decodedSection != null) {
					sections[sectionIndex] = decodedSection;
				}
			}
			int lightIndex = sectionY - minLightSection;
			if (lightIndex >= 0 && lightIndex < lightSectionCount) {
				if (sectionTag.contains("SkyLight", Tag.TAG_BYTE_ARRAY)) {
					byte[] skyBytes = sectionTag.getByteArray("SkyLight");
					if (skyBytes.length == 2048) {
						skyLight[lightIndex] = new DataLayer(skyBytes);
					}
				}
				if (sectionTag.contains("BlockLight", Tag.TAG_BYTE_ARRAY)) {
					byte[] blockBytes = sectionTag.getByteArray("BlockLight");
					if (blockBytes.length == 2048) {
						blockLight[lightIndex] = new DataLayer(blockBytes);
					}
				}
			}
		}

		byte[] sectionBytes;
		ByteBuf rawBuf = Unpooled.buffer();
		try {
			FriendlyByteBuf buf = new FriendlyByteBuf(rawBuf);
			for (int i = 0; i < sectionCount; i++) {
				LevelChunkSection section = sections[i];
				if (section == null) {
					section = WorldPreloadBridge.emptySection(decoderContext, minSectionY + i);
				}
				section.write(buf);
			}
			sectionBytes = new byte[rawBuf.readableBytes()];
			rawBuf.readBytes(sectionBytes);
		} finally {
			// 释放区块段编码临时 ByteBuf
			rawBuf.release();
		}

		CompoundTag heightmapsTag = new CompoundTag();
		if (chunkTag.contains("Heightmaps", Tag.TAG_COMPOUND)) {
			CompoundTag sourceHeightmaps = chunkTag.getCompound("Heightmaps");
			for (Heightmap.Types type : Heightmap.Types.values()) {
				if (type.sendToClient() && sourceHeightmaps.contains(type.getSerializationKey(), Tag.TAG_LONG_ARRAY)) {
					heightmapsTag.putLongArray(type.getSerializationKey(), sourceHeightmaps.getLongArray(type.getSerializationKey()));
				}
			}
		}

		List<BlockEntitySeed> blockEntities = extractSafeBlockEntities(
			chunkX, chunkZ, heightAccessor, chunkTag.getList("block_entities", Tag.TAG_COMPOUND)
		);

		DecodedChunk decoded = new DecodedChunk(
			chunkX,
			chunkZ,
			sectionBytes,
			heightmapsTag,
			minLightSection,
			skyLight,
			blockLight,
			blockEntities,
			null
		);
		ClientboundLevelChunkWithLightPacket packet = buildChunkPacket(
			settings.registries(), dimensionType.hasSkyLight(), decoded, true
		);
		return new DecodedChunk(
			chunkX,
			chunkZ,
			sectionBytes,
			heightmapsTag,
			minLightSection,
			skyLight,
			blockLight,
			blockEntities,
			packet
		);
	}

	// 仅保留原版命名空间且坐标合法的方块实体用于占位预览
	private static List<BlockEntitySeed> extractSafeBlockEntities(
		final int chunkX,
		final int chunkZ,
		final LevelHeightAccessor heightAccessor,
		final ListTag tags
	) {
		if (tags.isEmpty()) return List.of();
		List<BlockEntitySeed> seeds = new ArrayList<>();
		for (int i = 0; i < tags.size(); i++) {
			CompoundTag tag = tags.getCompound(i);
			String idStr = tag.getString("id");
			if (idStr.isEmpty()) continue;
			ResourceLocation id = ResourceLocation.tryParse(idStr);
			if (id == null || !"minecraft".equals(id.getNamespace())) continue;
			Optional<BlockEntityType<?>> type = WorldPreloadBridge.lookupBlockEntityType(id);
			if (type.isEmpty()) continue;
			int x = tag.getInt("x");
			int y = tag.getInt("y");
			int z = tag.getInt("z");
			if ((x >> 4) != chunkX || (z >> 4) != chunkZ || heightAccessor.isOutsideBuildHeight(y)) continue;
			seeds.add(new BlockEntitySeed(new BlockPos(x, y, z), type.get(), tag.copy()));
		}
		return seeds;
	}

	// 将解码后的区块与光照数据序列化为原版区块同步包
	public static ClientboundLevelChunkWithLightPacket buildChunkPacket(
		final RegistryAccess registries,
		final boolean hasSkyLight,
		final DecodedChunk chunk,
		final boolean includeBlockEntities
	) {
		ByteBuf raw = Unpooled.buffer();
		try {
			FriendlyByteBuf buf = new FriendlyByteBuf(raw);
			buf.writeInt(chunk.chunkX());
			buf.writeInt(chunk.chunkZ());
			buf.writeNbt(chunk.heightmaps());
			buf.writeVarInt(chunk.sectionBytes().length);
			buf.writeBytes(chunk.sectionBytes());

			List<BlockEntitySeed> entities = includeBlockEntities ? chunk.blockEntities() : List.of();
			buf.writeVarInt(entities.size());
			for (BlockEntitySeed seed : entities) {
				int packedXZ = ((seed.pos().getX() & 15) << 4) | (seed.pos().getZ() & 15);
				buf.writeByte(packedXZ);
				buf.writeShort(seed.pos().getY());
				WorldPreloadBridge.writeBlockEntityType(buf, seed.type());
				buf.writeNbt(seed.tag());
			}

			DataLayer[] sky = chunk.skyLight();
			DataLayer[] block = chunk.blockLight();
			int lightCount = sky != null ? sky.length : (block != null ? block.length : 0);
			BitSet skyYMask = new BitSet(lightCount);
			BitSet blockYMask = new BitSet(lightCount);
			BitSet emptySkyYMask = new BitSet(lightCount);
			BitSet emptyBlockYMask = new BitSet(lightCount);
			List<byte[]> skyUpdates = new ArrayList<>(hasSkyLight ? lightCount : 0);
			List<byte[]> blockUpdates = new ArrayList<>(lightCount);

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

			WorldPreloadBridge.writeLightHeader(buf);
			buf.writeBitSet(skyYMask);
			buf.writeBitSet(blockYMask);
			buf.writeBitSet(emptySkyYMask);
			buf.writeBitSet(emptyBlockYMask);
			buf.writeCollection(skyUpdates, FriendlyByteBuf::writeByteArray);
			buf.writeCollection(blockUpdates, FriendlyByteBuf::writeByteArray);

			return new ClientboundLevelChunkWithLightPacket(buf);
		} finally {
			// 释放组包临时 ByteBuf
			raw.release();
		}
	}

	// 将预载区块以非权威注入方式挂载到客户端世界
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
			listener.handleLevelChunkWithLight(packet);
		} finally {
			// 结束注入标记，恢复服务端权威区块追踪
			WorldPreload.endPacketInjection();
		}
		return level.getChunkSource().hasChunk(chunk.chunkX(), chunk.chunkZ());
	}

	public static void flushLightUpdates(final ClientLevel level) {
		((RetainedLightQueue) level).nls$flushLightQueue();
		WorldPreloadBridge.runLightUpdates(level);
	}

	public static boolean isUnverifiedSeed(final ChunkPos pos, final WorldPreload.SeedChecker checker) {
		return checker.contains(pos.x, pos.z);
	}

	// 校验预载世界与登录包维度、高度、种子等元数据是否一致
	public static boolean matchesLoginMetadata(
		final ClientLevel candidate,
		final WorldStemSettings settings,
		final Object packetObj
	) {
		if (!(packetObj instanceof ClientboundLoginPacket packet)) return false;
		DimensionType incomingType = WorldPreloadBridge.incomingDimensionType(candidate, packet);
		if (incomingType == null) return false;
		boolean matches = candidate.dimension().equals(packet.dimension())
			&& candidate.dimensionType().minY() == incomingType.minY()
			&& candidate.dimensionType().height() == incomingType.height()
			&& candidate.dimensionType().hasSkyLight() == incomingType.hasSkyLight()
			&& candidate.isDebug() == packet.isDebug()
			&& settings.isFlat() == packet.isFlat()
			&& settings.hardcore() == packet.hardcore()
			&& settings.biomeZoomSeed() == packet.seed();
		if (!matches) {
			NoLoadingScreen.LOGGER.info(
				"[preload] login metadata diverged (dim={} minY={} height={} sky={} debug={} flat={} hardcore={} seed={}); rebuilding",
				candidate.dimension().equals(packet.dimension()),
				candidate.dimensionType().minY() == incomingType.minY(),
				candidate.dimensionType().height() == incomingType.height(),
				candidate.dimensionType().hasSkyLight() == incomingType.hasSkyLight(),
				candidate.isDebug() == packet.isDebug(),
				settings.isFlat() == packet.isFlat(),
				settings.hardcore() == packet.hardcore(),
				settings.biomeZoomSeed() == packet.seed()
			);
		}
		return matches;
	}

	// 集成服务端交接时将占位期安全位移与视角同步到真实玩家
	public static boolean applyServerMotionSync(
		final ServerPlayer player,
		final PreloadMotionState snap,
		final double maxHorizontalDistance
	) {
		Level level = LevelAccess.entityLevel(player);
		if (!snap.isFinite()
			|| !dimensionId(level).equals(snap.dimensionId)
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
			|| !level.getWorldBorder().isWithinBounds(snap.x, snap.z)) {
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
			player.resetFallDistance();
		}
		return true;
	}

	// 捕获占位玩家当前位置、速度、视角与姿势快照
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
		boolean onGround = movement != null ? movement.onGround() : LevelAccess.isOnGround(player);
		return new PreloadMotionState(
			dimensionId,
			x, y, z,
			oldX, oldY, oldZ,
			vx, vy, vz,
			player.getYRot(), player.getXRot(),
			player.bob, player.oBob,
			player.xBob, player.yBob, player.xBobO, player.yBobO,
			sprinting,
			player.isCrouching(),
			onGround,
			player.getAbilities().mayfly,
			flying,
			movementAllowed
		);
	}

	// 将占位运动快照回填至晋升或交接后的真实 LocalPlayer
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
		player.bob = state.bob;
		player.oBob = state.oBob;
		player.xBob = state.xBob;
		player.yBob = state.yBob;
		player.xBobO = state.xBobO;
		player.yBobO = state.yBobO;
		player.setSprinting(state.sprinting);
		player.setShiftKeyDown(state.crouching);
		((LocalPlayerAccessor) player).nls$setCrouching(state.crouching);
		player.setPose(state.crouching && !player.getAbilities().flying ? Pose.CROUCHING : Pose.STANDING);
		if (player.input != null) {
			WorldPreloadBridge.tickPlayerInput(player);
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
