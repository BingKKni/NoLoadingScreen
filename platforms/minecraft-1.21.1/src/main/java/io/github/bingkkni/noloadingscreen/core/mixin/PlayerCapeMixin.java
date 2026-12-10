package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.CapeState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Cloak, walkDist, and bob state reside directly on Player/Entity in 1.21.1. */
@Mixin(Player.class)
public abstract class PlayerCapeMixin extends LivingEntity implements CapeState {
	@Shadow public double xCloak, yCloak, zCloak, xCloakO, yCloakO, zCloakO;
	@Shadow public float bob, oBob;

	protected PlayerCapeMixin(final EntityType<? extends LivingEntity> type, final Level level) {
		super(type, level);
	}

	@Override
	public Snapshot nls$capture(final Vec3 anchor) {
		Entity self = this;
		return new Snapshot(
			new Vec3(this.xCloak, this.yCloak, this.zCloak).subtract(anchor),
			new Vec3(this.xCloakO, this.yCloakO, this.zCloakO).subtract(anchor),
			self.walkDist,
			self.walkDistO,
			this.bob,
			this.oBob
		);
	}

	@Override
	public void nls$restore(final Snapshot state, final Vec3 anchor, final float yawDelta) {
		Vec3 current = state.current().yRot((float) Math.toRadians(-yawDelta)).add(anchor);
		Vec3 previous = state.previous().yRot((float) Math.toRadians(-yawDelta)).add(anchor);
		this.xCloak = current.x;
		this.yCloak = current.y;
		this.zCloak = current.z;
		this.xCloakO = previous.x;
		this.yCloakO = previous.y;
		this.zCloakO = previous.z;
		Entity self = this;
		self.walkDist = state.walk();
		self.walkDistO = state.oldWalk();
		this.bob = state.bob();
		this.oBob = state.oldBob();
	}
}
