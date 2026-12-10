package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.CapeState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.vector.Vector3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(PlayerEntity.class)
public abstract class PlayerEntityCapeMixin extends Entity implements CapeState {
	@Shadow public double xCloak;
	@Shadow public double yCloak;
	@Shadow public double zCloak;
	@Shadow public double xCloakO;
	@Shadow public double yCloakO;
	@Shadow public double zCloakO;
	@Shadow public float bob;
	@Shadow public float oBob;

	protected PlayerEntityCapeMixin(final EntityType<?> type, final World level) {
		super(type, level);
	}

	@Override
	public Snapshot nls$capture(final Vector3d anchor) {
		return new Snapshot(
			new Vector3d(this.xCloak, this.yCloak, this.zCloak).subtract(anchor),
			new Vector3d(this.xCloakO, this.yCloakO, this.zCloakO).subtract(anchor),
			this.walkDist,
			this.walkDistO,
			this.bob,
			this.oBob
		);
	}

	@Override
	public void nls$restore(final Snapshot state, final Vector3d anchor, final float yawDelta) {
		float rad = (float) Math.toRadians(-yawDelta);
		Vector3d current = state.current().yRot(rad).add(anchor);
		Vector3d previous = state.previous().yRot(rad).add(anchor);
		this.xCloak = current.x;
		this.yCloak = current.y;
		this.zCloak = current.z;
		this.xCloakO = previous.x;
		this.yCloakO = previous.y;
		this.zCloakO = previous.z;
		this.walkDist = state.walk();
		this.walkDistO = state.oldWalk();
		this.bob = state.bob();
		this.oBob = state.oldBob();
	}
}
