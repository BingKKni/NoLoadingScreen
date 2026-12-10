package io.github.bingkkni.noloadingscreen.compat;

import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.util.Optional;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Probes public APIs of optional third-party mods using Log4j2 on Minecraft 1.16.5. */
final class CompatibilityProbe {
	static final Logger LOGGER = LogManager.getLogger("NoLoadingScreen");

	private CompatibilityProbe() {}

	static boolean isModLoaded(final String modId) {
		return LoaderServices.isModLoaded(modId);
	}

	static Optional<String> modVersion(final String modId) {
		return LoaderServices.modVersion(modId);
	}

	static String describeVersion(final String modId) {
		return modVersion(modId).orElse("unknown");
	}

	static Method requireMethod(
		final Class<?> owner,
		final String name,
		final Class<?> returnType,
		final Class<?>... parameterTypes
	) throws NoSuchMethodException {
		Method method = owner.getMethod(name, parameterTypes);
		if (!returnType.isAssignableFrom(method.getReturnType())) {
			throw new NoSuchMethodException(
				owner.getName() + "#" + name + " returned " + method.getReturnType().getName()
					+ ", expected assignable to " + returnType.getName()
			);
		}
		return method;
	}

	static Method requireVoidMethod(
		final Class<?> owner,
		final String name,
		final Class<?>... parameterTypes
	) throws NoSuchMethodException {
		Method method = owner.getMethod(name, parameterTypes);
		if (method.getReturnType() != void.class) {
			throw new NoSuchMethodException(
				owner.getName() + "#" + name + " returned " + method.getReturnType().getName() + ", expected void"
			);
		}
		return method;
	}

	static MethodHandle unreflectPublic(final Method method) throws IllegalAccessException {
		return MethodHandles.publicLookup().unreflect(method);
	}
}
