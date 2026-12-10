package io.github.bingkkni.noloadingscreen.core.platform;

import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.IntPredicate;
import io.github.bingkkni.noloadingscreen.core.ImmersiveChunkQueue;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.block.AnvilBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChorusFlowerBlock;
import net.minecraft.block.DeadBushBlock;
import net.minecraft.block.DoublePlantBlock;
import net.minecraft.block.FlowerBlock;
import net.minecraft.block.KelpBlock;
import net.minecraft.block.KelpTopBlock;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.LilyPadBlock;
import net.minecraft.block.NetherRootsBlock;
import net.minecraft.block.NetherSproutsBlock;
import net.minecraft.block.SaplingBlock;
import net.minecraft.block.SeaGrassBlock;
import net.minecraft.block.TallGrassBlock;
import net.minecraft.block.TallSeaGrassBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.fluid.FluidState;
import net.minecraft.network.IPacket;
import net.minecraft.network.play.client.CEntityActionPacket;
import net.minecraft.network.play.client.CInputPacket;
import net.minecraft.network.play.client.CMoveVehiclePacket;
import net.minecraft.network.play.client.CPlayerPacket;
import net.minecraft.network.play.server.SAnimateHandPacket;
import net.minecraft.network.play.server.SChangeBlockPacket;
import net.minecraft.network.play.server.SChunkDataPacket;
import net.minecraft.network.play.server.SUnloadChunkPacket;
import net.minecraft.network.play.server.SCollectItemPacket;
import net.minecraft.network.play.server.SDestroyEntitiesPacket;
import net.minecraft.network.play.server.SEntityEquipmentPacket;
import net.minecraft.network.play.server.SEntityHeadLookPacket;
import net.minecraft.network.play.server.SEntityMetadataPacket;
import net.minecraft.network.play.server.SEntityPacket;
import net.minecraft.network.play.server.SEntityPropertiesPacket;
import net.minecraft.network.play.server.SEntityStatusPacket;
import net.minecraft.network.play.server.SEntityTeleportPacket;
import net.minecraft.network.play.server.SEntityVelocityPacket;
import net.minecraft.network.play.server.SMountEntityPacket;
import net.minecraft.network.play.server.SMultiBlockChangePacket;
import net.minecraft.network.play.server.SPlayEntityEffectPacket;
import net.minecraft.network.play.server.SRemoveEntityEffectPacket;
import net.minecraft.network.play.server.SSetPassengersPacket;
import net.minecraft.network.play.server.SSpawnExperienceOrbPacket;
import net.minecraft.network.play.server.SSpawnMobPacket;
import net.minecraft.network.play.server.SSpawnObjectPacket;
import net.minecraft.network.play.server.SSpawnPaintingPacket;
import net.minecraft.network.play.server.SSpawnParticlePacket;
import net.minecraft.network.play.server.SSpawnPlayerPacket;
import net.minecraft.network.play.server.SUpdateTileEntityPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.registry.Registry;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;

/** Minecraft 1.16.5 renderer, chunk-section, and protocol adapters for singleplayer immersive loading. */
public final class ImmersivePlatform {
	public static final long NO_CHUNK = Long.MIN_VALUE;

	private static final String[] DEFERRED_PATHS = {
		"grass", "fern", "tall_grass", "large_fern",
		"dead_bush", "crimson_roots", "warped_roots", "nether_sprouts",
		"seagrass", "tall_seagrass", "kelp", "kelp_plant", "lily_pad"
	};

	private static final Predicate<BlockState> DECORATION_PREDICATE = new Predicate<BlockState>() {
		@Override
		public boolean test(final BlockState state) {
			return isDeferredDecoration(state);
		}
	};

