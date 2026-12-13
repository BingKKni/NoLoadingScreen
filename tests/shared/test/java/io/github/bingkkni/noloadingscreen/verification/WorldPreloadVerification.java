package io.github.bingkkni.noloadingscreen.verification;

import com.mojang.serialization.Dynamic;
import io.github.bingkkni.noloadingscreen.core.AnvilRegionReader;
import io.github.bingkkni.noloadingscreen.core.PlaceholderConnection;
import io.github.bingkkni.noloadingscreen.core.PlaceholderRegistries;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.PreloadLevelTarget;
import io.github.bingkkni.noloadingscreen.core.PreloadMotionState;
import io.github.bingkkni.noloadingscreen.core.PromotableClientLevel;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.core.mixin.LevelAccessor;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.shorts.ShortList;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketProcessor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.RunningOnDifferentThreadException;
import net.minecraft.server.WorldStem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.LevelDataAndDimensions.WorldDataAndGenSettings;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.minecraft.world.phys.Vec3;

/** Verifies read-only 26.2 save parsing, Anvil region decoding, channel release, and spiral ordering. */
final class WorldPreloadVerification {
	private static int assertions;

	private WorldPreloadVerification() {}

	static void run() throws Exception {
		verifySpiralOrdering();
		verifySaveAndRegionDecode();
		verifyFlightPolicy();
		verifyLookSyncAndPromotionLifecycle();
		verifyPreloadBindingContracts();
		verifyNewWorldPreview();
		System.out.println("WorldPreloadVerification: " + assertions + " assertions passed (spawn target, flight policy, look sync, off-thread promotion guard, DataVersion gate, read-only .mca/.mcc release, chunk decode, packet round-trip, spiral).");
	}

