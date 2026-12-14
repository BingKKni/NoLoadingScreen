package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.server.level.progress.StoringChunkProgressListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 1.21.1 访问 LevelLoadingScreen 进度监听器字段。 */
@Mixin(LevelLoadingScreen.class)
public interface LevelLoadingScreenAccessor {
	@Accessor("progressListener")
	StoringChunkProgressListener nls$progressListener();
}
