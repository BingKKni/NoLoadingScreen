package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.WorldData;
import org.jspecify.annotations.Nullable;

/** 1.19.2 预加载版本差异桥接。 */
final class WorldPreloadBridge {
	static final class DecoderContext {
		final Registry<Biome> biomeRegistry;
		final Codec<PalettedContainer<BlockState>> blockStateCodec;
		final Codec<PalettedContainerRO<Holder<Biome>>> biomeCodec;

		DecoderContext(final RegistryAccess registries) {
			this.biomeRegistry = registries.registryOrThrow(Registry.BIOME_REGISTRY);
			Holder<Biome> defaultBiome = this.biomeRegistry.getHolder(Biomes.PLAINS)
				.orElseGet(() -> this.biomeRegistry.holders().findFirst().orElseThrow());
			this.blockStateCodec = PalettedContainer.codecRW(
				Block.BLOCK_STATE_REGISTRY, BlockState.CODEC,
				PalettedContainer.Strategy.SECTION_STATES, Blocks.AIR.defaultBlockState()
			);
			this.biomeCodec = PalettedContainer.codecRO(
				this.biomeRegistry.asHolderIdMap(), this.biomeRegistry.holderByNameCodec(),
				PalettedContainer.Strategy.SECTION_BIOMES, defaultBiome
			);
		}
	}

	private WorldPreloadBridge() {}

	// 1.19.2 调色板区分 codecRW（方块）与 codecRO（群系）
	static Object createDecoderContext(final RegistryAccess registries) {
		return new DecoderContext(registries);
	}

	static @Nullable LevelChunkSection decodeSection(final Object ctx, final int sectionY, final CompoundTag sectionTag) {
		DecoderContext context = (DecoderContext) ctx;
		PalettedContainer<BlockState> states = context.blockStateCodec
			.parse(NbtOps.INSTANCE, sectionTag.getCompound("block_states"))
			.result().orElse(null);
		if (states == null) return null;
		PalettedContainerRO<Holder<Biome>> biomes = sectionTag.contains("biomes", Tag.TAG_COMPOUND)
			? context.biomeCodec.parse(NbtOps.INSTANCE, sectionTag.getCompound("biomes"))
				.result().orElseGet(() -> new LevelChunkSection(sectionY, context.biomeRegistry).getBiomes())
			: new LevelChunkSection(sectionY, context.biomeRegistry).getBiomes();
		return new LevelChunkSection(sectionY, states, biomes);
	}

	static LevelChunkSection emptySection(final Object ctx, final int sectionY) {
		return new LevelChunkSection(sectionY, ((DecoderContext) ctx).biomeRegistry);
	}

	static int currentDataVersion() {
		return SharedConstants.getCurrentVersion().getDataVersion().getVersion();
	}

	static int renderDistance(final Minecraft client) {
		return client.options.renderDistance().get();
	}

	static int simulationDistance(final Minecraft client) {
		return client.options.simulationDistance().get();
	}

	static RegistryAccess.Frozen registriesOf(final WorldStem stem) {
		return stem.registryAccess();
	}

	static ClientboundLevelChunkWithLightPacket chunkPacket(final ServerLevel level, final LevelChunk chunk) {
		return new ClientboundLevelChunkWithLightPacket(chunk, level.getChunkSource().getLightEngine(), null, null, true);
	}

	static ResourceKey<Level> dimensionKey(final ResourceLocation id) {
		return ResourceKey.create(Registry.DIMENSION_REGISTRY, id);
	}

