package io.github.bingkkni.noloadingscreen.core.platform;

import java.util.ArrayDeque;
import java.util.Arrays;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;

/** 可复用的 JOML Matrix4fStack 零分配快照，保存矩阵值与栈深度。 */
public final class MatrixStackSnapshot {
	private static final int MAX_POOL_SIZE = 4;
	private static final ThreadLocal<ArrayDeque<MatrixStackSnapshot>> POOL =
		ThreadLocal.withInitial(() -> new ArrayDeque<>(MAX_POOL_SIZE));

	private final Matrix4fStack baseProbe = new Matrix4fStack(1);
	private Matrix4f[] levels = new Matrix4f[4];
	private int depth;

	public MatrixStackSnapshot(final Matrix4fStack stack) {
		capture(stack);
	}

	private MatrixStackSnapshot() {}

	// 从线程局部池获取实例并采集当前矩阵栈
	public static MatrixStackSnapshot acquire(final Matrix4fStack stack) {
		ArrayDeque<MatrixStackSnapshot> pool = POOL.get();
		MatrixStackSnapshot snapshot = pool.pollLast();
		if (snapshot == null) snapshot = new MatrixStackSnapshot();
		snapshot.capture(stack);
		return snapshot;
	}

	// 归还实例到线程局部池
	public void release() {
		ArrayDeque<MatrixStackSnapshot> pool = POOL.get();
		if (pool.size() < MAX_POOL_SIZE) pool.addLast(this);
	}

	// 逐层弹栈记录全部矩阵后再压回原栈
	private void capture(final Matrix4fStack stack) {
		this.depth = 0;
		while (true) {
			if (this.depth == this.levels.length) {
				this.levels = Arrays.copyOf(this.levels, this.levels.length * 2);
			}
			Matrix4f slot = this.levels[this.depth];
			if (slot == null) {
				slot = new Matrix4f();
				this.levels[this.depth] = slot;
			}
			slot.set(stack);
			this.depth++;
			this.baseProbe.set(stack);
			if (stack.equals(this.baseProbe)) break;
			stack.popMatrix();
		}
		for (int i = this.depth - 2; i >= 0; i--) {
			stack.pushMatrix().set(this.levels[i]);
		}
	}

	// 将矩阵栈还原为快照记录的深度与各层矩阵
	public void restore(final Matrix4fStack stack) {
		stack.clear().set(this.levels[this.depth - 1]);
		for (int i = this.depth - 2; i >= 0; i--) {
			stack.pushMatrix().set(this.levels[i]);
		}
	}
}
