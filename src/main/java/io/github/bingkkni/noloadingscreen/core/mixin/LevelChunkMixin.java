package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies Stage 5 air-shell biome retention and Stage 6 decoration stripping prior to mesh compilation. */
@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin {
	@Inject(method = "replaceWithPacketData", at = @At("RETURN"))
	private void nls$afterChunkPacketDecode(final CallbackInfo ci) {
		ImmersiveLoading.onChunkDecoded((LevelChunk) (Object) this);
	}
}