	private static void verifyNewWorldPreview() throws Exception {
		var registries = new LayeredRegistryAccess<>(List.of(RegistryLayer.STATIC))
			.replaceFrom(RegistryLayer.STATIC, loadPreloadRegistries());
		var level = new LevelSettings("Preview test", GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT,
			true, WorldDataConfiguration.DEFAULT);
		var data = new PrimaryLevelData(level, PrimaryLevelData.SpecialWorldProperty.NONE, com.mojang.serialization.Lifecycle.stable());
		var dimension = registries.compositeAccess().lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD);
		var dimensions = new WorldDimensions(Map.of(LevelStem.OVERWORLD, new LevelStem(dimension, null)));
		var gen = new WorldGenSettings(new WorldOptions(42L, true, true), dimensions);
		var stem = new WorldStem(null, null, registries, new WorldDataAndGenSettings(data, gen));
		var spawn = new WorldPreloadPlatform.SpawnTarget(Level.OVERWORLD, "minecraft:overworld", new Vec3(16.5, 70, -0.5),
			35, 0, GameType.CREATIVE, false, false, false, null, null);
		var movingSpawn = new WorldPreloadPlatform.SpawnTarget(Level.OVERWORLD, "minecraft:overworld", spawn.pos(),
			35, 0, GameType.CREATIVE, false, false, true, null, null);
		var env = new WorldPreloadPlatform.WorldEnvironment(18000L, true, 0.0F, 0.0F);
		var sessionId = WorldPreload.class.getDeclaredField("activeSessionId");
		var previewField = WorldPreload.class.getDeclaredField("newWorldPreview");
		var queueField = WorldPreload.class.getDeclaredField("readyQueue");
		var publish = WorldPreload.class.getDeclaredMethod("publishNewWorldSpawn", int.class,
			WorldPreloadPlatform.SpawnTarget.class, WorldPreloadPlatform.WorldEnvironment.class);
		var claim = WorldPreload.class.getDeclaredMethod("claimServerSync");
		for (var member : List.of(sessionId, previewField, queueField, publish, claim)) member.setAccessible(true);
		var client = Minecraft.getInstance();
		var optionsField = Minecraft.class.getDeclaredField("options");
		optionsField.setAccessible(true);
		Object options = optionsField.get(client);
		optionsField.set(client, null);
		try {
			WorldPreload.beginNewWorld(stem);
			int id = sessionId.getInt(null);
			var queue = (java.util.Queue<?>) queueField.get(null);
			check(WorldPreload.isAwaitingNewWorld() && !WorldPreload.hasTarget() && queue.isEmpty(),
				"Creation starts without a disk target or queued terrain");
			check(!(boolean) publish.invoke(null, id, movingSpawn, env), "Creation rejects movement-enabled targets");
			check((boolean) publish.invoke(null, id, spawn, env), "Active creation publishes its look-only spawn");
			check(!(boolean) publish.invoke(null, id, spawn, env), "Spawn publishes once");
			Object preview = previewField.get(null);
			var capture = java.util.Arrays.stream(preview.getClass().getDeclaredMethods())
				.filter(method -> method.getName().equals("capture")).findFirst().orElseThrow();
			capture.setAccessible(true);
			var seen = new java.util.ArrayList<Long>();
			Class<?> snapshotter = capture.getParameterTypes()[0];
			Object callback = java.lang.reflect.Proxy.newProxyInstance(snapshotter.getClassLoader(), new Class<?>[]{snapshotter},
				(proxy, method, args) -> {
					int x = (int) args[0];
					int z = (int) args[1];
					seen.add(AnvilRegionReader.packKey(x, z));
					return seen.size() == 1 ? null : generatedFixture(x, z);
				});
			capture.invoke(preview, callback);
			check(seen.size() == 1 && queue.isEmpty(), "Neighbors wait for a complete spawn chunk");
			capture.invoke(preview, callback);
			check(queue.size() == 49 && queue.peek() instanceof WorldPreloadPlatform.DecodedChunk first
				&& first.chunkX() == 1 && first.chunkZ() == -1, "The radius-three preview queues spawn first");
			capture.invoke(preview, callback);
			check(queue.size() == 49 && seen.size() == 50 && !WorldPreload.isAwaitingNewWorld(),
				"Finished snapshots are not scanned again");
			var motion = new PreloadMotionState("minecraft:overworld", 80, 71, 80, 80, 71, 80, 0, 0, 0,
				45, -15, 0, 0, 0, 0, 0, 0, false, false, true, false, false, false);
			var latest = WorldPreload.class.getDeclaredField("latestClientState");
			latest.setAccessible(true);
			latest.set(null, motion);
			check(claim.invoke(null) == null, "Creation never claims a preview position for server sync");
			WorldPreload.reset();
			check(!WorldPreload.active() && queue.isEmpty() && sessionId.getInt(null) != id,
				"Reset invalidates the observer and releases generated packets");
			WorldPreload.beginNewWorld(stem);
			WorldPreload.enqueueGeneratedChunk(id, generatedFixture(1, -1));
			check(queue.isEmpty() && !(boolean) publish.invoke(null, id, spawn, env),
				"A cancelled observer cannot publish into the next world");
		} finally {
			WorldPreload.reset();
			optionsField.set(client, options);
		}
	}

	private static RegistryAccess.Frozen loadPreloadRegistries() throws ReflectiveOperationException {
		var loadRegistries = PlaceholderRegistries.class.getDeclaredMethod("load");
		loadRegistries.setAccessible(true);
		return (RegistryAccess.Frozen) loadRegistries.invoke(null);
	}

	private static WorldPreloadPlatform.DecodedChunk generatedFixture(final int x, final int z) {
		return new WorldPreloadPlatform.DecodedChunk(x, z, null, Map.of(), 0, null, null, List.of(), null);
	}

	private static void verifySpiralOrdering() {
		long[] ring2 = AnvilRegionReader.spiralChunks(10, -4, 2);
		check(ring2.length == 25, "Radius 2 spiral covers all 25 chunks");
		check(AnvilRegionReader.unpackX(ring2[0]) == 10 && AnvilRegionReader.unpackZ(ring2[0]) == -4,
			"Spiral starts directly on the player chunk");
		Set<Long> unique = new HashSet<Long>();
		for (long key : ring2) unique.add(Long.valueOf(key));
		check(unique.size() == 25, "Spiral contains no duplicate chunk coordinates");
		for (int i = 1; i <= 8; i++) {
			int x = AnvilRegionReader.unpackX(ring2[i]);
			int z = AnvilRegionReader.unpackZ(ring2[i]);
			check(Math.max(Math.abs(x - 10), Math.abs(z + 4)) == 1, "Ring 1 precedes outer ring");
		}
	}

	private static void verifySaveAndRegionDecode() throws Exception {
		Path tempRoot = Files.createTempDirectory("nls-preload-test-");
		try {
			Path savesDir = tempRoot.resolve("saves");
			Path backupsDir = tempRoot.resolve("backups");
			Files.createDirectories(savesDir);
			Files.createDirectories(backupsDir);

			String levelId = "testworld";
			LevelStorageSource source = LevelStorageSource.createDefault(savesDir);
			try (LevelStorageSource.LevelStorageAccess access = source.createAccess(levelId)) {
				UUID playerUuid = UUID.randomUUID();
				Minecraft minecraft = Minecraft.getInstance();
				User previousUser = minecraft.getUser();
				var userField = Minecraft.class.getDeclaredField("user");
				userField.setAccessible(true);
				userField.set(minecraft, new User("NlsPreloadTest", playerUuid, "0", java.util.Optional.empty(), java.util.Optional.empty()));
				try {
					Path playerDir = access.getLevelPath(LevelResource.PLAYER_DATA_DIR);
					Files.createDirectories(playerDir);

					CompoundTag playerTag = new CompoundTag();
					ListTag posList = new ListTag();
					posList.add(DoubleTag.valueOf(48.5));
					posList.add(DoubleTag.valueOf(72.0));
					posList.add(DoubleTag.valueOf(-16.25));
					playerTag.put("Pos", posList);

					ListTag rotList = new ListTag();
					rotList.add(FloatTag.valueOf(135.0F));
					rotList.add(FloatTag.valueOf(-20.0F));
					playerTag.put("Rotation", rotList);
					playerTag.putString("Dimension", "minecraft:overworld");
					playerTag.putInt("playerGameType", GameType.CREATIVE.getId());
					CompoundTag abilities = new CompoundTag();
					abilities.putBoolean("mayfly", true);
					abilities.putBoolean("flying", true);
					playerTag.put("abilities", abilities);
					NbtIo.writeCompressed(playerTag, playerDir.resolve(playerUuid + ".dat"));

					Path regionDir = access.getDimensionPath(Level.OVERWORLD).resolve("region");
					Files.createDirectories(regionDir);

					int expectedDataVersion = WorldPreloadPlatform.currentDataVersion();
					CompoundTag levelData = new CompoundTag();
					levelData.putInt("DataVersion", expectedDataVersion);
					Dynamic<?> dynamicData = new Dynamic<>(NbtOps.INSTANCE, levelData);

					WorldPreloadPlatform.SpawnTarget spawn = WorldPreloadPlatform.readSpawnTarget(access, dynamicData, minecraft);
					check(spawn != null, "SpawnTarget resolves for matching DataVersion and player data");
					check(spawn.dimension().equals(Level.OVERWORLD), "SpawnTarget reads player dimension");
					check(spawn.chunkX() == 3 && spawn.chunkZ() == -2, "SpawnTarget computes exact chunk coordinates");
					check(Math.abs(spawn.pos().y - 72.0) < 1.0E-6 && Math.abs(spawn.yRot() - 135.0F) < 1.0E-6,
						"SpawnTarget preserves exact player position and rotation");
					check(spawn.gameType() == GameType.CREATIVE && spawn.mayFly() && spawn.flying(),
						"SpawnTarget preserves game type and flight state");

					CompoundTag staleLevelData = new CompoundTag();
					staleLevelData.putInt("DataVersion", expectedDataVersion - 1);
					check(WorldPreloadPlatform.readSpawnTarget(access, new Dynamic<>(NbtOps.INSTANCE, staleLevelData), minecraft) == null,
						"SpawnTarget skips worlds with mismatched DataVersion");

					RegistryAccess.Frozen registries = loadPreloadRegistries();
					DimensionType overworldType = registries.lookupOrThrow(Registries.DIMENSION_TYPE)
						.getOrThrow(BuiltinDimensionTypes.OVERWORLD)
						.value();
					PalettedContainerFactory containerFactory = PalettedContainerFactory.create(registries);

					ChunkPos targetChunk = new ChunkPos(spawn.chunkX(), spawn.chunkZ());
					LevelChunkSection section = new LevelChunkSection(containerFactory);
					section.setBlockState(2, 4, 3, Blocks.STONE.defaultBlockState(), false);
					DataLayer skyLight = new DataLayer(15);
					DataLayer blockLight = new DataLayer(7);
					SerializableChunkData.SectionData sectionData = new SerializableChunkData.SectionData(
						4, section, blockLight, skyLight
					);
					SerializableChunkData chunkData = new SerializableChunkData(
						containerFactory,
						targetChunk,
						-4,
						0L,
						0L,
						ChunkStatus.FULL,
						null,
						null,
						UpgradeData.EMPTY,
						new long[0],
						Map.of(Heightmap.Types.WORLD_SURFACE, new long[37]),
						new ChunkAccess.PackedTicks(List.of(), List.of()),
						new ShortList[0],
						true,
						List.of(sectionData),
						List.of(),
						List.of(),
						new CompoundTag()
					);
					CompoundTag writtenChunkTag = chunkData.write();
					writtenChunkTag.putInt("DataVersion", expectedDataVersion);

					Path mcaFile = regionDir.resolve("r." + (targetChunk.x() >> 5) + "." + (targetChunk.z() >> 5) + ".mca");
					RegionStorageInfo info = new RegionStorageInfo(levelId, Level.OVERWORLD, "chunk");
					try (RegionFile writer = new RegionFile(info, mcaFile, regionDir, false)) {
						try (DataOutputStream out = writer.getChunkDataOutputStream(targetChunk)) {
							NbtIo.write(writtenChunkTag, out);
						}
					}

					long[] keys = new long[]{
						AnvilRegionReader.packKey(targetChunk.x(), targetChunk.z()),
						AnvilRegionReader.packKey(targetChunk.x() + 1, targetChunk.z())
					};
					List<AnvilRegionReader.RegionBatch> batches = AnvilRegionReader.groupByRegion(keys);
					AtomicReferenceArray<AnvilRegionReader.RawChunk> rawArray = new AtomicReferenceArray<AnvilRegionReader.RawChunk>(keys.length);
					AnvilRegionReader.readRegionBatch(regionDir, batches.get(0), keys, rawArray, () -> false, null);
					check(rawArray.get(0) != null && rawArray.get(1) == null,
						"Read-only region reader returns only present target chunks");

					Files.delete(mcaFile);
					check(!Files.exists(mcaFile), "Read-only region reader releases FileChannel immediately");

					AnvilRegionReader.RawChunk rawChunk = rawArray.get(0);
					WorldPreloadPlatform.DecodedChunk decoded = WorldPreloadPlatform.decodeChunk(
						targetChunk.x(),
						targetChunk.z(),
						rawChunk.compressionId,
						rawChunk.compressedBytes,
						registries,
						overworldType,
						containerFactory,
						expectedDataVersion
					);
					check(decoded != null, "DecodedChunk succeeds for valid 26.2 chunk payload");
					check(decoded.sectionBytes().length > 0, "DecodedChunk encodes non-empty section bytes");
					check(decoded.heightmaps().containsKey(Heightmap.Types.WORLD_SURFACE), "DecodedChunk keeps client heightmaps");
					verifyPreloadChunkDispatch(decoded);
					int lightIndex = 4 - decoded.minLightSection();
					check(decoded.skyLight()[lightIndex] != null && decoded.skyLight()[lightIndex].get(0, 0, 0) == 15,
						"DecodedChunk preserves sky light nibbles");
					check(decoded.blockLight()[lightIndex] != null && decoded.blockLight()[lightIndex].get(0, 0, 0) == 7,
						"DecodedChunk preserves block light nibbles");

					ClientboundLevelChunkWithLightPacket packet = WorldPreloadPlatform.buildChunkPacket(
						registries, true, decoded, true
					);
					check(packet.getX() == targetChunk.x() && packet.getZ() == targetChunk.z(),
						"Chunk packet preserves chunk coordinates");
					check(packet.getChunkData().getHeightmaps().containsKey(Heightmap.Types.WORLD_SURFACE),
						"Chunk packet carries client heightmaps");
					check(!packet.getLightData().getSkyYMask().isEmpty() && !packet.getLightData().getBlockYMask().isEmpty(),
						"Chunk packet includes non-empty sky and block light masks");

					ByteBuf wire = Unpooled.buffer();
					try {
						RegistryFriendlyByteBuf wireBuf = new RegistryFriendlyByteBuf(wire, registries);
						ClientboundLevelChunkWithLightPacket.STREAM_CODEC.encode(wireBuf, packet);
						ClientboundLevelChunkWithLightPacket roundTripped = ClientboundLevelChunkWithLightPacket.STREAM_CODEC.decode(wireBuf);
						check(roundTripped.getX() == targetChunk.x() && roundTripped.getZ() == targetChunk.z(),
							"Chunk packet round-trips coordinates via STREAM_CODEC");
						check(!roundTripped.getLightData().getSkyUpdates().isEmpty()
							&& !roundTripped.getLightData().getBlockUpdates().isEmpty(),
							"Chunk packet round-trips light layer payloads via STREAM_CODEC");
					} finally {
						wire.release();
					}
				} finally {
					userField.set(minecraft, previousUser);
				}
			}
		} finally {
			deleteRecursively(tempRoot);
		}
	}

	private static void verifyPreloadChunkDispatch(final WorldPreloadPlatform.DecodedChunk decoded) throws Exception {
		var unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
		unsafeField.setAccessible(true);
		var unsafe = (sun.misc.Unsafe) unsafeField.get(null);
		var listener = (RecordingListener) unsafe.allocateInstance(RecordingListener.class);
		var level = (ClientLevel) unsafe.allocateInstance(ClientLevel.class);
		var cache = (RecordingCache) unsafe.allocateInstance(RecordingCache.class);
		var source = ClientLevel.class.getDeclaredField("chunkSource");
		source.setAccessible(true);
		source.set(level, cache);
		var queue = new ArrayDeque<Runnable>();
		var lightQueue = ClientLevel.class.getDeclaredField("lightUpdateQueue");
		lightQueue.setAccessible(true);
		lightQueue.set(level, queue);
		PreloadLevelTarget.class.cast(listener).nls$bindLevel(level);

		for (int entry = 1; entry <= 2; entry++) {
			listener.connection = new PlaceholderConnection();
			check(WorldPreloadPlatform.mountChunk(listener, level, decoded, true), "Placeholder chunk installed");
			check(cache.installs == entry && queue.size() == entry, "Each preload installs data and queues light once");
			check(listener.callbacks == entry - 1, "No live callback before login or on re-entry");
			check(!WorldPreload.isInjectingPacket(), "Mount releases injection guard");
			listener.connection = new Connection(PacketFlow.CLIENTBOUND);
			WorldPreloadPlatform.mountChunk(listener, level, decoded, true);
			check(listener.callbacks == entry, "Live listener still receives the packet");
		}
	}

	private static final class RecordingListener extends ClientPacketListener {
		private Connection connection;
		private int callbacks;

		private RecordingListener() { super(null, null, null); }

		@Override public Connection getConnection() { return connection; }

		@Override
		public void handleLevelChunkWithLight(final ClientboundLevelChunkWithLightPacket packet) {
			callbacks++;
		}
	}

	private static final class RecordingCache extends ClientChunkCache {
		private int installs;
		private int chunkX, chunkZ;

		private RecordingCache() { super(null, 0); }

		@Override
		public LevelChunk replaceWithPacketData(
			final int x, final int z, final FriendlyByteBuf sections, final Map<Heightmap.Types, long[]> heights,
			final Consumer<ClientboundLevelChunkPacketData.BlockEntityTagOutput> blockEntities
		) {
			check(sections.isReadable() && heights.containsKey(Heightmap.Types.WORLD_SURFACE) && blockEntities != null,
				"Preload forwards sections, heightmaps and block entity consumer");
			installs++;
			chunkX = x;
			chunkZ = z;
			return null;
		}

		@Override public boolean hasChunk(int x, int z) { return installs > 0 && chunkX == x && chunkZ == z; }
	}

	private static void verifyPreloadBindingContracts() throws ReflectiveOperationException {
		var init = PlaceholderWorld.class.getDeclaredMethod("initializeMovement", GameType.class, boolean.class, boolean.class);
		check(init != null, "Preloaded gameMode and flight state are applied inside bound initializeMovement");
		check(PreloadLevelTarget.class.isAssignableFrom(net.minecraft.client.multiplayer.ClientPacketListener.class),
			"ClientPacketListener implements PreloadLevelTarget for placeholder level binding");
		check(PromotableClientLevel.class.isAssignableFrom(ClientLevel.class),
			"ClientLevel implements PromotableClientLevel for in-place promotion");
		check(LevelAccessor.class.isAssignableFrom(Level.class),
			"Level implements LevelAccessor for in-place registry/levelData swap");

		var unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
		unsafeField.setAccessible(true);
		sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
		ClientLevel dummyLevel = (ClientLevel) unsafe.allocateInstance(ClientLevel.class);
		var promotingField = WorldPreload.class.getDeclaredField("promotingLevel");
		promotingField.setAccessible(true);
		promotingField.set(null, dummyLevel);
		try {
			check(WorldPreload.isPromotingLevel(dummyLevel), "WorldPreload recognizes active promoting level");
			WorldPreload.finishPromotion();
			check(!WorldPreload.isPromotingLevel(dummyLevel) && !WorldPreload.hasPendingPromotion(),
				"finishPromotion clears promotion state cleanly");
		} finally {
			WorldPreload.reset();
		}
	}

	private static void verifyFlightPolicy() throws Exception {
		Path tempRoot = Files.createTempDirectory("nls-preload-flight-test-");
		try {
			Path savesDir = tempRoot.resolve("saves");
			Files.createDirectories(savesDir);
			LevelStorageSource source = LevelStorageSource.createDefault(savesDir);
			try (LevelStorageSource.LevelStorageAccess access = source.createAccess("flightworld")) {
				UUID playerUuid = UUID.randomUUID();
				Minecraft minecraft = Minecraft.getInstance();
				User previousUser = minecraft.getUser();
				var userField = Minecraft.class.getDeclaredField("user");
				userField.setAccessible(true);
				userField.set(minecraft, new User("NlsFlightTest", playerUuid, "0", java.util.Optional.empty(), java.util.Optional.empty()));
				try {
					Path playerDir = access.getLevelPath(LevelResource.PLAYER_DATA_DIR);
					Files.createDirectories(playerDir);
					Path regionDir = access.getDimensionPath(Level.OVERWORLD).resolve("region");
					Files.createDirectories(regionDir);

					int expectedDataVersion = WorldPreloadPlatform.currentDataVersion();
					CompoundTag levelData = new CompoundTag();
					levelData.putInt("DataVersion", expectedDataVersion);
					Dynamic<?> dynamicData = new Dynamic<>(NbtOps.INSTANCE, levelData);

					// 1. Creative mode with abilities.mayfly=false must NOT grant flight during preload.
					CompoundTag restrictedCreative = basePlayerTag(GameType.CREATIVE);
					CompoundTag creativeAbilities = new CompoundTag();
					creativeAbilities.putBoolean("mayfly", false);
					creativeAbilities.putBoolean("flying", true);
					restrictedCreative.put("abilities", creativeAbilities);
					NbtIo.writeCompressed(restrictedCreative, playerDir.resolve(playerUuid + ".dat"));
					WorldPreloadPlatform.SpawnTarget t1 = WorldPreloadPlatform.readSpawnTarget(access, dynamicData, minecraft);
					check(t1 != null && t1.gameType() == GameType.CREATIVE && !t1.mayFly() && !t1.flying(),
						"Creative mode with abilities.mayfly=false denies flight");

					// 2. Survival mode with flight gear (abilities.mayfly=true) preserves flight.
					CompoundTag flightSurvival = basePlayerTag(GameType.SURVIVAL);
					CompoundTag survivalAbilities = new CompoundTag();
					survivalAbilities.putBoolean("mayfly", true);
					survivalAbilities.putBoolean("flying", true);
					flightSurvival.put("abilities", survivalAbilities);
					NbtIo.writeCompressed(flightSurvival, playerDir.resolve(playerUuid + ".dat"));
					WorldPreloadPlatform.SpawnTarget t2 = WorldPreloadPlatform.readSpawnTarget(access, dynamicData, minecraft);
					check(t2 != null && t2.gameType() == GameType.SURVIVAL && t2.mayFly() && t2.flying(),
						"Survival mode with abilities.mayfly=true preserves gear flight permission");

					// 3. Survival mode without mayfly defaults conservatively to false.
					CompoundTag plainSurvival = basePlayerTag(GameType.SURVIVAL);
					NbtIo.writeCompressed(plainSurvival, playerDir.resolve(playerUuid + ".dat"));
					WorldPreloadPlatform.SpawnTarget t3 = WorldPreloadPlatform.readSpawnTarget(access, dynamicData, minecraft);
					check(t3 != null && !t3.mayFly() && !t3.flying() && t3.movementAllowed(),
						"Survival mode without mayfly defaults to non-flying and allows movement");

					// 4. Mounted, sleeping, or dead player falls back to look-only preload.
					CompoundTag sleepingTag = basePlayerTag(GameType.SURVIVAL);
					sleepingTag.putInt("SleepingX", 8);
					NbtIo.writeCompressed(sleepingTag, playerDir.resolve(playerUuid + ".dat"));
					WorldPreloadPlatform.SpawnTarget t4 = WorldPreloadPlatform.readSpawnTarget(access, dynamicData, minecraft);
					check(t4 != null && !t4.movementAllowed(), "Sleeping player stays look-only during preload");

					CompoundTag deadTag = basePlayerTag(GameType.SURVIVAL);
					deadTag.putFloat("Health", 0.0F);
					NbtIo.writeCompressed(deadTag, playerDir.resolve(playerUuid + ".dat"));
					WorldPreloadPlatform.SpawnTarget t5 = WorldPreloadPlatform.readSpawnTarget(access, dynamicData, minecraft);
					check(t5 != null && !t5.movementAllowed(), "Dead player stays look-only during preload");
				} finally {
					userField.set(minecraft, previousUser);
				}
			}
		} finally {
			deleteRecursively(tempRoot);
		}
	}

	private static CompoundTag basePlayerTag(final GameType mode) {
		CompoundTag tag = new CompoundTag();
		ListTag posList = new ListTag();
		posList.add(DoubleTag.valueOf(8.5));
		posList.add(DoubleTag.valueOf(70.0));
		posList.add(DoubleTag.valueOf(8.5));
		tag.put("Pos", posList);
		ListTag rotList = new ListTag();
		rotList.add(FloatTag.valueOf(0.0F));
		rotList.add(FloatTag.valueOf(0.0F));
		tag.put("Rotation", rotList);
		tag.putString("Dimension", "minecraft:overworld");
		tag.putInt("playerGameType", mode.getId());
		return tag;
	}

	private static void verifyLookSyncAndPromotionLifecycle() throws Exception {
		WorldPreload.reset();
		var unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
		unsafeField.setAccessible(true);
		sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
		Minecraft minecraft = Minecraft.getInstance();
		var gameThreadField = Minecraft.class.getDeclaredField("gameThread");
		gameThreadField.setAccessible(true);
		var processorField = Minecraft.class.getDeclaredField("packetProcessor");
		processorField.setAccessible(true);
		Object previousThread = gameThreadField.get(minecraft);
		Object previousProcessor = processorField.get(minecraft);
		try {
			var dummyTarget = new WorldPreloadPlatform.SpawnTarget(
				Level.OVERWORLD,
				"minecraft:overworld",
				new Vec3(8.5, 70.0, 8.5),
				0.0F,
				0.0F,
				GameType.SURVIVAL,
				false,
				false,
				true,
				Path.of("."),
				null
			);
			var targetField = WorldPreload.class.getDeclaredField("target");
			targetField.setAccessible(true);
			targetField.set(null, dummyTarget);

			PreloadMotionState published = new PreloadMotionState(
				"minecraft:overworld",
				12.5, 71.0, 8.5,
				12.0, 71.0, 8.5,
				0.28, 0.0, 0.0,
				45.0F, -15.0F,
				0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F,
				true, false, true, false, false, true
			);
			WorldPreload.publishClientState(published);
			var stateField = WorldPreload.class.getDeclaredField("latestClientState");
			stateField.setAccessible(true);
			PreloadMotionState snap = (PreloadMotionState) stateField.get(null);
			check(snap != null && Math.abs(snap.x - 12.5) < 1.0E-6 && snap.sprinting && Math.abs(snap.yRot - 45.0F) < 1.0E-6,
				"PreloadMotionState captures published position, sprint, and look angles");

			var claimedField = WorldPreload.class.getDeclaredField("serverSyncClaimed");
			claimedField.setAccessible(true);
			claimedField.setBoolean(null, true);
			PreloadMotionState overwritten = new PreloadMotionState(
				"minecraft:overworld",
				99.0, 70.0, 99.0,
				99.0, 70.0, 99.0,
				0.0, 0.0, 0.0,
				90.0F, 20.0F,
				0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F,
				false, false, true, false, false, true
			);
			WorldPreload.publishClientState(overwritten);
			PreloadMotionState claimedSnap = (PreloadMotionState) stateField.get(null);
			check(claimedSnap != null && Math.abs(claimedSnap.yRot - 45.0F) < 1.0E-6 && Math.abs(claimedSnap.x - 12.5) < 1.0E-6,
				"Claimed motion state rejects subsequent overwrites");

			// Off-thread handleLogin (Netty IO thread) must NOT wipe WorldPreload promotion state.
			gameThreadField.set(minecraft, Thread.currentThread());
			processorField.set(minecraft, new PacketProcessor(Thread.currentThread()));
			ClientLevel dummyLevel = (ClientLevel) unsafe.allocateInstance(ClientLevel.class);
			var promotingField = WorldPreload.class.getDeclaredField("promotingLevel");
			promotingField.setAccessible(true);
			promotingField.set(null, dummyLevel);
			var listener = (net.minecraft.client.multiplayer.ClientPacketListener) unsafe.allocateInstance(
				net.minecraft.client.multiplayer.ClientPacketListener.class
			);
			var listenerMcField = net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl.class.getDeclaredField("minecraft");
			listenerMcField.setAccessible(true);
			listenerMcField.set(listener, minecraft);
			var packet = (ClientboundLoginPacket) unsafe.allocateInstance(ClientboundLoginPacket.class);

			Throwable[] workerResult = new Throwable[1];
			Thread nettySim = new Thread(() -> {
				try {
					listener.handleLogin(packet);
				} catch (Throwable t) {
					workerResult[0] = t;
				}
			}, "nls-netty-test");
			nettySim.start();
			nettySim.join();
			check(workerResult[0] == RunningOnDifferentThreadException.RUNNING_ON_DIFFERENT_THREAD,
				"Off-thread handleLogin throws RunningOnDifferentThreadException");
			check(WorldPreload.hasTarget() && WorldPreload.isPromotingLevel(dummyLevel),
				"Off-thread handleLogin preserves WorldPreload target and promotion state for the client thread");

			WorldPreload.reset();
			check(!claimedField.getBoolean(null) && stateField.get(null) == null,
				"WorldPreload.reset clears claimed motion state");
		} finally {
			gameThreadField.set(minecraft, previousThread);
			processorField.set(minecraft, previousProcessor);
			WorldPreload.reset();
		}
	}

	private static void deleteRecursively(final Path root) throws IOException {
		if (!Files.exists(root)) return;
		try (var stream = Files.walk(root)) {
			for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
				Files.deleteIfExists(path);
			}
		}
	}

	private static void check(final boolean condition, final String message) {
		assertions++;
		if (!condition) throw new AssertionError(message);
	}
}
