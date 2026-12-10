package io.github.bingkkni.noloadingscreen.core.platform;

import it.unimi.dsi.fastutil.longs.LongAVLTreeSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.stats.RecipeBookSettings;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.TransientEntitySectionManager;

/** Common first-join definitions with remappable class references, without initialization. */
public final class JoinClassTypes {
	private JoinClassTypes() {}

	public static String[] types() {
		return new String[]{
			Connection.class.getName(),
			ClientPacketListener.class.getName(),
			ClientLevel.class.getName(),
			ClientChunkCache.class.getName(),
			MultiPlayerGameMode.class.getName(),
			LocalPlayer.class.getName(),
			PalettedContainer.class.getName(),
			LevelChunkSection.class.getName(),
			LevelChunk.class.getName(),
			EmptyLevelChunk.class.getName(),
			EntitySectionStorage.class.getName(),
			TransientEntitySectionManager.class.getName(),
			SynchedEntityData.class.getName(),
			Biome.class.getName(),
			RecipeBookSettings.class.getName(),
			ClientRecipeBook.class.getName(),
			WorldBorder.class.getName(),
			LongAVLTreeSet.class.getName(),
			LongSets.class.getName()
		};
	}
}
