package io.github.bingkkni.noloadingscreen.core;

/** Implemented by ClientLevel; retirement lasts for this disposable world's entire lifetime. */
public interface RetainedLightQueue {
	void nls$retireLightQueue();

	default void nls$flushLightQueue() {}
}
