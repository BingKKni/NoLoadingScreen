package io.github.bingkkni.noloadingscreen.core.platform;

import java.util.ArrayDeque;
import java.util.Arrays;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;

/** 可复用的零分配 JOML Matrix4fStack 深度与数值快照池。 */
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

	// 从线程局部池获取并捕获当前矩阵栈
	public static MatrixStackSnapshot acquire(final Matrix4fStack stack) {
		ArrayDeque<MatrixStackSnapshot> pool = POOL.get();
		MatrixStackSnapshot snapshot = pool.pollLast();
		if (snapshot == null) snapshot = new MatrixStackSnapshot();
		snapshot.capture(stack);
		return snapshot;
	}

	// 归还快照实例至线程局部池
	public void release() {
		ArrayDeque<MatrixStackSnapshot> pool = POOL.get();
		if (pool.size() < MAX_POOL_SIZE) pool.addLast(this);
	}

	// 逐层弹出记录整条矩阵栈，随后原样压回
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

	// 清空并将目标矩阵栈恢复至快照深度与内容
	public void restore(final Matrix4fStack stack) {
		stack.clear().set(this.levels[this.depth - 1]);
		for (int i = this.depth - 2; i >= 0; i--) {
			stack.pushMatrix().set(this.levels[i]);
		}
	}
}
