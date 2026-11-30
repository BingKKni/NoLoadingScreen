package io.github.bingkkni.noloadingscreen.core;

/** Runs cleanup actions independently and logs any aggregated failures on close. */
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
