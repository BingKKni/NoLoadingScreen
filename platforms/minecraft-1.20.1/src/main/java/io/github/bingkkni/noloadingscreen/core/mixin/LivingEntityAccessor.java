package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** LivingEntity 攻击冷却、跳跃、游泳与挥臂私有成员访问器。 */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
	@Accessor("attackStrengthTicker")
	int nls$attackStrengthTicker();

	@Accessor("attackStrengthTicker")
	void nls$setAttackStrengthTicker(int ticks);

	@Invoker("getJumpPower")
	float nls$jumpPower();

	@Invoker("getWaterSlowDown")
	float nls$waterSlowDown();

	@Invoker("updateSwimAmount")
	void nls$updateSwimAmount();

	@Invoker("updateSwingTime")
	void nls$updateSwingTime();

	@Invoker("tickHeadTurn")
	float nls$tickHeadTurn(float bodyTarget, float distance);
}
