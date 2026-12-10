package io.github.bingkkni.noloadingscreen.smoke;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import net.minecraft.client.Minecraft;

/** Exercises transformed callbacks with no real player, including nesting and exceptional cleanup. */
public final class MouseCallbackSmoke {
	private MouseCallbackSmoke() {}

	public static boolean verify(final Minecraft client) throws Exception {
		if (!PlaceholderWorld.isPromotable() || client.level != null || client.player != null
			|| client.screen != null || client.getOverlay() != null) return false;
		Object gameMode = client.gameMode;
		Method press = client.mouseHandler.getClass().getDeclaredMethod("onPress", long.class, int.class, int.class, int.class);
		press.setAccessible(true);
		long window = client.getWindow().getWindow();
		buttons(client, press, window);
		for (String name : new String[] {"onScroll", "onMove"}) {
			Method callback = client.mouseHandler.getClass().getDeclaredMethod(name, long.class, double.class, double.class);
			callback.setAccessible(true);
			callback.invoke(client.mouseHandler, window, 0.0, 0.0);
		}
		checkUnbound(client, gameMode);

		Method wrapper = Arrays.stream(client.mouseHandler.getClass().getDeclaredMethods())
			.filter(method -> method.getName().contains("nls$bindPlaceholderButton"))
			.findFirst().orElseThrow(() -> new AssertionError("Missing placeholder button wrapper"));
		wrapper.setAccessible(true);
		RuntimeException expected = new IllegalStateException("Expected mouse callback failure");
		Operation<Void> failure = args -> {
			if (!PlaceholderWorld.owns(client.player)) throw new AssertionError("Mouse callback ran unbound");
			throw expected;
		};
		verifyFailure(client, wrapper, window, failure, expected);
		checkUnbound(client, gameMode);

		if (!PlaceholderWorld.bind()) throw new AssertionError("Could not bind nested mouse owner");
		try {
			Object player = client.player;
			Object level = client.level;
			Object boundMode = client.gameMode;
			buttons(client, press, window);
			verifyFailure(client, wrapper, window, failure, expected);
			if (client.player != player || client.level != level || client.gameMode != boundMode) {
				throw new AssertionError("Nested mouse callback released the outer owner");
			}
		} finally {
			PlaceholderWorld.unbind();
		}
		checkUnbound(client, gameMode);
		while (client.options.keyAttack.consumeClick()) {}
		while (client.options.keyUse.consumeClick()) {}
		while (client.options.keyPickItem.consumeClick()) {}
		NoLoadingScreen.LOGGER.info("[world-gpu] Unbound, nested, and exceptional mouse callbacks passed");
		return true;
	}

	private static void buttons(final Minecraft client, final Method press, final long window) throws Exception {
		for (int button = 0; button < 3; button++) {
			press.invoke(client.mouseHandler, window, button, 1, 0);
			press.invoke(client.mouseHandler, window, button, 0, 0);
		}
	}

	private static void verifyFailure(final Minecraft client, final Method wrapper, final long window,
		final Operation<Void> failure, final RuntimeException expected) throws Exception {
		try {
			wrapper.invoke(client.mouseHandler, window, 0, 1, 0, failure);
			throw new AssertionError("Mouse callback swallowed the original failure");
		} catch (InvocationTargetException thrown) {
			if (thrown.getCause() != expected) throw thrown;
		}
	}

	private static void checkUnbound(final Minecraft client, final Object gameMode) {
		if (client.level != null || client.player != null || client.gameMode != gameMode) {
			throw new AssertionError("Mouse callback leaked placeholder ownership");
		}
	}
}
