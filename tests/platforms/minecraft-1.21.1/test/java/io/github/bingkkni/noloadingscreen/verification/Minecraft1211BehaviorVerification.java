package io.github.bingkkni.noloadingscreen.verification;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.LoadingScenario;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderConnection;
import io.github.bingkkni.noloadingscreen.core.PlaceholderRegistries;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.platform.MatrixStackSnapshot;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.LevelLoadStatusManager;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import sun.misc.Unsafe;

/** Headless behavioral verification for Minecraft 1.21.1 under CLIENT transformation. */
public final class Minecraft1211BehaviorVerification {
	private static final Unsafe UNSAFE = unsafe();
	private static int assertions;

	private Minecraft1211BehaviorVerification() {}

	public static void run() throws Exception {
		assertions = 0;
		Minecraft client = allocate(Minecraft.class);
		set(Minecraft.class, null, "instance", client);
		set(Minecraft.class, client, "gameThread", Thread.currentThread());
		set(Minecraft.class, client, "gui", allocate(Gui.class));
		set(Minecraft.class, client, "options", allocate(Options.class));

		NoLoadingScreenConfig config = new NoLoadingScreenConfig();
		set(NoLoadingScreenConfig.class, null, "instance", config);
		NoLoadingScreen.onDisconnected();

		verifyPlaceholderConnectionRetire();
		verifyJoinServerLifecycle(client, config);
		verifyBinding(client);
		verifyReadinessAndImmersiveGate(client, config);
		verifyScreenAndWaitScopes(client);
		verifyMatrixRollback();
		verifyOwnedFrameFailure(client);
		verifyRegistryDecoding();

		NoLoadingScreen.onDisconnected();
		System.out.println("Minecraft1211BehaviorVerification: " + assertions + " assertions passed");
	}

	private static void verifyPlaceholderConnectionRetire() throws Exception {
		PlaceholderConnection connection = new PlaceholderConnection();
		AtomicInteger disconnects = new AtomicInteger();
		PacketListener listener = new PacketListener() {
			@Override public PacketFlow flow() { return PacketFlow.CLIENTBOUND; }
			@Override public ConnectionProtocol protocol() { return ConnectionProtocol.PLAY; }
			@Override public void onDisconnect(final DisconnectionDetails details) { disconnects.incrementAndGet(); }
			@Override public boolean isAcceptingMessages() { return false; }
		};
		connection.retire(listener);
		check(disconnects.get() == 1, "PlaceholderConnection.retire invokes vanilla disconnect callback once");
		check(connection.getPacketListener() == null && get(Connection.class, connection, "channel") == null,
			"PlaceholderConnection.retire clears channel and listener in finally");
	}

	private static void verifyJoinServerLifecycle(final Minecraft client, final NoLoadingScreenConfig config) throws Exception {
		set(PlaceholderRegistries.class, null, "loading", CompletableFuture.completedFuture(null));
		ConnectScreen connect = allocate(ConnectScreen.class);
		config.joinServer = false;
		NoLoadingScreen.onScreenChanging(connect);
		check(!NoLoadingScreen.hidesConnectScreen(connect), "Join Server off preserves vanilla ConnectScreen");

		config.joinServer = true;
		NoLoadingScreen.onScreenChanging(connect);
		check(!NoLoadingScreen.acceleratesLoading(), "Repeated ConnectScreen retains its disabled entry policy");
		NoLoadingScreen.onLoginStart();
		check(!NoLoadingScreen.acceleratesLoading(), "Login cannot enable a disabled join halfway");
		NoLoadingScreen.onDisconnected();
		check(!NoLoadingScreenConfig.transitionActive(), "Cancel releases disabled join policy");
		NoLoadingScreen.onScreenChanging(connect);
		check(NoLoadingScreen.scenario() == LoadingScenario.MULTIPLAYER_JOIN_SERVER, "ConnectScreen enters MULTIPLAYER_JOIN_SERVER");
		check(NoLoadingScreen.hidesConnectScreen(connect), "Join Server on suppresses ConnectScreen");
		config.joinServer = false;
		config.enabled = false;
		check(NoLoadingScreen.hidesConnectScreen(connect) && NoLoadingScreen.acceleratesLoading(),
			"Master and join edits preserve the active accelerated connection");
		check(!NoLoadingScreen.canReleaseTerrain(), "Join Server keeps terrain gated until positioned player and chunk arrive");

		LocalPlayer unreadyPlayer = allocate(LocalPlayer.class);
		set(Entity.class, unreadyPlayer, "position", net.minecraft.world.phys.Vec3.ZERO);
		check(NoLoadingScreen.beforePlayerTick(unreadyPlayer), "Pre-ready Join Server gates LocalPlayer#tick()");

		NoLoadingScreen.onScreenChanging(allocate(TitleScreen.class));
		check(!NoLoadingScreen.hidesConnectScreen(connect) && NoLoadingScreen.scenario() == LoadingScenario.NONE,
			"Menu exit resets suppressed ConnectScreen cleanly");
		config.joinServer = false;
		config.enabled = true;
	}

