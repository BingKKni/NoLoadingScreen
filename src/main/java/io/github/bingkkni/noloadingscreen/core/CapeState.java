package io.github.bingkkni.noloadingscreen.core;

import net.minecraft.world.phys.Vec3;

/** Visual state only. Positions are relative to the player, never server coordinates. */
public interface CapeState {
	final class Snapshot {
		private final Vec3 current;
		private final Vec3 previous;
		private final float walk;
		private final float oldWalk;
		private final float bob;
		private final float oldBob;

		public Snapshot(
			final Vec3 current, final Vec3 previous,
			final float walk, final float oldWalk, final float bob, final float oldBob
		) {
			this.current = current;
			this.previous = previous;
			this.walk = walk;
			this.oldWalk = oldWalk;
			this.bob = bob;
			this.oldBob = oldBob;
		}

		public Vec3 current() { return this.current; }
		public Vec3 previous() { return this.previous; }
		public float walk() { return this.walk; }
		public float oldWalk() { return this.oldWalk; }
		public float bob() { return this.bob; }
		public float oldBob() { return this.oldBob; }
	}

	Snapshot nls$capture(Vec3 anchor);
	void nls$restore(Snapshot state, Vec3 anchor, float yawDelta);
}
