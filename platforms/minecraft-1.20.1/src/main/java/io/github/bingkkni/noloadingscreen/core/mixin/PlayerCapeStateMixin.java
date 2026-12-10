package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.CapeState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Implements CapeState directly on Player for pre-Avatar Minecraft versions (1.18.2 - 1.20.1). */
@Mixin(Player.class)
public abstract class PlayerCapeStateMixin extends Entity implements CapeState {
	@Shadow public double xCloak;
	@Shadow public double yCloak;
	@Shadow public double zCloak;
	@Shadow public double xCloakO;
	@Shadow public double yCloakO;
	@Shadow public double zCloakO;
	@Shadow public float bob;
	@Shadow public float oBob;

	protected PlayerCapeStateMixin(final EntityType<?> entityType, final Level level) {
		super(entityType, level);
	}

	@Override
	public Snapshot nls$capture(final Vec3 anchor) {
		return new Snapshot(
			new Vec3(this.xCloak, this.yCloak, this.zCloak).subtract(anchor),
			new Vec3(this.xCloakO, this.yCloakO, this.zCloakO).subtract(anchor),
			this.walkDist,
			this.walkDistO,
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
		this.walkDist = state.walk();
		this.walkDistO = state.oldWalk();
		this.bob = state.bob();
		this.oBob = state.oldBob();
	}
}
