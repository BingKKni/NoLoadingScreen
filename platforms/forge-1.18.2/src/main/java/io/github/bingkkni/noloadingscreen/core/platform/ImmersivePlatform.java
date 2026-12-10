package io.github.bingkkni.noloadingscreen.core.platform;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.IntPredicate;
import io.github.bingkkni.noloadingscreen.core.ImmersiveChunkQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundAddExperienceOrbPacket;
import net.minecraft.network.protocol.game.ClientboundAddMobPacket;
import net.minecraft.network.protocol.game.ClientboundAddPaintingPacket;
import net.minecraft.network.protocol.game.ClientboundAddPlayerPacket;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityLinkPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.AzaleaBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChorusFlowerBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.KelpBlock;
import net.minecraft.world.level.block.KelpPlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.NetherSproutsBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.SeagrassBlock;
import net.minecraft.world.level.block.SporeBlossomBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.TallSeagrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

/** Version-specific renderer, chunk-section, and protocol adapters for singleplayer immersive loading (1.18.2). */
public final class ImmersivePlatform {
	public static final long NO_CHUNK = Long.MIN_VALUE;

	private static final String[] DEFERRED_PATHS = {
		"grass", "short_grass", "fern", "tall_grass", "large_fern",
		"dead_bush", "spore_blossom",
		"crimson_roots", "warped_roots", "nether_sprouts",
		"seagrass", "tall_seagrass", "kelp", "kelp_plant", "lily_pad"
	};

	private static volatile @Nullable Set<Block> deferredBlocks;

	private ImmersivePlatform() {}

	public static long packChunk(final int chunkX, final int chunkZ) {
		return ((long) chunkX & 0xFFFFFFFFL) | (((long) chunkZ & 0xFFFFFFFFL) << 32);
	}

	public static int unpackChunkX(final long packed) {
		return (int) packed;
	}

	public static int unpackChunkZ(final long packed) {
		return (int) (packed >>> 32);
	}

	public static int countRenderedSections(final Minecraft client) {
		return SceneRenderer.countRenderedSections(client);
	}

	public static boolean hasRenderedAllSections(final Minecraft client) {
		return client.levelRenderer.hasRenderedAllChunks();
	}

	public static void ensureSkyReady(final Minecraft client) {
		SceneRenderer.ensureSky(client);
	}

	public static void resetSkyColorProbe(final Minecraft client, final ClientLevel level) {
		SceneRenderer.resetEnvironmentProbe(client, level);
	}

	public static boolean isDeferredDecoration(final BlockState state) {
		if (state.isAir()) return false;
		Block block = state.getBlock();
		if (deferredSet().contains(block)) return true;
		return state.is(BlockTags.FLOWERS)
			&& !(block instanceof ChorusFlowerBlock)
			&& !(block instanceof LeavesBlock)
			&& !(block instanceof SaplingBlock)
			&& !(block instanceof AzaleaBlock);
	}

	@SuppressWarnings("deprecation")
	private static Set<Block> deferredSet() {
		Set<Block> cached = deferredBlocks;
		if (cached != null) return cached;
		Set<Block> built = Collections.newSetFromMap(new IdentityHashMap<Block, Boolean>());
		for (Block block : Registry.BLOCK) {
			if (matchesDecorationClass(block)) {
				built.add(block);
				continue;
			}
			ResourceLocation key = Registry.BLOCK.getKey(block);
			if (key != null && "minecraft".equals(key.getNamespace())) {
				String path = key.getPath();
				for (String target : DEFERRED_PATHS) {
					if (target.equals(path)) {
						built.add(block);
						break;
					}
				}
			}
		}
		deferredBlocks = built;
		return built;
	}

	private static boolean matchesDecorationClass(final Block block) {
		return block instanceof AnvilBlock
			|| block instanceof FlowerBlock
			|| block instanceof DoublePlantBlock
			|| block instanceof TallGrassBlock
			|| block instanceof SeagrassBlock
			|| block instanceof TallSeagrassBlock
			|| block instanceof KelpBlock
			|| block instanceof KelpPlantBlock
			|| block instanceof NetherSproutsBlock
			|| block instanceof SporeBlossomBlock;
	}

