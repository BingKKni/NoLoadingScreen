package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundNBT;
import net.minecraft.network.PacketBuffer;
import net.minecraft.world.biome.BiomeContainer;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies Stage 4/5 air-shell biome retention and Stage 6 decoration stripping prior to mesh compilation. */
@Mixin(Chunk.class)
public abstract class ChunkMixin {
	@Inject(method = "replaceWithPacketData", at = @At("RETURN"))
	private void nls$afterChunkPacketDecode(
		@Nullable final BiomeContainer biomes,
		final PacketBuffer buffer,
		final CompoundNBT heightmaps,
		final int availableSections,
		final CallbackInfo ci
	) {
		ImmersiveLoading.onChunkDecoded((Chunk) (Object) this);
	}
}
