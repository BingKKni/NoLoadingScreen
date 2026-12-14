package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 暴露 Player 姿态、潜行防坠与主手快照字段供占位移动与动画复用。 */
@Mixin(Player.class)
public interface PlayerAccessor {
	@Accessor("wasUnderwater") void nls$setUnderwater(boolean underwater);
	@Invoker("updatePlayerPose") void nls$updatePlayerPose();
	@Invoker("canPlayerFitWithinBlocksAndEntitiesWhen") boolean nls$canFit(Pose pose);
	@Invoker("maybeBackOffFromEdge") Vec3 nls$backOffFromEdge(Vec3 movement, MoverType type);
	// 主手物品快照，变更时触发手持切换动画
	@Accessor("lastItemInMainHand") ItemStack nls$lastItemInMainHand();
	@Accessor("lastItemInMainHand") void nls$setLastItemInMainHand(ItemStack stack);
}
