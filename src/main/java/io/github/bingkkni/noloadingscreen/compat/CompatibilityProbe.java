package io.github.bingkkni.noloadingscreen.compat;

import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 探测可选第三方模组的公开 API 并记录回退日志。 */
final class CompatibilityProbe {
	static final Logger LOGGER = LoggerFactory.getLogger("NoLoadingScreen");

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

	// 校验公开方法存在且返回值兼容目标类型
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

	// 校验公开方法存在且返回 void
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

	// 仅绑定公开 API 的 MethodHandle
	static MethodHandle unreflectPublic(final Method method) throws IllegalAccessException {
		return MethodHandles.publicLookup().unreflect(method);
	}
}
