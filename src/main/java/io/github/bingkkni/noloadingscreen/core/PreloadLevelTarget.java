package io.github.bingkkni.noloadingscreen.core;

import net.minecraft.client.multiplayer.ClientLevel;

/** 供合成占位监听器直接绑定目标 ClientLevel。 */
public interface PreloadLevelTarget {
	void nls$bindLevel(ClientLevel level);
}
