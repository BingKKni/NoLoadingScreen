package io.github.bingkkni.noloadingscreen.core.mixin;

import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 1.21.11 Fabric 实体碰撞与流体状态访问器。 */
@Mixin(Entity.class)
public interface EntityAccessor {
	@Invoker("collide") Vec3 nls$collide(Vec3 movement);
	@Invoker("doWaterSplashEffect") void nls$doWaterSplashEffect();
	@Invoker("getSwimSplashSound") SoundEvent nls$swimSplashSound();
	@Invoker("getSwimHighSpeedSplashSound") SoundEvent nls$swimHighSpeedSplashSound();
	@Invoker("updateFluidOnEyes") void nls$updateFluidOnEyes();
	@Accessor("fluidHeight") Object2DoubleMap<TagKey<Fluid>> nls$fluidHeights();
	@Accessor("wasTouchingWater") boolean nls$wasTouchingWater();
	@Accessor("wasTouchingWater") void nls$setTouchingWater(boolean value);
	@Accessor("wasEyeInWater") void nls$setEyeInWater(boolean value);
}
