package io.github.bingkkni.noloadingscreen.core.platform;

/** 请求在常规网络 tick 内补发一次完整玩家位置与朝向包。 */
public interface PlayerPositionSync {
	void nls$requestPositionSync();
}
