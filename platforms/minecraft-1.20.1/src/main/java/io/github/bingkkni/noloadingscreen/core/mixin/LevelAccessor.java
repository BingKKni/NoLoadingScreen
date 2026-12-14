package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.core.RegistryAccess;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.WritableLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 1.20.1 Level 可变字段访问器（levelData、registryAccess、damageSources），供预载世界原地晋升。 */
@Mixin(Level.class)
public interface LevelAccessor {
	@Mutable
	@Accessor("levelData")
	void nls$setLevelData(WritableLevelData levelData);

	@Mutable
	@Accessor("registryAccess")
	void nls$setRegistryAccess(RegistryAccess registryAccess);

	@Mutable
	@Accessor("damageSources")
	void nls$setDamageSources(DamageSources damageSources);
}
