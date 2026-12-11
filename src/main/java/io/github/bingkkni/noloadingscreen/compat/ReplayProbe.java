package io.github.bingkkni.noloadingscreen.compat;

import io.github.bingkkni.noloadingscreen.compat.mixin.ReplayConnectionAccessor;
import io.netty.channel.Channel;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Resolves optional public APIs without initializing the peer mod during discovery. */
final class ReplayProbe {
	static final String FLASHBACK_ID = "flashback";
	private static final String[] REPLAY_IDS = {"replaymod", "reforgedplay", "reforgedplaymod"};
	private static final String REPLAY_API = "com.replaymod.replay.ReplayModReplay";
	private static final String FLASHBACK_API = "com.moulberry.flashback.Flashback";

	private final String replayId;
	private final boolean flashback;
	private final Check replayHandler;
	private final Check inReplay;
	private final Check replayServer;
	private final AtomicBoolean replayWarning = new AtomicBoolean();
	private final AtomicBoolean flashbackWarning = new AtomicBoolean();

	ReplayProbe(final String replayId, final boolean flashback, final ClassLoader loader) {
		this.replayId = replayId;
		this.flashback = flashback;
		this.replayHandler = replayId == null ? null : resolve(() -> {
			Class<?> owner = Class.forName(REPLAY_API, false, loader);
			Field field = owner.getField("instance");
			if (!Modifier.isStatic(field.getModifiers()) || !owner.isAssignableFrom(field.getType())) {
				throw new NoSuchFieldException(REPLAY_API + "#instance");
			}
			MethodHandle instance = MethodHandles.publicLookup().unreflectGetter(field);
			MethodHandle handler = CompatibilityProbe.unreflectPublic(
				CompatibilityProbe.requireMethod(owner, "getReplayHandler", Object.class));
			if (handler.type().parameterCount() != 1) throw new NoSuchMethodException(REPLAY_API + "#getReplayHandler");
			return () -> {
				Object mod = instance.invoke();
				return mod != null && handler.invoke(mod) != null;
			};
		});
		this.inReplay = flashback ? resolve(() -> {
			MethodHandle handle = flashbackMethod(loader, "isInReplay", boolean.class);
			return () -> (boolean) handle.invokeExact();
		}) : null;
		this.replayServer = flashback ? resolve(() -> {
			MethodHandle handle = flashbackMethod(loader, "getReplayServer", Object.class);
			return () -> handle.invoke() != null;
		}) : null;
	}

	static String loadedReplayId() {
		for (String id : REPLAY_IDS) {
			if (CompatibilityProbe.isModLoaded(id)) return id;
		}
		return null;
	}

	static boolean hasTypePrefix(final Object value, final String prefix) {
		if (value == null) return false;
		for (Class<?> type = value.getClass(); type != null; type = type.getSuperclass()) {
			if (type.getName().startsWith(prefix)) return true;
		}
		return false;
	}

	static boolean hasReplayPipeline(final Object connection) {
		if (!(connection instanceof ReplayConnectionAccessor)) return false;
		Channel channel = ((ReplayConnectionAccessor) connection).nls$replayChannel();
		return channel != null && (channel.pipeline().get("ReplayModReplay_packetHandler") != null
			|| channel.pipeline().get("ReplayModReplay_replaySender") != null);
	}

	boolean loaded() {
		return replayId != null || flashback;
	}

	boolean flashbackLoaded() {
		return flashback;
	}

	boolean active(final BooleanSupplier replayFallback, final BooleanSupplier flashbackFallback) {
		if (replayId != null) {
			int result = evaluate(replayHandler);
			if (result > 0 || result < 0 && fallback(replayId, replayWarning, replayFallback)) return true;
		}
		if (!flashback) return false;
		int state = evaluate(inReplay);
		if (state > 0) return true;
		int server = evaluate(replayServer);
		return server > 0 || state < 0 && server < 0 && fallback(FLASHBACK_ID, flashbackWarning, flashbackFallback);
	}

	private static MethodHandle flashbackMethod(final ClassLoader loader, final String name, final Class<?> type)
		throws ReflectiveOperationException {
		Class<?> owner = Class.forName(FLASHBACK_API, false, loader);
		MethodHandle handle = CompatibilityProbe.unreflectPublic(CompatibilityProbe.requireMethod(owner, name, type));
		if (handle.type().parameterCount() != 0) throw new NoSuchMethodException(FLASHBACK_API + "#" + name);
		return handle;
	}

	private static boolean fallback(final String id, final AtomicBoolean warning, final BooleanSupplier fallback) {
		if (warning.compareAndSet(false, true)) {
			CompatibilityProbe.LOGGER.warn("Replay playback API unavailable for {} ({}); using client heuristics. Update the mod or report this version if playback conflicts persist.",
				id, CompatibilityProbe.describeVersion(id));
		}
		return fallback.getAsBoolean();
	}

	private static Check resolve(final Resolver resolver) {
		try {
			return resolver.resolve();
		} catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
			return null;
		}
	}

	private static int evaluate(final Check check) {
		if (check == null) return -1;
		try {
			return check.active() ? 1 : 0;
		} catch (Throwable failure) {
			if (failure instanceof VirtualMachineError) throw (VirtualMachineError) failure;
			if (failure instanceof ThreadDeath) throw (ThreadDeath) failure;
			return -1;
		}
	}

	private interface Resolver {
		Check resolve() throws ReflectiveOperationException;
	}

	private interface Check {
		boolean active() throws Throwable;
	}
}
