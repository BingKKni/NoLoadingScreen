package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Player 模型自定义层、披风运动、姿势更新与潜行防坠边缘访问器。 */
@Mixin(Player.class)
public interface PlayerAccessor {
	@Accessor("DATA_PLAYER_MODE_CUSTOMISATION")
	static EntityDataAccessor<Byte> nls$modelCustomisation() {
		throw new AssertionError();
	}

	@Accessor("wasUnderwater")
	void nls$setUnderwater(boolean underwater);

	@Invoker("moveCloak")
	void nls$moveCloak();

	@Invoker("updatePlayerPose")
	void nls$updatePlayerPose();

	@Invoker("maybeBackOffFromEdge")
	Vec3 nls$backOffFromEdge(Vec3 movement, MoverType type);
}
