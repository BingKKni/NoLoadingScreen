package io.github.bingkkni.noloadingscreen.core;

/** 独立执行多步资源释放，关闭时汇总记录异常。 */
public final class CleanupTasks implements AutoCloseable {
	private Throwable failure;

	public void run(final Runnable action) {
		try {
			action.run();
		} catch (Throwable error) {
			if (failure == null) failure = error;
			else if (failure != error) failure.addSuppressed(error);
		}
	}

	@Override
	public void close() {
		if (failure != null) {
			NoLoadingScreen.LOGGER.warn("Could not fully release placeholder resources", failure);
		}
	}
}
