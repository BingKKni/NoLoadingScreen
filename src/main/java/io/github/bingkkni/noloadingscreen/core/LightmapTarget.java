package io.github.bingkkni.noloadingscreen.core;

/** Allows 26.x platforms to tick the lightmap extractor during placeholder setup and camera ticks. */
public interface LightmapTarget {
	void nls$tickLightmap();
}
