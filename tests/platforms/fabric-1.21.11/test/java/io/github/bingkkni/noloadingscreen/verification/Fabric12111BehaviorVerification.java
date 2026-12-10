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
import io.github.bingkkni.noloadingscreen.core.mixin.ConnectionAccessor;
import io.github.bingkkni.noloadingscreen.core.platform.FrameAbort;
import io.github.bingkkni.noloadingscreen.core.platform.MatrixStackSnapshot;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import sun.misc.Unsafe;

/** Headless behavioral verification for Fabric 1.21.11 under KnotClient transformation. */
public final class Fabric12111BehaviorVerification {
	private static final Unsafe UNSAFE = unsafe();
	private static int assertions;

	private Fabric12111BehaviorVerification() {}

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
		verifyGuiMeshAbort();
		verifyRegistryDecoding();

		NoLoadingScreen.onDisconnected();
		System.out.println("Fabric12111BehaviorVerification: " + assertions + " assertions passed");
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
		set(PlaceholderRegistries.class, null, "loading", java.util.concurrent.CompletableFuture.completedFuture(null));
		ConnectScreen connect = allocate(ConnectScreen.class);
		config.joinServer = false;
		NoLoadingScreen.onScreenChanging(connect);
		check(!NoLoadingScreen.hidesConnectScreen(connect), "Join Server off preserves vanilla ConnectScreen");

		config.joinServer = true;
		NoLoadingScreen.onScreenChanging(connect);
		check(!NoLoadingScreen.acceleratesLoading(), "Repeated ConnectScreen retains disabled entry policy");
		NoLoadingScreen.onDisconnected();
		NoLoadingScreen.onScreenChanging(connect);
		check(NoLoadingScreen.scenario() == LoadingScenario.MULTIPLAYER_JOIN_SERVER, "ConnectScreen enters MULTIPLAYER_JOIN_SERVER scenario");
		check(NoLoadingScreen.hidesConnectScreen(connect), "Join Server on suppresses ConnectScreen");
		check(!NoLoadingScreen.canReleaseTerrain(), "Join Server keeps terrain gated until positioned player and chunk arrive");

		NoLoadingScreen.onScreenChanging(allocate(TitleScreen.class));
		check(!NoLoadingScreen.hidesConnectScreen(connect) && NoLoadingScreen.scenario() == LoadingScenario.NONE,
			"Menu exit resets suppressed ConnectScreen cleanly");
		config.joinServer = false;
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
		set(Minecraft.class, client, "isLocalServer", false);
		LevelLoadTracker remote = new LevelLoadTracker();
		remote.startClientLoad(null, null, null);
		remote.tickClientLoad();
		check(!remote.isLevelReady(), "Remote multiplayer waits for player position and chunk");

		NoLoadingScreen.onDisconnected();
		set(Minecraft.class, client, "isLocalServer", true);
		try {
			ImmersiveLoading.beginSession();
			LevelLoadTracker immersiveTracker = new LevelLoadTracker();
			immersiveTracker.startClientLoad(null, null, null);
			immersiveTracker.tickClientLoad();
			check(!immersiveTracker.isLevelReady(), "Active ImmersiveLoading holds LevelLoadTracker readiness closed");
			ImmersiveLoading.reset();

			LevelLoadTracker enabled = new LevelLoadTracker();
			enabled.startClientLoad(null, null, null);
			check(!enabled.isLevelReady(), "Readiness starts closed");
			enabled.tickClientLoad();
			check(enabled.isLevelReady(), "Enabled gate advances vanilla's real state machine");

			LevelLoadTracker delay = new LevelLoadTracker(60_000L);
			delay.startClientLoad(null, null, null);
			delay.tickClientLoad();
			check(!delay.isLevelReady(), "Vanilla closeDelay remains intact");

			NoLoadingScreen.onDisconnected();
			config.enabled = false;
			LevelLoadTracker disabled = new LevelLoadTracker();
			disabled.startClientLoad(null, null, null);
			disabled.tickClientLoad();
			check(!disabled.isLevelReady(), "Disabled gate does not bypass WaitingForServer");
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
		RendererFixture renderer = allocate(RendererFixture.class);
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
		check(renderer.aborts == 1 && source.ends == 2, "Cleanup runs once and drains both shared buffer sources");
		check(stack.equals(matrix), "Failed frame restores matrix and stack depth");
		check(!PlaceholderWorld.active() && client.level == incoming && client.player == null && client.gameMode == null,
			"Failed-frame cleanup releases placeholder without stealing arriving ownership");
		client.level = null;
	}

