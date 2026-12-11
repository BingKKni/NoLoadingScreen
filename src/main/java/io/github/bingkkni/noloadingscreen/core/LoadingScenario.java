package io.github.bingkkni.noloadingscreen.core;

/** Latched loading scenario governing the active transition from start to completion. */
public enum LoadingScenario {
	NONE,
	SINGLEPLAYER_LOAD_WORLD,
	SINGLEPLAYER_CREATE_WORLD,
	SINGLEPLAYER_NEW_DIMENSION,
	SINGLEPLAYER_SAVE_WORLD,
	MULTIPLAYER_JOIN_SERVER,
	MULTIPLAYER_LOAD_NEW_WORLD;

	public boolean isSingleplayerWorldLoad() {
		return this == SINGLEPLAYER_LOAD_WORLD || this == SINGLEPLAYER_CREATE_WORLD;
	}
}
