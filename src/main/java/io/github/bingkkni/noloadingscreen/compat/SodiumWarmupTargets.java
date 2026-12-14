package io.github.bingkkni.noloadingscreen.compat;

import java.util.function.Predicate;

/** 兼容旧版 Sodium 及其分支不同的区块渲染类路径。 */
final class SodiumWarmupTargets {
	private static final String CLIENT = "me.jellysquid.mods.sodium.client.";
	private static final String CHUNK = CLIENT + "render.chunk.";

	private SodiumWarmupTargets() {}

	static boolean hasClass(final String name) {
		try {
			Class.forName(name, false, SodiumWarmupTargets.class.getClassLoader());
			return true;
		} catch (ClassNotFoundException | LinkageError | SecurityException unavailable) {
			return false;
		}
	}

	static String[] legacy(final Predicate<String> available) {
		return new String[] {
			firstAvailable(available, CHUNK + "RenderSectionManager", CHUNK + "ChunkRenderManager"),
			firstAvailable(available, CHUNK + "compile.ChunkBuildContext", CLIENT + "gl.compile.ChunkBuildContext",
				CHUNK + "compile.ChunkBuilder"),
			firstAvailable(available, CHUNK + "compile.pipeline.BlockRenderCache", CLIENT + "render.pipeline.ChunkRenderCache")
		};
	}

	private static String firstAvailable(final Predicate<String> available, final String... names) {
		for (String name : names) {
			if (available.test(name)) return name;
		}
		// 全部缺失时保留默认类名以便预热日志统计
		return names[0];
	}
}
