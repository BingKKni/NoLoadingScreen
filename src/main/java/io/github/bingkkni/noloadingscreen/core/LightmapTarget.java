package io.github.bingkkni.noloadingscreen.core;

/** 供 26.x 平台在占位初始化与相机刻更新时推进光照图提取器。 */
public interface LightmapTarget {
	void nls$tickLightmap();
}