	public static void clearSectionsToAirKeepBiomes(final LevelChunk chunk) {
		chunk.clearAllBlockEntities();
		LevelChunkSection[] sections = chunk.getSections();
		for (int i = 0; i < sections.length; i++) {
			LevelChunkSection current = sections[i];
			if (!current.hasOnlyAir()) {
				sections[i] = new LevelChunkSection(
					chunk.getSectionYFromSectionIndex(i),
					new PalettedContainer<>(
						Block.BLOCK_STATE_REGISTRY,
						Blocks.AIR.defaultBlockState(),
						PalettedContainer.Strategy.SECTION_STATES
					),
					current.getBiomes()
				);
			}
		}
	}

	public static int stripDecorationsFromChunk(
		final LevelChunk chunk, final BiConsumer<BlockPos, BlockState> collector
	) {
		int stripped = 0;
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		LevelChunkSection[] sections = chunk.getSections();
		for (int s = 0; s < sections.length; s++) {
			LevelChunkSection section = sections[s];
			if (section.hasOnlyAir() || !section.maybeHas(ImmersivePlatform::isDeferredDecoration)) continue;
			int baseY = chunk.getSectionYFromSectionIndex(s) << 4;
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						BlockState state = section.getBlockState(x, y, z);
						if (isDeferredDecoration(state)) {
							FluidState fluid = state.getFluidState();
							BlockState placeholder = fluid.isEmpty()
								? Blocks.AIR.defaultBlockState()
								: fluid.createLegacyBlock();
							section.setBlockState(x, y, z, placeholder, false);
							collector.accept(new BlockPos(minX + x, baseY + y, minZ + z), state);
							stripped++;
						}
					}
				}
			}
		}
		return stripped;
	}

	public static void applyDeferredBlock(final ClientLevel level, final BlockPos pos, final BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		if (state.getLightEmission() > 0) {
			level.getChunkSource().getLightEngine().checkBlock(pos);
		}
	}

	public static boolean isFullChunkPacket(final Packet<?> packet) {
		return true;
	}

	public static IntPredicate chunkReplacementSections(final Packet<?> packet) {
		return ImmersiveChunkQueue.ALL_SECTIONS;
	}

	public static long chunkPosOfUnloadPacket(final Packet<?> packet) {
		if (packet instanceof ClientboundForgetLevelChunkPacket unload) {
			return packChunk(unload.getX(), unload.getZ());
		}
		return NO_CHUNK;
	}

	public static int sectionOfBlockUpdate(final Packet<?> packet) {
		if (packet instanceof ClientboundBlockUpdatePacket update) return update.getPos().getY() >> 4;
		if (packet instanceof ClientboundBlockEntityDataPacket update) return update.getPos().getY() >> 4;
		final int[] section = {0};
		if (packet instanceof ClientboundSectionBlocksUpdatePacket update) {
			update.runUpdates((pos, state) -> section[0] = pos.getY() >> 4);
		}
		return section[0];
	}

	public static long chunkPosOfChunkPacket(final Packet<?> packet) {
		if (packet instanceof ClientboundLevelChunkWithLightPacket chunkPacket) {
			return packChunk(chunkPacket.getX(), chunkPacket.getZ());
		}
		return NO_CHUNK;
	}

	public static long chunkPosOfLightUpdate(final Packet<?> packet) {
		if (packet instanceof ClientboundLightUpdatePacket light) {
			return packChunk(light.getX(), light.getZ());
		}
		return NO_CHUNK;
	}

	public static long chunkPosOfBlockUpdate(final Packet<?> packet) {
		if (packet instanceof ClientboundBlockUpdatePacket blockUpdate) {
			BlockPos pos = blockUpdate.getPos();
			return packChunk(pos.getX() >> 4, pos.getZ() >> 4);
		}
		if (packet instanceof ClientboundBlockEntityDataPacket blockEntityData) {
			BlockPos pos = blockEntityData.getPos();
			return packChunk(pos.getX() >> 4, pos.getZ() >> 4);
		}
		if (packet instanceof ClientboundSectionBlocksUpdatePacket sectionUpdate) {
			final long[] found = {NO_CHUNK};
			sectionUpdate.runUpdates((pos, state) -> {
				if (found[0] == NO_CHUNK) found[0] = packChunk(pos.getX() >> 4, pos.getZ() >> 4);
			});
			return found[0];
		}
		return NO_CHUNK;
	}

	public static int spawnedNonLocalEntityId(final Packet<?> packet, final int localPlayerId) {
		if (packet instanceof ClientboundAddEntityPacket add && add.getId() != localPlayerId) {
			return add.getId();
		}
		if (packet instanceof ClientboundAddMobPacket addMob && addMob.getId() != localPlayerId) {
			return addMob.getId();
		}
		if (packet instanceof ClientboundAddPaintingPacket addPainting && addPainting.getId() != localPlayerId) {
			return addPainting.getId();
		}
		if (packet instanceof ClientboundAddPlayerPacket addPlayer && addPlayer.getEntityId() != localPlayerId) {
			return addPlayer.getEntityId();
		}
		if (packet instanceof ClientboundAddExperienceOrbPacket addOrb && addOrb.getId() != localPlayerId) {
			return addOrb.getId();
		}
		return -1;
	}

	public static boolean referencesDeferredEntityOrParticles(
		final Packet<?> packet, final Set<Integer> deferredIds, final ClientLevel level
	) {
		if (packet instanceof ClientboundLevelParticlesPacket) return true;
		if (deferredIds.isEmpty()) return false;
		if (packet instanceof ClientboundSetEntityDataPacket p) return deferredIds.contains(p.getId());
		if (packet instanceof ClientboundUpdateAttributesPacket p) return deferredIds.contains(p.getEntityId());
		if (packet instanceof ClientboundSetEquipmentPacket p) return deferredIds.contains(p.getEntity());
		if (packet instanceof ClientboundSetEntityMotionPacket p) return deferredIds.contains(p.getId());
		if (packet instanceof ClientboundTeleportEntityPacket p) return deferredIds.contains(p.getId());
		if (packet instanceof ClientboundAnimatePacket p) return deferredIds.contains(p.getId());
		if (packet instanceof ClientboundUpdateMobEffectPacket p) return deferredIds.contains(p.getEntityId());
		if (packet instanceof ClientboundSetEntityLinkPacket p) {
			return deferredIds.contains(p.getSourceId()) || deferredIds.contains(p.getDestId());
		}
		if (packet instanceof ClientboundTakeItemEntityPacket p) {
			return deferredIds.contains(p.getItemId()) || deferredIds.contains(p.getPlayerId());
		}
		if (packet instanceof ClientboundSetPassengersPacket p) {
			if (deferredIds.contains(p.getVehicle())) return true;
			for (int passenger : p.getPassengers()) {
				if (deferredIds.contains(passenger)) return true;
			}
			return false;
		}
		if (packet instanceof ClientboundRemoveEntitiesPacket p) {
			for (int id : p.getEntityIds()) {
				if (deferredIds.contains(id)) return true;
			}
			return false;
		}
		if (packet instanceof ClientboundMoveEntityPacket p) return p.getEntity(level) == null;
		if (packet instanceof ClientboundRotateHeadPacket p) return p.getEntity(level) == null;
		if (packet instanceof ClientboundEntityEventPacket p) return p.getEntity(level) == null;
		if (packet instanceof ClientboundRemoveMobEffectPacket p) return p.getEntity(level) == null;
		return false;
	}

	public static boolean isBlockedOutgoingPacket(final Packet<?> packet) {
		return packet instanceof ServerboundMovePlayerPacket
			|| packet instanceof ServerboundMoveVehiclePacket
			|| packet instanceof ServerboundPlayerInputPacket
			|| packet instanceof ServerboundPlayerCommandPacket;
	}

	public static void sendAuthoritativePosition(final LocalPlayer player) {
		player.connection.send(new ServerboundMovePlayerPacket.PosRot(
			player.getX(),
			player.getY(),
			player.getZ(),
			player.getYRot(),
			player.getXRot(),
			player.isOnGround()
		));
	}
}
