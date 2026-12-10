package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.gui.screen.WorldLoadProgressScreen;
import net.minecraft.world.chunk.listener.TrackingChunkStatusListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WorldLoadProgressScreen.class)
public interface WorldLoadProgressScreenAccessor {
	@Accessor("progressListener")
	TrackingChunkStatusListener nls$progressListener();
}
