package io.github.bingkkni.noloadingscreen.core.platform;

/** 内部渲染器帧中断回滚契约，仅在占位帧失败时调用。 */
public interface FrameAbort {
	void nls$abortFrame();
}
