package io.github.bingkkni.noloadingscreen.verification;

import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderRegistries;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sun.misc.Unsafe;

/** Default-check guard regression; full mapped disconnect/event/wait execution is in GPU smoke. */
public final class DisconnectHandoffPolicyVerification {
	public static void run() throws Exception {
		Minecraft client = Minecraft.getInstance();
		Field access = Unsafe.class.getDeclaredField("theUnsafe"); access.setAccessible(true);
		Unsafe unsafe = (Unsafe) access.get(null);
		ClientLevel outgoing = (ClientLevel) unsafe.allocateInstance(ClientLevel.class);
		LocalPlayer player = (LocalPlayer) unsafe.allocateInstance(LocalPlayer.class);
		Object previousLoading = field(PlaceholderRegistries.class, "loading").get(null);
		int previousFailures = field(PlaceholderWorld.class, "renderFailures").getInt(null);
		field(PlaceholderRegistries.class, "loading").set(null, CompletableFuture.completedFuture(null));
		field(PlaceholderWorld.class, "renderFailures").setInt(null, 3);
		try {
			for (boolean enabled : new boolean[]{false, true}) {
				NoLoadingScreenConfig.get().enabled = enabled;
				client.level = outgoing; client.player = player;
				invoke(client, "nls$showSavingWorld");
				check(client.level == (enabled ? null : outgoing) && client.player == (enabled ? null : player),
					"Saving host must relinquish LIVE fields only when enabled");
				check(!SavingWorldView.retainingScene() && !LoadingWaitLoop.active(), "Failed saving adoption starts no clock");
			}
			client.level = outgoing; client.player = player;
			invoke(client, "nls$savingFinished");
			check(client.level == outgoing && client.player == player, "Explicit exit keeps vanilla pointer ordering");
		} finally {
			client.level = null; client.player = null;
			NoLoadingScreenConfig.get().enabled = true;
			SavingWorldView.finish();
			field(PlaceholderRegistries.class, "loading").set(null, previousLoading);
			field(PlaceholderWorld.class, "renderFailures").setInt(null, previousFailures);
		}
		System.out.println("DisconnectHandoffPolicyVerification: live-pointer disabled/refusal assertions passed");
	}

	private static void invoke(Minecraft client, String name) throws Exception {
		Method hook = Arrays.stream(Minecraft.class.getDeclaredMethods()).filter(m -> !m.isSynthetic() && m.getName().contains(name)).findFirst().orElseThrow();
		hook.setAccessible(true);
		Object[] args = new Object[hook.getParameterCount()];
		args[0] = new TitleScreen();
		Arrays.fill(args, 1, args.length - 1, false);
		args[args.length - 1] = new CallbackInfo("disconnect", false);
		hook.invoke(client, args);
	}

	private static Field field(Class<?> type, String name) throws Exception { Field f = type.getDeclaredField(name); f.setAccessible(true); return f; }
	private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
