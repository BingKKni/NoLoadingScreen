package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 1.21.1 玩家模型层级、姿态、水下状态与披风步进访问器。 */
@Mixin(Player.class)
public interface PlayerAccessor {
	@Accessor("DATA_PLAYER_MODE_CUSTOMISATION")
	static EntityDataAccessor<Byte> nls$modelCustomisation() {
		throw new AssertionError();
	}

	@Accessor("wasUnderwater") void nls$setUnderwater(boolean underwater);
	@Invoker("moveCloak") void nls$moveCloak();
	@Invoker("updatePlayerPose") void nls$updatePlayerPose();
	@Invoker("canPlayerFitWithinBlocksAndEntitiesWhen") boolean nls$canFit(Pose pose);
	@Invoker("maybeBackOffFromEdge") Vec3 nls$backOffFromEdge(Vec3 movement, MoverType type);
	@Accessor("lastItemInMainHand") ItemStack nls$lastItemInMainHand();
	@Accessor("lastItemInMainHand") void nls$setLastItemInMainHand(ItemStack stack);
}
