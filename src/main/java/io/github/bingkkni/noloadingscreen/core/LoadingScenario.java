package io.github.bingkkni.noloadingscreen.core;

/** 贯穿单次世界切换或加载流程的锁存场景类型。 */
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
