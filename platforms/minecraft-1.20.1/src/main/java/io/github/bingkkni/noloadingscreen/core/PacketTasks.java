package io.github.bingkkni.noloadingscreen.core;

/** 包装主线程数据包队列任务，与普通客户端任务分账计算帧预算。 */
public final class PacketTasks {
	private PacketTasks() {}

	private static final class PacketTask implements Runnable {
		private final Runnable delegate;

		private PacketTask(final Runnable delegate) {
			this.delegate = delegate;
		}

		@Override
		public void run() {
			this.delegate.run();
		}
	}

	public static Runnable wrap(final Runnable delegate) {
		return new PacketTask(delegate);
	}

	public static boolean isPacketTask(final Runnable runnable) {
		return runnable instanceof PacketTask;
	}
}
