package io.github.bingkkni.noloadingscreen.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.Optional;
import net.minecraft.client.entity.player.ClientPlayerEntity;

/** Hands over WaveyCapes simulation state across player replacement via its public CapeHolder API. */
public final class WaveyCapesCompatibility {
	public static final String MOD_ID = "waveycapes";

	private static final class CapeApi {
		private final String holder;
		private final String simulation;

		private CapeApi(final String holder, final String simulation) {
			this.holder = holder;
			this.simulation = simulation;
		}
	}

	private static final CapeApi[] API_CANDIDATES = {
		new CapeApi(
			"dev.tr7zw.waveycapes.versionless.CapeHolder",
			"dev.tr7zw.waveycapes.versionless.sim.BasicSimulation"
		),
		new CapeApi(
			"dev.tr7zw.waveycapes.CapeHolder",
			"dev.tr7zw.waveycapes.sim.BasicSimulation"
		),
		new CapeApi(
			"dev.tr7zw.waveycapes.CapeHolder",
			"dev.tr7zw.waveycapes.util.StickSimulation"
		)
	};

	private static boolean resolved;
	private static boolean failed;
	private static Class<?> holder;
	private static MethodHandle get;
	private static MethodHandle set;

	private WaveyCapesCompatibility() {}

	public static boolean enabled() {
		return CompatibilityProbe.isModLoaded(MOD_ID);
	}

	private static boolean ensureResolved() {
		if (resolved) return !failed;
		resolved = true;
		Optional<String> version = CompatibilityProbe.modVersion(MOD_ID);
		if (!version.isPresent()) {
			failed = true;
			return false;
		}
		Throwable lastError = null;
		for (CapeApi api : API_CANDIDATES) {
			try {
				Class<?> holderType = Class.forName(api.holder);
				Class<?> simulationType = Class.forName(api.simulation);
				Method getMethod = CompatibilityProbe.requireMethod(holderType, "getSimulation", simulationType);
				Method setMethod = CompatibilityProbe.requireVoidMethod(holderType, "setSimulation", simulationType);
				if (!holderType.isAssignableFrom(ClientPlayerEntity.class)) {
					throw new IllegalStateException(api.holder + " is not implemented by ClientPlayerEntity");
				}
				MethodHandle getHandle = CompatibilityProbe.unreflectPublic(getMethod)
					.asType(MethodType.methodType(Object.class, Object.class));
				MethodHandle setHandle = CompatibilityProbe.unreflectPublic(setMethod)
					.asType(MethodType.methodType(void.class, Object.class, Object.class));
				holder = holderType;
				get = getHandle;
				set = setHandle;
				CompatibilityProbe.LOGGER.info(
					"Enabled WaveyCapes ({}) compatibility via {}#getSimulation/setSimulation",
					version.get(),
					api.holder
				);
				return true;
			} catch (ReflectiveOperationException | LinkageError | IllegalStateException error) {
				lastError = error;
			}
		}
		fail(
			"Could not locate WaveyCapes (" + version.get()
				+ ") CapeHolder simulation API; falling back to vanilla cape continuity",
			lastError
		);
		return false;
	}

	private static boolean available(final ClientPlayerEntity player) {
		return player != null && !failed && ensureResolved() && holder.isInstance(player);
	}

	public static Object capture(final ClientPlayerEntity player) {
		if (!available(player)) return null;
		try {
			return get.invokeExact((Object) player);
		} catch (Throwable error) {
			fail(
				"WaveyCapes (" + CompatibilityProbe.describeVersion(MOD_ID)
					+ ") cape capture failed; falling back to vanilla cape continuity",
				error
			);
			return null;
		}
	}

	public static void restore(final ClientPlayerEntity player, final Object simulation) {
		if (simulation == null || !available(player)) return;
		try {
			if (get.invokeExact((Object) player) == null) {
				set.invokeExact((Object) player, simulation);
			}
		} catch (Throwable error) {
			fail(
				"WaveyCapes (" + CompatibilityProbe.describeVersion(MOD_ID)
					+ ") cape restore failed; falling back to vanilla cape continuity",
				error
			);
		}
	}

	private static void fail(final String message, final Throwable error) {
		failed = true;
		holder = null;
		get = null;
		set = null;
		CompatibilityProbe.LOGGER.warn(message, error);
	}
}
