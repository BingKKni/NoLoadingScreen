package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.WritableLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes mutable Level fields for in-place placeholder promotion (1.18.2). */
@Mixin(Level.class)
public interface LevelAccessor {
	@Mutable
	@Accessor("levelData")
	void nls$setLevelData(WritableLevelData levelData);
}