	@Nullable
	private static volatile Set<Block> deferredBlocks;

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
		return SceneRenderer.hasRenderedAllSections(client);
	}

	public static void prepareClouds(final Minecraft client) {
		SceneRenderer.markCloudsForRebuild(client);
	}

	public static boolean isDeferredDecoration(final BlockState state) {
		if (state == null || state.isAir()) return false;
		Block block = state.getBlock();
		if (deferredSet().contains(block)) return true;
		try {
			return state.is(BlockTags.FLOWERS)
				&& !(block instanceof ChorusFlowerBlock)
				&& !(block instanceof LeavesBlock)
				&& !(block instanceof SaplingBlock);
		} catch (IllegalStateException ignored) {
			// Tag collection may not be bound before world load in headless unit checks.
			return false;
		}
	}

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
			|| block instanceof DeadBushBlock
			|| block instanceof SeaGrassBlock
			|| block instanceof TallSeaGrassBlock
			|| block instanceof KelpBlock
			|| block instanceof KelpTopBlock
			|| block instanceof LilyPadBlock
			|| block instanceof NetherRootsBlock
			|| block instanceof NetherSproutsBlock;
	}

	/** Clears all 16 sections to empty air while keeping {@link Chunk#getBiomes()} intact for Stage 4 sky color. */
	public static void clearSectionsToAirKeepBiomes(final Chunk chunk) {
		chunk.getBlockEntities().clear();
		ChunkSection[] sections = chunk.getSections();
		Arrays.fill(sections, Chunk.EMPTY_SECTION);
	}

	public static int stripDecorationsFromChunk(
		final Chunk chunk, final BiConsumer<BlockPos, BlockState> collector
	) {
		int stripped = 0;
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		ChunkSection[] sections = chunk.getSections();
		for (int s = 0; s < sections.length; s++) {
			ChunkSection section = sections[s];
			if (ChunkSection.isEmpty(section) || !section.maybeHas(DECORATION_PREDICATE)) continue;
			int baseY = section.bottomBlockY();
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

	public static void applyDeferredBlock(final ClientWorld level, final BlockPos pos, final BlockState state) {
		// 2 = UPDATE_CLIENTS (notify WorldRenderer), 16 = UPDATE_KNOWN_SHAPE (prevent neighbor drops).
		level.setBlock(pos, state, 2 | 16);
		if (state.getLightEmission() > 0) {
			level.getChunkSource().getLightEngine().checkBlock(pos);
		}
	}

	public static boolean isFullChunkPacket(final IPacket<?> packet) {
		return ((SChunkDataPacket) packet).isFullChunk();
	}

	public static IntPredicate chunkReplacementSections(final IPacket<?> packet) {
		SChunkDataPacket chunk = (SChunkDataPacket) packet;
		if (chunk.isFullChunk()) return ImmersiveChunkQueue.ALL_SECTIONS;
		int mask = chunk.getAvailableSections();
		return section -> section >= 0 && section < 16 && (mask & (1 << section)) != 0;
	}

	public static long chunkPosOfUnloadPacket(final IPacket<?> packet) {
		if (packet instanceof SUnloadChunkPacket) {
			SUnloadChunkPacket unload = (SUnloadChunkPacket) packet;
			return packChunk(unload.getX(), unload.getZ());
		}
		return NO_CHUNK;
	}

	public static int sectionOfBlockUpdate(final IPacket<?> packet) {
		if (packet instanceof SChangeBlockPacket) return ((SChangeBlockPacket) packet).getPos().getY() >> 4;
		if (packet instanceof SUpdateTileEntityPacket) return ((SUpdateTileEntityPacket) packet).getPos().getY() >> 4;
		final int[] section = {0};
		if (packet instanceof SMultiBlockChangePacket) {
			((SMultiBlockChangePacket) packet).runUpdates((pos, state) -> section[0] = pos.getY() >> 4);
		}
		return section[0];
	}

	public static long chunkPosOfChunkPacket(final IPacket<?> packet) {
		if (packet instanceof SChunkDataPacket) {
			SChunkDataPacket chunkPacket = (SChunkDataPacket) packet;
			return packChunk(chunkPacket.getX(), chunkPacket.getZ());
		}
		return NO_CHUNK;
	}

	public static long chunkPosOfBlockUpdate(final IPacket<?> packet) {
		if (packet instanceof SChangeBlockPacket) {
			BlockPos pos = ((SChangeBlockPacket) packet).getPos();
			return packChunk(pos.getX() >> 4, pos.getZ() >> 4);
		}
		if (packet instanceof SUpdateTileEntityPacket) {
			BlockPos pos = ((SUpdateTileEntityPacket) packet).getPos();
			return packChunk(pos.getX() >> 4, pos.getZ() >> 4);
		}
		if (packet instanceof SMultiBlockChangePacket) {
			final long[] found = {NO_CHUNK};
			((SMultiBlockChangePacket) packet).runUpdates(new BiConsumer<BlockPos, BlockState>() {
				@Override
				public void accept(final BlockPos pos, final BlockState state) {
					if (found[0] == NO_CHUNK) {
						found[0] = packChunk(pos.getX() >> 4, pos.getZ() >> 4);
					}
				}
			});
			return found[0];
		}
		return NO_CHUNK;
	}

	public static int spawnedNonLocalEntityId(final IPacket<?> packet, final int localPlayerId) {
		int id = -1;
		if (packet instanceof SSpawnObjectPacket) {
			id = ((SSpawnObjectPacket) packet).getId();
		} else if (packet instanceof SSpawnMobPacket) {
			id = ((SSpawnMobPacket) packet).getId();
		} else if (packet instanceof SSpawnPaintingPacket) {
			id = ((SSpawnPaintingPacket) packet).getId();
		} else if (packet instanceof SSpawnExperienceOrbPacket) {
			id = ((SSpawnExperienceOrbPacket) packet).getId();
		} else if (packet instanceof SSpawnPlayerPacket) {
			id = ((SSpawnPlayerPacket) packet).getEntityId();
		}
		return id >= 0 && id != localPlayerId ? id : -1;
	}

	public static boolean referencesDeferredEntityOrParticles(
		final IPacket<?> packet, final Set<Integer> deferredIds, final ClientWorld level
	) {
		if (packet instanceof SSpawnParticlePacket) return true;
		if (deferredIds.isEmpty()) return false;
		if (packet instanceof SEntityMetadataPacket) {
			return deferredIds.contains(Integer.valueOf(((SEntityMetadataPacket) packet).getId()));
		}
		if (packet instanceof SEntityPropertiesPacket) {
			return deferredIds.contains(Integer.valueOf(((SEntityPropertiesPacket) packet).getEntityId()));
		}
		if (packet instanceof SEntityEquipmentPacket) {
			return deferredIds.contains(Integer.valueOf(((SEntityEquipmentPacket) packet).getEntity()));
		}
		if (packet instanceof SEntityVelocityPacket) {
			return deferredIds.contains(Integer.valueOf(((SEntityVelocityPacket) packet).getId()));
		}
		if (packet instanceof SEntityTeleportPacket) {
			return deferredIds.contains(Integer.valueOf(((SEntityTeleportPacket) packet).getId()));
		}
		if (packet instanceof SAnimateHandPacket) {
			return deferredIds.contains(Integer.valueOf(((SAnimateHandPacket) packet).getId()));
		}
		if (packet instanceof SPlayEntityEffectPacket) {
			return deferredIds.contains(Integer.valueOf(((SPlayEntityEffectPacket) packet).getEntityId()));
		}
		if (packet instanceof SMountEntityPacket) {
			SMountEntityPacket link = (SMountEntityPacket) packet;
			return deferredIds.contains(Integer.valueOf(link.getSourceId()))
				|| deferredIds.contains(Integer.valueOf(link.getDestId()));
		}
		if (packet instanceof SCollectItemPacket) {
			SCollectItemPacket collect = (SCollectItemPacket) packet;
			return deferredIds.contains(Integer.valueOf(collect.getItemId()))
				|| deferredIds.contains(Integer.valueOf(collect.getPlayerId()));
		}
		if (packet instanceof SSetPassengersPacket) {
			SSetPassengersPacket passengers = (SSetPassengersPacket) packet;
			if (deferredIds.contains(Integer.valueOf(passengers.getVehicle()))) return true;
			for (int passenger : passengers.getPassengers()) {
				if (deferredIds.contains(Integer.valueOf(passenger))) return true;
			}
			return false;
		}
		if (packet instanceof SDestroyEntitiesPacket) {
			for (int id : ((SDestroyEntitiesPacket) packet).getEntityIds()) {
				if (deferredIds.contains(Integer.valueOf(id))) return true;
			}
			return false;
		}
		if (packet instanceof SEntityPacket) {
			return ((SEntityPacket) packet).getEntity(level) == null;
		}
		if (packet instanceof SEntityHeadLookPacket) {
			return ((SEntityHeadLookPacket) packet).getEntity(level) == null;
		}
		if (packet instanceof SEntityStatusPacket) {
			return ((SEntityStatusPacket) packet).getEntity(level) == null;
		}
		if (packet instanceof SRemoveEntityEffectPacket) {
			return ((SRemoveEntityEffectPacket) packet).getEntity(level) == null;
		}
		return false;
	}

	public static boolean isBlockedOutgoingPacket(final IPacket<?> packet) {
		return packet instanceof CPlayerPacket
			|| packet instanceof CMoveVehiclePacket
			|| packet instanceof CInputPacket
			|| packet instanceof CEntityActionPacket;
	}

	public static void sendAuthoritativePosition(final ClientPlayerEntity player) {
		player.connection.send(new CPlayerPacket.PositionRotationPacket(
			player.getX(),
			player.getY(),
			player.getZ(),
			player.yRot,
			player.xRot,
			player.isOnGround()
		));
	}
}