	private static void verifyBinding(final Minecraft client) throws Exception {
		ClientLevel scene = allocate(ClientLevel.class);
		LocalPlayer player = allocate(LocalPlayer.class);
		MultiPlayerGameMode mode = allocate(MultiPlayerGameMode.class);
		ClientLevel originalLevel = allocate(ClientLevel.class);
		LocalPlayer originalPlayer = allocate(LocalPlayer.class);
		MultiPlayerGameMode originalMode = allocate(MultiPlayerGameMode.class);
		set(PlaceholderWorld.class, null, "installed", true);
		set(PlaceholderWorld.class, null, "level", scene);
		set(PlaceholderWorld.class, null, "player", player);
		set(PlaceholderWorld.class, null, "gameMode", mode);
		client.level = originalLevel;
		client.player = originalPlayer;
		client.gameMode = originalMode;
		check(!PlaceholderWorld.bind(), "Live world ownership is never stolen");
		client.level = null;
		check(PlaceholderWorld.bind(), "Outer bind installs scene");
		check(client.level == scene && client.player == player && client.gameMode == mode, "Three fields bind atomically");
		check(PlaceholderWorld.bind(), "Nested bind shares the same scene");
		PlaceholderWorld.unbind();
		check(client.player == player, "Nested unbind does not restore too soon");
		PlaceholderWorld.unbind();
		check(client.level == null && client.player == originalPlayer && client.gameMode == originalMode, "Outer unbind restores exact state");
		PlaceholderWorld.bind();
		PlaceholderWorld.bind();
		PlaceholderWorld.releaseAll();
		check(client.level == null && client.player == originalPlayer && client.gameMode == originalMode, "Tick leak recovery restores all bindings");
		set(PlaceholderWorld.class, null, "installed", false);
		set(PlaceholderWorld.class, null, "level", null);
		set(PlaceholderWorld.class, null, "player", null);
		set(PlaceholderWorld.class, null, "gameMode", null);
		client.player = null;
		client.gameMode = null;
	}

	private static void verifyReadinessAndImmersiveGate(final Minecraft client, final NoLoadingScreenConfig config) throws Exception {
		LocalPlayer player = allocate(TestPlayer.class);
		set(Entity.class, player, "blockPosition", BlockPos.ZERO);
		set(Entity.class, player, "position", net.minecraft.world.phys.Vec3.ZERO);
		ClientLevel level = allocate(TestLevel.class);
		LevelRenderer renderer = allocate(TestLevelRenderer.class);

		set(Minecraft.class, client, "isLocalServer", false);
		LevelLoadStatusManager remote = new LevelLoadStatusManager(player, level, renderer);
		remote.tick();
		check(!remote.levelReady(), "Remote multiplayer waits for player position and chunk");

		set(Minecraft.class, client, "isLocalServer", true);
		try {
			ImmersiveLoading.beginSession();
			LevelLoadStatusManager immersiveManager = new LevelLoadStatusManager(player, level, renderer);
			immersiveManager.loadingPacketsReceived();
			immersiveManager.tick();
			check(!immersiveManager.levelReady(), "Active ImmersiveLoading holds LevelLoadStatusManager readiness closed");
			check(NoLoadingScreen.beforePlayerTick(player), "Active ImmersiveLoading gates LocalPlayer#tick()");
			ImmersiveLoading.reset();

			LevelLoadStatusManager enabled = new LevelLoadStatusManager(player, level, renderer);
			check(!enabled.levelReady(), "Readiness starts closed");
			enabled.tick();
			check(enabled.levelReady(), "Enabled gate advances 1.21.1 LevelLoadStatusManager to LEVEL_READY");
			set(NoLoadingScreen.class, null, "levelReadySeen", false);
			check(enabled.levelReady() && !(boolean) get(NoLoadingScreen.class, null, "levelReadySeen"),
				"Readiness queries do not recursively notify the loading lifecycle");
			enabled.tick();
			check((boolean) get(NoLoadingScreen.class, null, "levelReadySeen"),
				"A completed readiness tick publishes the lifecycle notification");

			NoLoadingScreen.onDisconnected();
			config.enabled = false;
			LevelLoadStatusManager disabled = new LevelLoadStatusManager(player, level, renderer);
			disabled.tick();
			check(!disabled.levelReady(), "Disabled gate does not bypass WAITING_FOR_SERVER");
			config.enabled = true;
			NoLoadingScreen.onDisconnected();
		} finally {
			ImmersiveLoading.reset();
			set(Minecraft.class, client, "isLocalServer", false);
		}
	}

