package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.world.World;
import net.minecraft.world.storage.ISpawnWorldInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes mutable World fields for in-place placeholder promotion (1.16.5). */
@Mixin(World.class)
public interface WorldAccessor {
	@Mutable
	@Accessor("levelData")
	void nls$setLevelData(ISpawnWorldInfo levelData);
}
