package io.github.bingkkni.noloadingscreen.compat;

import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Requests EntityCulling's built-in visibility grace when the camera moves inside a retained scene. */
public final class EntityCullingCompatibility {
	public static final String MOD_ID = "entityculling";

	/** EntityCulling 1.11+ moved Cullable out of versionless.access; probe newest to oldest. */
	private static final String[] CULLABLE_CANDIDATES = {
		"dev.tr7zw.entityculling.access.Cullable",
		"dev.tr7zw.entityculling.versionless.access.Cullable"
	};

	private static boolean resolved;
	private static boolean failed;
	private static Class<?> cullable;
	private static MethodHandle timeout;

	private EntityCullingCompatibility() {}

	public static boolean enabled() {
		return CompatibilityProbe.isModLoaded(MOD_ID);
	}

	public static Optional<Class<?>> resolvedCullable() {
		return ensureResolved() ? Optional.of(cullable) : Optional.empty();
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
		for (String className : CULLABLE_CANDIDATES) {
			try {
				Class<?> candidate = Class.forName(className);
				Method method = CompatibilityProbe.requireVoidMethod(candidate, "setTimeout");
				if (!candidate.isAssignableFrom(Entity.class) && !candidate.isAssignableFrom(BlockEntity.class)) {
					throw new IllegalStateException(className + " is not implemented by Entity or BlockEntity");
				}
				MethodHandle handle = CompatibilityProbe.unreflectPublic(method)
					.asType(MethodType.methodType(void.class, Object.class));
				cullable = candidate;
				timeout = handle;
				CompatibilityProbe.LOGGER.info(
					"Enabled EntityCulling ({}) compatibility via {}#setTimeout()",
					version.get(),
					className
				);
				return true;
			} catch (ReflectiveOperationException | LinkageError | IllegalStateException error) {
				lastError = error;
			}
		}
		fail(
			"Could not locate EntityCulling (" + version.get() + ") Cullable#setTimeout() among "
				+ Arrays.toString(CULLABLE_CANDIDATES) + "; falling back to upstream culling",
			lastError
		);
		return false;
	}

	public static void prepareEntity(final Entity entity) {
		prepare(entity);
	}

	public static void prepareBlockEntity(final BlockEntity blockEntity) {
		prepare(blockEntity);
	}

	public static void prepare(final Object candidate) {
		// While the camera stays at the adopted viewpoint, cached occlusion results remain valid.
		if (failed || !PlaceholderWorld.retainsForRendering(candidate) || !PlaceholderWorld.viewMoved()) return;
		if (!ensureResolved()) return;
		if (cullable.isInstance(candidate)) {
			try {
				timeout.invokeExact(candidate);
			} catch (Throwable error) {
				fail(
					"EntityCulling (" + CompatibilityProbe.describeVersion(MOD_ID)
						+ ") visibility grace invocation failed; falling back to upstream culling",
					error
				);
			}
		}
	}

	private static void fail(final String message, final Throwable error) {
		failed = true;
		cullable = null;
		timeout = null;
		CompatibilityProbe.LOGGER.warn(message, error);
	}
}
