package io.github.bingkkni.noloadingscreen.core;

import net.minecraft.util.math.vector.Vector3d;

/** Visual cape/walk/bob state relative to the player, never server coordinates (1.16.5). */
public interface CapeState {
	final class Snapshot {
		private final Vector3d current;
		private final Vector3d previous;
		private final float walk;
		private final float oldWalk;
		private final float bob;
		private final float oldBob;

		public Snapshot(
			final Vector3d current,
			final Vector3d previous,
			final float walk,
			final float oldWalk,
			final float bob,
			final float oldBob
		) {
			this.current = current;
			this.previous = previous;
			this.walk = walk;
			this.oldWalk = oldWalk;
			this.bob = bob;
			this.oldBob = oldBob;
		}

		public Vector3d current() { return this.current; }
		public Vector3d previous() { return this.previous; }
		public float walk() { return this.walk; }
		public float oldWalk() { return this.oldWalk; }
		public float bob() { return this.bob; }
		public float oldBob() { return this.oldBob; }
	}

	Snapshot nls$capture(Vector3d anchor);

	void nls$restore(Snapshot state, Vector3d anchor, float yawDelta);
}
