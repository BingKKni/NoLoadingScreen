package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Entity 碰撞、姿势、涉水与脚下方块私有成员访问器。 */
@Mixin(Entity.class)
public interface EntityAccessor {
	@Invoker("collide")
	Vec3 nls$collide(Vec3 movement);

	@Invoker("canEnterPose")
	boolean nls$canFit(Pose pose);

	@Invoker("doWaterSplashEffect")
	void nls$doWaterSplashEffect();

	@Invoker("updateFluidOnEyes")
	void nls$updateFluidOnEyes();

	@Invoker("getBlockPosBelowThatAffectsMyMovement")
	BlockPos nls$blockPosBelowAffectingMovement();

	@Accessor("wasTouchingWater")
	boolean nls$wasTouchingWater();

	@Accessor("wasTouchingWater")
	void nls$setTouchingWater(boolean value);
}
