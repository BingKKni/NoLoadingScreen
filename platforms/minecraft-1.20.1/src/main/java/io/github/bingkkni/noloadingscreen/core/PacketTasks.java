package io.github.bingkkni.noloadingscreen.core;

/** Wraps clientbound packet runnables queued onto the render thread so packet and generic task budgets stay separate. */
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
