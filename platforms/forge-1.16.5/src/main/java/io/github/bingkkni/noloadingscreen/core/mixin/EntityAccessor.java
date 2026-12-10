package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.vector.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Entity.class)
public interface EntityAccessor {
	@Invoker("collide")
	Vector3d nls$collide(Vector3d delta);

	@Invoker("getBlockPosBelowThatAffectsMyMovement")
	BlockPos nls$blockPosBelowThatAffectsMyMovement();

	@Invoker("updateInWaterStateAndDoFluidPushing")
	boolean nls$updateInWaterState();
}
