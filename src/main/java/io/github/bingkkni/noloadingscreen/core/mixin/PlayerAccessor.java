package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Player.class)
public interface PlayerAccessor {
	@Accessor("wasUnderwater") void nls$setUnderwater(boolean underwater);
	@Invoker("updatePlayerPose") void nls$updatePlayerPose();
	@Invoker("canPlayerFitWithinBlocksAndEntitiesWhen") boolean nls$canFit(Pose pose);
	@Invoker("maybeBackOffFromEdge") Vec3 nls$backOffFromEdge(Vec3 movement, MoverType type);
	/** Player.tick's copied main-hand snapshot; the equip animation restarts when it changes. */
	@Accessor("lastItemInMainHand") ItemStack nls$lastItemInMainHand();
	@Accessor("lastItemInMainHand") void nls$setLastItemInMainHand(ItemStack stack);
}