	private static void verifyScreenAndWaitScopes(final Minecraft client) throws Exception {
		AtomicInteger dispatched = new AtomicInteger();
		Operation<Void> vanilla = args -> { dispatched.incrementAndGet(); return null; };
		LoadingWaitLoop.dispatchInput(client, () -> { throw new AssertionError("Unscoped input ran inline"); }, vanilla);
		check(dispatched.get() == 1, "Normal input preserves original scheduling chain");
		set(LoadingWaitLoop.class, null, "pollingInput", true);
		try {
			LoadingWaitLoop.dispatchInput(client, dispatched::incrementAndGet, args -> { throw new AssertionError("Scoped input queued"); });
		} finally {
			set(LoadingWaitLoop.class, null, "pollingInput", false);
		}
		check(dispatched.get() == 2, "Only owned synchronous input poll dispatches inline");
		LoadingWaitLoop.begin();
		Object clock = get(LoadingWaitLoop.class, null, "clock");
		LoadingWaitLoop.begin();
		check(clock == get(LoadingWaitLoop.class, null, "clock"), "Nested waits retain interpolation clock");
		LoadingWaitLoop.end();
		check(LoadingWaitLoop.active(), "Nested wait end retains outer ownership");
		LoadingWaitLoop.end();
		check(!LoadingWaitLoop.active() && get(LoadingWaitLoop.class, null, "clock") == null, "Outer end releases clock");
	}

	private static void verifyOwnedFrameFailure(final Minecraft client) throws Exception {
		com.mojang.blaze3d.systems.RenderSystem.initRenderThread();
		RenderBuffers buffers = allocate(RenderBuffers.class);
		BufferSourceFixture source = allocate(BufferSourceFixture.class);
		set(RenderBuffers.class, buffers, "bufferSource", source);
		set(RenderBuffers.class, buffers, "crumblingBufferSource", source);
		set(Minecraft.class, client, "renderBuffers", buffers);
		set(Options.class, client.options, "keyAttack", allocate(KeyMapping.class));
		set(Options.class, client.options, "keyUse", allocate(KeyMapping.class));
		set(Options.class, client.options, "keyMappings", new KeyMapping[0]);
		GameRenderer renderer = allocate(GameRenderer.class);
		ClientLevel scene = allocate(ClientLevel.class);
		LocalPlayer player = allocate(LocalPlayer.class);
		MultiPlayerGameMode mode = allocate(MultiPlayerGameMode.class);
		ClientLevel incoming = allocate(ClientLevel.class);
		set(PlaceholderWorld.class, null, "installed", true);
		set(PlaceholderWorld.class, null, "level", scene);
		set(PlaceholderWorld.class, null, "player", player);
		set(PlaceholderWorld.class, null, "gameMode", mode);
		Matrix4fStack stack = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
		stack.clear().translation(3, 4, 5);
		Matrix4f matrix = new Matrix4f(stack);
		Method render = method(Minecraft.class, "nls$renderFrame");
		render.invoke(client, renderer, DeltaTracker.ZERO, false, (Operation<Void>) args -> {
			check(Boolean.TRUE.equals(args[2]), "Frame-only wait promotes only the renderer world/HUD flag");
			check(client.level == scene && client.player == player && client.gameMode == mode, "Owned renderer receives all three scene fields");
			stack.pushMatrix().rotateX(1);
			client.level = incoming;
			client.player = null;
			client.gameMode = null;
			throw new IllegalStateException("expected recoverable frame");
		});
		check(source.ends == 2, "Cleanup drains both shared buffer sources");
		check(stack.equals(matrix), "Failed frame restores matrix and stack depth");
		check(!PlaceholderWorld.active() && client.level == incoming && client.player == null && client.gameMode == null,
			"Failed-frame cleanup releases placeholder without stealing arriving ownership");
		client.level = null;
	}

