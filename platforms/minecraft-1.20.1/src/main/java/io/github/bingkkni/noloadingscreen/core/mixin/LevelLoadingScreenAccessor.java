package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.server.level.progress.StoringChunkProgressListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** LevelLoadingScreen 区块加载进度监听器访问器。 */
@Mixin(LevelLoadingScreen.class)
public interface LevelLoadingScreenAccessor {
	@Accessor("progressListener")
	StoringChunkProgressListener nls$progressListener();
}
