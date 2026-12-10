package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.core.RegistryAccess;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.storage.WritableLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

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

	@Mutable
	@Accessor("palettedContainerFactory")
	void nls$setPalettedContainerFactory(PalettedContainerFactory factory);
}
