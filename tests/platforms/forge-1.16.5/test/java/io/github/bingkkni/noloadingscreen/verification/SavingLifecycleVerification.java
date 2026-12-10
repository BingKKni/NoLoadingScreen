package io.github.bingkkni.noloadingscreen.verification;

import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import java.lang.reflect.Field;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.world.ClientWorld;
import sun.misc.Unsafe;

/** Calls the transformed teardown, including its injected failure, on native Java 8. */
public final class SavingLifecycleVerification {
	private static final RuntimeException FAILURE = new IllegalStateException("Injected save teardown failure");
	private static boolean armed;
	private static boolean reached;
	private static boolean exceptional;
	private static NoLoadingScreenConfig loadingPolicy;
	private static int assertions;

	private SavingLifecycleVerification() {}

	public static void run() throws Exception {
		check("1.8".equals(System.getProperty("java.specification.version")), "Native Java 8 required");
		Object previousClient = field(Minecraft.class, "instance").get(null);
		Object previousConfig = field(NoLoadingScreenConfig.class, "instance").get(null);
		Minecraft client = allocate(Minecraft.class);
		field(Minecraft.class, "instance").set(null, client);
		try {
			for (boolean fail : new boolean[]{false, true}) {
				NoLoadingScreenConfig requested = new NoLoadingScreenConfig();
				requested.enabled = false;
				field(NoLoadingScreenConfig.class, "instance").set(null, requested);
				exceptional = fail;
				reached = false;
				armed = true;
				try {
					client.clearLevel((Screen) null);
					check(!fail, "Exceptional teardown must propagate its failure");
				} catch (RuntimeException failure) {
					check(fail && failure == FAILURE, "Teardown preserves the original exception by identity");
				} finally {
					armed = false;
				}
				check(reached, "The actual teardown body ran after saving capture");
				check(!SavingWorldView.pending() && !SavingWorldView.saving() && !LoadingWaitLoop.active(),
					"Normal and exceptional exits release retained save ownership and clock");
				check(field(Minecraft.class, "nls$savingDetachedLevel").get(client) == null
					&& field(Minecraft.class, "nls$savingDetachedPlayer").get(client) == null,
					"Normal and exceptional exits release detached references");
				check(NoLoadingScreenConfig.transitionActive() && NoLoadingScreenConfig.effective() == loadingPolicy
					&& NoLoadingScreenConfig.effective().enabled,
					"Save cleanup preserves the independently started loading snapshot");
				NoLoadingScreenConfig.endTransition();
				check(NoLoadingScreenConfig.effective() == requested,
					"Ending loading cannot reveal a leaked save policy");
			}
		} finally {
			armed = false;
			SavingWorldView.finish();
			NoLoadingScreen.onDisconnected();
			field(Minecraft.class, "instance").set(null, previousClient);
			field(NoLoadingScreenConfig.class, "instance").set(null, previousConfig);
		}
		System.out.println("SavingLifecycleVerification PASSED: " + assertions + " assertions on Java " + System.getProperty("java.version"));
	}

	/** Returns true to stop the remaining teardown in the successful headless fixture. */
	public static boolean afterCapture(final Minecraft client) throws Exception {
		if (!armed) return false;
		reached = true;
		NoLoadingScreenConfig savePolicy = (NoLoadingScreenConfig) field(NoLoadingScreenConfig.class, "saving").get(null);
		check(savePolicy != null && !savePolicy.enabled, "Wrapper captured disabled saving before the method body");
		// Model ownership after scene installation without attaching graphics engines.
		field(SavingWorldView.class, "outgoing").set(null,
			allocate(Class.forName("io.github.bingkkni.noloadingscreen.core.OutgoingWorld")));
		field(SavingWorldView.class, "ownsPlaceholder").setBoolean(null, true);
		LoadingWaitLoop.begin();
		field(Minecraft.class, "nls$savingDetachedLevel").set(client, allocate(ClientWorld.class));
		field(Minecraft.class, "nls$savingDetachedPlayer").set(client, allocate(ClientPlayerEntity.class));
		NoLoadingScreenConfig.get().enabled = true;
		NoLoadingScreenConfig.beginTransition();
		loadingPolicy = NoLoadingScreenConfig.effective();
		NoLoadingScreenConfig.get().enabled = false;
		if (exceptional) throw FAILURE;
		return true;
	}

	private static Field field(final Class<?> type, final String name) throws Exception {
		Field field;
		if (type == Minecraft.class && "instance".equals(name)) {
			field = null;
			for (Field candidate : type.getDeclaredFields()) {
				if (candidate.getType() == Minecraft.class && java.lang.reflect.Modifier.isStatic(candidate.getModifiers())) {
					if (field != null) throw new AssertionError("Ambiguous Minecraft singleton");
					field = candidate;
				}
			}
			if (field == null) throw new AssertionError("Missing Minecraft singleton");
		} else {
			field = type.getDeclaredField(name);
		}
		field.setAccessible(true);
		return field;
	}

	private static <T> T allocate(final Class<T> type) throws Exception {
		return type.cast(((Unsafe) field(Unsafe.class, "theUnsafe").get(null)).allocateInstance(type));
	}

	private static void check(final boolean condition, final String message) {
		assertions++;
		if (!condition) throw new AssertionError(message);
	}
}
