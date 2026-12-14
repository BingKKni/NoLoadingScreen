package io.github.bingkkni.noloadingscreen.core;

/** 由 ClientLevel 实现，用于冲刷或永久退役占位世界光照任务队列。 */
public interface RetainedLightQueue {
	void nls$retireLightQueue();

	default void nls$flushLightQueue() {}
}
