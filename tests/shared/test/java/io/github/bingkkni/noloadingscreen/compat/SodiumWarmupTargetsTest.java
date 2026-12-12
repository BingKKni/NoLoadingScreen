package io.github.bingkkni.noloadingscreen.compat;

import java.util.Arrays;
import java.util.jar.JarFile;

public final class SodiumWarmupTargetsTest {
	private static final String CLIENT = "me.jellysquid.mods.sodium.client.";
	private static final String CHUNK = CLIENT + "render.chunk.";
	private static boolean initialized;

	private static final class Probe {
		static { initialized = true; }
	}

	public static void main(String[] args) throws Exception {
		if (!SodiumWarmupTargets.hasClass(Probe.class.getName()) || initialized
				|| SodiumWarmupTargets.hasClass(Probe.class.getName() + "Missing")) {
			throw new AssertionError("Expected non-initializing class detection");
		}
		String section = CHUNK + "RenderSectionManager";
		String cache = CLIENT + "render.pipeline.ChunkRenderCache";
		String builder = CHUNK + "compile.ChunkBuilder";
		String[] latest = {section, CHUNK + "compile.ChunkBuildContext", CHUNK + "compile.pipeline.BlockRenderCache"};
		String[] intermediate = {section, CLIENT + "gl.compile.ChunkBuildContext", cache};
		String[] oldest = {CHUNK + "ChunkRenderManager", builder, cache};
		check(oldest, SodiumWarmupTargets.legacy(Arrays.asList(oldest)::contains));
		check(intermediate, SodiumWarmupTargets.legacy(Arrays.asList(section, intermediate[1], builder, cache)::contains));
		check(latest, SodiumWarmupTargets.legacy(name -> true));
		check(latest, SodiumWarmupTargets.legacy(name -> false));
		check(new String[] {section, latest[1], cache}, SodiumWarmupTargets.legacy(cache::equals));

		// Optional local port jars exercise the same selection without a game classpath.
		for (String path : args) {
			try (JarFile jar = new JarFile(path)) {
				String[] targets = SodiumWarmupTargets.legacy(name -> jar.getEntry(name.replace('.', '/') + ".class") != null);
				if (Arrays.stream(targets).distinct().count() != 3) throw new AssertionError(path);
				for (String target : targets) {
					if (jar.getEntry(target.replace('.', '/') + ".class") == null) throw new AssertionError(path + ": " + target);
				}
				System.out.println(path + ": " + Arrays.toString(targets));
			}
		}
	}

	private static void check(String[] expected, String[] actual) {
		if (!Arrays.equals(expected, actual)) throw new AssertionError(Arrays.toString(actual));
	}
}
