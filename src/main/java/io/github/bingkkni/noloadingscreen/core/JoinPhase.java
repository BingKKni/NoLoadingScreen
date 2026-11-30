package io.github.bingkkni.noloadingscreen.core;

/** Client loading phases tracked during singleplayer entry and multiplayer transfers. */
public enum JoinPhase {
	NONE("none"),
	/** Preparing singleplayer world resources before the integrated server boots. */
	PREPARING_RESOURCES("preparingResources"),
	/** Waiting for the integrated server to start. */
	SERVER_BOOT("serverBoot"),
	/** Synchronising registries, tags and resource packs during server configuration. */
	CONFIGURING("configuring"),
	/** Configuration complete; waiting for the login world payload. */
	WAITING_WORLD("waitingWorld"),
	/** Receiving level and chunk data. */
	RECEIVING_CHUNKS("receivingChunks");

	private final String name;

	JoinPhase(final String name) {
		this.name = name;
	}

	public String translationKey() {
		return "noloadingscreen.phase." + this.name;
	}
}
