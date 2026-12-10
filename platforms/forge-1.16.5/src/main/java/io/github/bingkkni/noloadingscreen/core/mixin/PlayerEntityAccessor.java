package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.entity.MoverType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.util.math.vector.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PlayerEntity.class)
public interface PlayerEntityAccessor {
	@Accessor("DATA_PLAYER_MODE_CUSTOMISATION")
	static DataParameter<Byte> nls$modelCustomisation() {
		throw new AssertionError();
	}

	@Accessor("lastItemInMainHand")
	ItemStack nls$lastItemInMainHand();

	@Accessor("lastItemInMainHand")
	void nls$setLastItemInMainHand(ItemStack stack);

	@Invoker("moveCloak")
	void nls$moveCloak();

	@Invoker("maybeBackOffFromEdge")
	Vector3d nls$backOffFromEdge(Vector3d vec, MoverType type);

	@Invoker("updatePlayerPose")
	void nls$updatePlayerPose();

	@Invoker("updateIsUnderwater")
	boolean nls$updateIsUnderwater();
}
