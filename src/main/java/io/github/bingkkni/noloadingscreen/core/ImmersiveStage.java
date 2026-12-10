package io.github.bingkkni.noloadingscreen.core;

/** Strict seven-stage progression for singleplayer immersive world loading. */
public enum ImmersiveStage {
	INACTIVE(0, "inactive"),
	STAGE_1_BLACK_VOID(1, "black_void"),
	STAGE_2_CLOUDS(2, "clouds"),
	STAGE_3_SKY(3, "sky"),
	STAGE_4_BIOME_SKY_COLOR(4, "biome_sky_color"),
	STAGE_5_FAR_CHUNKS(5, "far_chunks"),
	STAGE_6_NEAR_TERRAIN(6, "near_terrain"),
	STAGE_7_DECORATIONS_AND_ENTITIES(7, "decorations_and_entities");

	private final int order;
	private final String label;

	ImmersiveStage(final int order, final String label) {
		this.order = order;
		this.label = label;
	}

	public int order() {
		return this.order;
	}

	public String label() {
		return this.label;
	}
}