	private static void verifyRegistryDecoding() throws Exception {
		var builtins = BuiltInRegistries.BLOCK;
		var originalHolder = builtins.getHolderOrThrow(Blocks.STONE.builtInRegistryHolder().key());
		Method load = PlaceholderRegistries.class.getDeclaredMethod("load");
		load.setAccessible(true);
		RegistryAccess.Frozen local = (RegistryAccess.Frozen) load.invoke(null);
		var copy = local.lookupOrThrow(Registries.BLOCK).getOrThrow(originalHolder.key());
		check(copy != originalHolder && copy.value() == originalHolder.value(),
			"Private registry holders preserve vanilla values without mutating global holders");
		check(local.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD) != null,
			"Vanilla 1.21.1 codecs decode the synthetic dimension with private bound tags");
	}

	private static void verifyMatrixRollback() {
		Matrix4fStack live = new Matrix4fStack(5);
		live.translation(1, 2, 3);
		Matrix4f bottom = new Matrix4f(live);
		MatrixStackSnapshot depthZero = MatrixStackSnapshot.acquire(live);
		live.pushMatrix().rotateY(.4F);
		Matrix4f middle = new Matrix4f(live);
		live.pushMatrix().scale(3);
		Matrix4f top = new Matrix4f(live);
		MatrixStackSnapshot nested = MatrixStackSnapshot.acquire(live);
		live.popMatrix().popMatrix().identity();
		nested.restore(live);
		check(live.equals(top), "Restores active matrix value");
		live.popMatrix();
		check(live.equals(middle), "Restores saved middle matrix");
		live.popMatrix();
		check(live.equals(bottom), "Restores bottom/depth");
		nested.release();
		depthZero.release();
	}

	private static final class TestPlayer extends LocalPlayer {
		private TestPlayer() {
			super(null, null, null, null, null, false, false);
		}
		@Override public boolean isSpectator() { return false; }
		@Override public boolean isAlive() { return true; }
	}

	private static final class TestLevel extends ClientLevel {
		private TestLevel() {
			super(null, null, null, null, 2, 2, null, null, false, 0L);
		}
		@Override public int getMinBuildHeight() { return -64; }
		@Override public int getHeight() { return 384; }
	}

	private static final class TestLevelRenderer extends LevelRenderer {
		private TestLevelRenderer() {
			super(null, null, null, null);
		}
		@Override public boolean isSectionCompiled(final BlockPos pos) { return false; }
	}

	private static final class BufferSourceFixture extends MultiBufferSource.BufferSource {
		int ends;
		private BufferSourceFixture() { super(null, null); }
		@Override public void endBatch() { ends++; }
	}

	private static void check(final boolean condition, final String message) {
		assertions++;
		if (!condition) throw new AssertionError(message);
	}

	private static Method method(final Class<?> type, final String fragment) {
		Method found = Arrays.stream(type.getDeclaredMethods())
			.filter(m -> !m.isSynthetic() && m.getName().contains(fragment))
			.findFirst()
			.orElseThrow();
		found.setAccessible(true);
		return found;
	}

	private static Unsafe unsafe() {
		try {
			Field field = Unsafe.class.getDeclaredField("theUnsafe");
			field.setAccessible(true);
			return (Unsafe) field.get(null);
		} catch (ReflectiveOperationException failure) {
			throw new AssertionError(failure);
		}
	}

	private static <T> T allocate(final Class<T> type) throws InstantiationException {
		return type.cast(UNSAFE.allocateInstance(type));
	}

	private static Object get(final Class<?> type, final Object target, final String name) throws Exception {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(target);
	}

	private static void set(final Class<?> type, final Object target, final String name, final Object value) throws Exception {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}
}