	private static void verifyGuiMeshAbort() throws Exception {
		Class<?> systems = com.mojang.blaze3d.systems.RenderSystem.class;
		Object previousDevice = get(systems, null, "DEVICE");
		Object device = java.lang.reflect.Proxy.newProxyInstance(
			Fabric12111BehaviorVerification.class.getClassLoader(),
			new Class<?>[]{com.mojang.blaze3d.systems.GpuDevice.class},
			(proxy, method, args) -> {
				if (method.getName().equals("getMaxTextureSize")) return 16384;
				throw new AssertionError("GUI recovery unexpectedly requested GPU operation " + method.getName());
			}
		);
		set(systems, null, "DEVICE", device);
		com.mojang.blaze3d.vertex.ByteBufferBuilder replacement = null;
		try {
			GuiRenderer renderer = allocate(GuiRenderer.class);
			com.mojang.blaze3d.vertex.ByteBufferBuilder bytes = new com.mojang.blaze3d.vertex.ByteBufferBuilder(128);
			bytes.reserve(16);
			com.mojang.blaze3d.vertex.MeshData first = new com.mojang.blaze3d.vertex.MeshData(bytes.build(), null);
			bytes.reserve(16);
			com.mojang.blaze3d.vertex.MeshData second = new com.mojang.blaze3d.vertex.MeshData(bytes.build(), null);
			first.close();
			bytes.reserve(12);
			Class<?> meshType = Class.forName("net.minecraft.client.gui.render.GuiRenderer$MeshToDraw");
			var constructor = meshType.getDeclaredConstructors()[0];
			constructor.setAccessible(true);
			List<Object> meshes = new ArrayList<>();
			meshes.add(constructor.newInstance(first, null, null, null));
			meshes.add(constructor.newInstance(second, null, null, null));
			set(GuiRenderer.class, renderer, "meshesToDraw", meshes);
			set(GuiRenderer.class, renderer, "draws", new ArrayList<>());
			set(GuiRenderer.class, renderer, "byteBufferBuilder", bytes);
			set(GuiRenderer.class, renderer, "renderState", new GuiRenderState());
			set(GuiRenderer.class, renderer, "atlasPositions", new HashMap<>());
			((FrameAbort) renderer).nls$abortFrame();
			replacement = (com.mojang.blaze3d.vertex.ByteBufferBuilder) get(GuiRenderer.class, renderer, "byteBufferBuilder");
			check(meshes.isEmpty() && replacement != bytes, "Partially uploaded GUI meshes and unfinished arena are discarded");
		} finally {
			if (replacement != null) replacement.close();
			set(systems, null, "DEVICE", previousDevice);
		}
	}

	private static void verifyRegistryDecoding() throws Exception {
		var builtins = BuiltInRegistries.BLOCK;
		var originalHolder = builtins.getOrThrow(Blocks.STONE.builtInRegistryHolder().key());
		Method load = PlaceholderRegistries.class.getDeclaredMethod("load");
		load.setAccessible(true);
		RegistryAccess.Frozen local = (RegistryAccess.Frozen) load.invoke(null);
		var copy = local.lookupOrThrow(Registries.BLOCK).getOrThrow(originalHolder.key());
		check(copy != originalHolder && copy.value() == originalHolder.value(),
			"Private registry holders preserve vanilla values without mutating global holders");
		check(local.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD) != null,
			"Vanilla 1.21.11 codecs decode the synthetic dimension");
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

	private static final class RendererFixture extends GameRenderer implements FrameAbort {
		int aborts;
		private RendererFixture() { super(null, null, null, null); }
		@Override public void nls$abortFrame() { aborts++; }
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