	static List<Path> playerDataCandidates(
		final LevelStorageSource.LevelStorageAccess access,
		final Dynamic<?> levelDataTag,
		final @Nullable Minecraft minecraft
	) {
		UUID profileUuid = minecraft != null && minecraft.getUser() != null ? minecraft.getUser().getProfileId() : null;
		UUID savedUuid = levelDataTag.get("singleplayer_uuid").flatMap(UUIDUtil.CODEC::parse).result().orElse(null);
		List<Path> candidates = new ArrayList<>(4);
		Path playerDir = access.getLevelPath(LevelResource.PLAYER_DATA_DIR);
		Path oldPlayerDir = access.getLevelPath(LevelResource.PLAYER_OLD_DATA_DIR);
		if (profileUuid != null) candidates.add(playerDir.resolve(profileUuid + ".dat"));
		if (savedUuid != null && !savedUuid.equals(profileUuid)) candidates.add(playerDir.resolve(savedUuid + ".dat"));
		if (profileUuid != null) candidates.add(oldPlayerDir.resolve(profileUuid + ".dat"));
		if (savedUuid != null && !savedUuid.equals(profileUuid)) candidates.add(oldPlayerDir.resolve(savedUuid + ".dat"));
		return candidates;
	}

	static @Nullable Holder<DimensionType> resolveDimensionType(
		final RegistryAccess registries,
		final ResourceKey<Level> dimension
	) {
		Optional<? extends Registry<DimensionType>> types = registries.registry(Registry.DIMENSION_TYPE_REGISTRY);
		if (types.isEmpty()) return null;
		ResourceKey<DimensionType> typeKey;
		if (Level.OVERWORLD.equals(dimension)) typeKey = BuiltinDimensionTypes.OVERWORLD;
		else if (Level.NETHER.equals(dimension)) typeKey = BuiltinDimensionTypes.NETHER;
		else if (Level.END.equals(dimension)) typeKey = BuiltinDimensionTypes.END;
		else return null;
		return types.get().getHolder(typeKey).orElse(null);
	}

	static WorldPreloadPlatform.@Nullable WorldStemSettings extractWorldStemSettings(
		final WorldStem stem,
		final ResourceKey<Level> dimension
	) {
		RegistryAccess.Frozen registries = stem.registryAccess();
		WorldData data = stem.worldData();
		var gen = data.worldGenSettings();
		Holder<DimensionType> dimType = null;
		int seaLevel = 63;
		LevelStem stemEntry = gen.dimensions().get(ResourceKey.create(Registry.LEVEL_STEM_REGISTRY, dimension.location()));
		if (stemEntry != null) {
			dimType = stemEntry.typeHolder();
			seaLevel = stemEntry.generator().getSeaLevel();
		}
		if (dimType == null) dimType = resolveDimensionType(registries, dimension);
		if (dimType == null) return null;
		return new WorldPreloadPlatform.WorldStemSettings(
			registries, dimType, data.isHardcore(), gen.isFlatWorld(), gen.isDebug(),
			BiomeManager.obfuscateSeed(gen.seed()), seaLevel
		);
	}

	static Optional<BlockEntityType<?>> lookupBlockEntityType(final ResourceLocation id) {
		return Registry.BLOCK_ENTITY_TYPE.getOptional(id);
	}

	static void writeBlockEntityType(final FriendlyByteBuf buf, final BlockEntityType<?> type) {
		buf.writeVarInt(Registry.BLOCK_ENTITY_TYPE.getId(type));
	}

	static void writeLightHeader(final FriendlyByteBuf buf) {
		// 1.19.2 区块光照包前置 trustEdges 布尔位
		buf.writeBoolean(true);
	}

	// 1.19.2 使用 runUpdates(int, boolean, boolean) 推进光照队列
	static void runLightUpdates(final ClientLevel level) {
		level.getChunkSource().getLightEngine().runUpdates(Integer.MAX_VALUE, true, true);
	}

	// 1.19.2 登录包传递维度类型 ResourceKey，需查注册表解析
	static @Nullable DimensionType incomingDimensionType(final ClientLevel candidate, final ClientboundLoginPacket packet) {
		return candidate.registryAccess().registryOrThrow(Registry.DIMENSION_TYPE_REGISTRY).get(packet.dimensionType());
	}

	static void tickPlayerInput(final LocalPlayer player) {
		float sneakFactor = (float) Mth.clamp(PlayerEnvironment.sneakingSpeed(player), 0.0, 1.0);
		player.input.tick(player.isMovingSlowly(), sneakFactor);
	}
}
