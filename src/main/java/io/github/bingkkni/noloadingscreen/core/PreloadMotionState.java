package io.github.bingkkni.noloadingscreen.core;

/** Immutable client/server motion, pose, and look snapshot across preload promotion (Java 8 compatible). */
public final class PreloadMotionState {
	public final String dimensionId;
	public final double x;
	public final double y;
	public final double z;
	public final double oldX;
	public final double oldY;
	public final double oldZ;
	public final double vx;
	public final double vy;
	public final double vz;
	public final float yRot;
	public final float xRot;
	public final float bob;
	public final float oBob;
	public final float xBob;
	public final float yBob;
	public final float xBobO;
	public final float yBobO;
	public final boolean sprinting;
	public final boolean crouching;
	public final boolean onGround;
	public final boolean mayFly;
	public final boolean flying;
	public final boolean movementAllowed;

	public PreloadMotionState(
		final String dimensionId,
		final double x,
		final double y,
		final double z,
		final double oldX,
		final double oldY,
		final double oldZ,
		final double vx,
		final double vy,
		final double vz,
		final float yRot,
		final float xRot,
		final float bob,
		final float oBob,
		final float xBob,
		final float yBob,
		final float xBobO,
		final float yBobO,
		final boolean sprinting,
		final boolean crouching,
		final boolean onGround,
		final boolean mayFly,
		final boolean flying,
		final boolean movementAllowed
	) {
		this.dimensionId = dimensionId;
		this.x = x;
		this.y = y;
		this.z = z;
		this.oldX = oldX;
		this.oldY = oldY;
		this.oldZ = oldZ;
		this.vx = vx;
		this.vy = vy;
		this.vz = vz;
		this.yRot = yRot;
		this.xRot = xRot;
		this.bob = bob;
		this.oBob = oBob;
		this.xBob = xBob;
		this.yBob = yBob;
		this.xBobO = xBobO;
		this.yBobO = yBobO;
		this.sprinting = sprinting;
		this.crouching = crouching;
		this.onGround = onGround;
		this.mayFly = mayFly;
		this.flying = flying;
		this.movementAllowed = movementAllowed;
	}

	public boolean isFinite() {
		return Double.isFinite(this.x)
			&& Double.isFinite(this.y)
			&& Double.isFinite(this.z)
			&& Double.isFinite(this.vx)
			&& Double.isFinite(this.vy)
			&& Double.isFinite(this.vz)
			&& Float.isFinite(this.yRot)
			&& Float.isFinite(this.xRot);
	}
}
