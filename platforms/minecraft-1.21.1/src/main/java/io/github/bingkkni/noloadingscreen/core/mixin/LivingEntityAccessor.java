package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 1.21.1 生物实体攻击冷却、跳跃、音效与动画访问器。 */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
	@Accessor("attackStrengthTicker") int nls$attackStrengthTicker();
	@Accessor("attackStrengthTicker") void nls$setAttackStrengthTicker(int ticks);
	@Invoker("getJumpPower") float nls$jumpPower();
	@Invoker("getWaterSlowDown") float nls$waterSlowDown();
	@Invoker("getHurtSound") SoundEvent nls$hurtSound(DamageSource source);
	@Invoker("getDeathSound") SoundEvent nls$deathSound();
	@Invoker("getSoundVolume") float nls$soundVolume();
	@Invoker("updateSwimAmount") void nls$updateSwimAmount();
	@Invoker("updateInvisibilityStatus") void nls$updateInvisibilityStatus();
	@Invoker("updateSwingTime") void nls$updateSwingTime();
	@Invoker("tickHeadTurn") float nls$tickHeadTurn(float bodyTarget, float distance);
}
