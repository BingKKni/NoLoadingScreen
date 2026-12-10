package io.github.bingkkni.noloadingscreen.verification;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.core.JoinPhase;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCanvas;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingPauseScreen;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.progress.ChunkLoadStatusView;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import sun.misc.Unsafe;

/** Regression of the actual transformed lifecycle hooks; graphics/sockets are deliberately absent. */
final class LoadingTransitionsVerification {
	private static int assertions;

	static void run(final Minecraft minecraft, final LocalPlayer player, final LoadingVisualVerification.EmptyLevel level)
		throws ReflectiveOperationException {
		MultiPlayerGameMode mode = new MultiPlayerGameMode(minecraft, player.connection);
		seedScene(minecraft, player, level, mode);
		verifyHudTickBinding(minecraft, player);
		verifyResourceHandoff(minecraft, player, level);
		verifyThirdPerson(minecraft, player);
		verifyHud();
		System.out.println("LoadingTransitionsVerification: " + assertions
			+ " assertions passed (continuous resource handoff, local entity visibility, bar-only HUD).");
	}

	private static void verifyResourceHandoff(final Minecraft minecraft, final LocalPlayer player, final ClientLevel level)
		throws ReflectiveOperationException {
		Screen resources = new GenericMessageScreen(Component.translatable("selectWorld.resource_load"));
		set(NoLoadingScreen.class, null, "resourceScreen", resources);
		set(NoLoadingScreen.class, null, "resourcePreparation", true);
		set(NoLoadingScreen.class, null, "resourcePlaceholderAttempted", true);
		Screen settings = new NoLoadingScreenOptionsScreen(null);
		NoLoadingScreen.onScreenChanging(settings);
		check(get(NoLoadingScreen.class, null, "resourceScreen") == resources && PlaceholderWorld.active(), "Opening /nls settings does not cancel resource preparation");
		player.setYRot(127);
		player.setXRot(-31);
		Object movement = get(PlaceholderWorld.class, null, "movement");
		AtomicInteger disconnects = new AtomicInteger();
		Operation<Void> original = args -> { disconnects.incrementAndGet(); return null; };
		method(Minecraft.class, "nls$keepPreparedScene").invoke(minecraft, minecraft, original);
		check(disconnects.get() == 0 && PlaceholderWorld.active(), "Resource handoff skips only the redundant empty-session disconnect");
		Connection pending = new Connection(PacketFlow.CLIENTBOUND);
		set(Minecraft.class, minecraft, "pendingConnection", pending);
		method(Minecraft.class, "nls$keepPreparedScene").invoke(minecraft, minecraft, original);
		check(disconnects.get() == 1, "A real pending connection must still be cleaned up");
		set(Minecraft.class, minecraft, "pendingConnection", null);

		LevelLoadTracker tracker = new ProgressTracker();
		LevelLoadingScreen loading = new LevelLoadingScreen(tracker, LevelLoadingScreen.Reason.OTHER);
		NoLoadingScreen.onSingleplayerLoadStart(null, loading);
		check(!NoLoadingScreen.preparingResources() && NoLoadingScreen.phase() == JoinPhase.SERVER_BOOT,
			"Successful handoff ends resource ownership, not the join timeline");
		check(get(NoLoadingScreen.class, null, "overlayTracker") == tracker, "The exact vanilla tracker survives hidden-screen installation");
		check(get(PlaceholderWorld.class, null, "level") == level && get(PlaceholderWorld.class, null, "player") == player
			&& get(PlaceholderWorld.class, null, "movement") == movement && player.getYRot() == 127 && player.getXRot() == -31,
			"The same world/player/movement/rotation survive resource-to-boot handoff");
		method(Gui.class, "nls$returnToPlaceholder").invoke(minecraft.gui, loading, (Operation<Void>) args -> {
			check(args[0] == null && PlaceholderWorld.owns(player), "Loading screen is never mounted over the existing scene");
			return null;
		});
		check(minecraft.level == null && minecraft.player == null, "Hiding a phase screen cannot leak bindings");
		Screen menu = new LoadingPauseScreen(Component.empty(), (Runnable) null);
		set(Gui.class, minecraft.gui, "screen", menu);
		method(Gui.class, "nls$returnToPlaceholder").invoke(minecraft.gui, loading, (Operation<Void>) args -> {
			throw new AssertionError("A hidden phase screen must not reinitialize an open local menu");
		});
		check(minecraft.gui.screen() == menu && player.getYRot() == 127, "Open local UI and camera are retained across the phase change");
		set(Gui.class, minecraft.gui, "screen", settings);
		method(Gui.class, "nls$returnToPlaceholder").invoke(minecraft.gui, loading, (Operation<Void>) args -> {
			throw new AssertionError("A phase transition must not dismiss /nls settings");
		});
		check(minecraft.gui.screen() == settings, "Settings share the local screen retention policy");
		set(Gui.class, minecraft.gui, "screen", null);
	}

	private static void verifyThirdPerson(final Minecraft minecraft, final LocalPlayer player) throws ReflectiveOperationException {
		Object extractor = allocate(LevelExtractor.class);
		Method visible = method(LevelExtractor.class, "nls$showLocalPlayerWithoutTerrain");
		AtomicInteger compiledQueries = new AtomicInteger();
		Operation<Boolean> uncompiled = args -> { compiledQueries.incrementAndGet(); return false; };
		check(PlaceholderWorld.bind(), "Visibility test binds the actual disposable local player");
		try {
			check((boolean) visible.invoke(extractor, null, player.blockPosition(), uncompiled, player, null, 0.0, 0.0, 0.0),
				"Local player is visible without compiled terrain, including the synthetic void");
			check(compiledQueries.get() == 0, "Player visibility does not fabricate a chunk or rebuild its mesh");
			check(!(boolean) visible.invoke(extractor, null, BlockPos.ZERO, uncompiled, allocate(LocalPlayer.class), null, 0.0, 0.0, 0.0),
				"Other players retain the exact vanilla section-visibility decision");
		} finally { PlaceholderWorld.unbind(); }
		check(!(boolean) visible.invoke(extractor, null, player.blockPosition(), uncompiled, player, null, 0.0, 0.0, 0.0)
			&& compiledQueries.get() == 2, "Unbound/live rendering retains vanilla culling");
	}

	private static void verifyHudTickBinding(final Minecraft minecraft, final LocalPlayer player)
		throws ReflectiveOperationException {
		Hud hud = allocate(Hud.class);
		CapturingChat chat = allocate(CapturingChat.class);
		Object previousDisplayTime = get(Options.class, minecraft.options, "notificationDisplayTime");
		ItemStack previousItem0 = player.getInventory().getItem(0);
		ItemStack previousItem1 = player.getInventory().getItem(1);
		ItemStack previousItem2 = player.getInventory().getItem(2);
		int previousSelectedSlot = player.getInventory().getSelectedSlot();
		var camera = minecraft.gameRenderer.mainCamera();
		var previousCameraEntity = minecraft.getCameraEntity();
		camera.reset();
		try {
			set(Hud.class, hud, "minecraft", minecraft);
			set(Hud.class, hud, "lastToolHighlight", ItemStack.EMPTY);
			set(Hud.class, hud, "chat", chat);
			OptionInstance<Double> displayTime = allocate(OptionInstance.class);
			set(OptionInstance.class, displayTime, "value", 1.0D);
			set(Options.class, minecraft.options, "notificationDisplayTime", displayTime);
			player.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
			player.getInventory().setItem(1, new ItemStack(Items.STONE));
			player.getInventory().setItem(2, ItemStack.EMPTY);
			player.getInventory().setSelectedSlot(0);
			Method wrapper = method(Gui.class, "nls$tickPlaceholderHud");
			Operation<Void> vanillaTick = args -> {
				((Hud) args[0]).tick((boolean) args[1]);
				return null;
			};

			wrapper.invoke(minecraft.gui, hud, false, vanillaTick);
			int started = (int) get(Hud.class, hud, "toolHighlightTimer");
			check(started > 0 && ((ItemStack) get(Hud.class, hud, "lastToolHighlight")).is(Items.DIAMOND),
				"Bound HUD tick observes the selected placeholder item");
			check(minecraft.player == null && minecraft.level == null && minecraft.gameMode == null,
				"HUD timer binding is released before the rest of Gui.tick");
			wrapper.invoke(minecraft.gui, hud, false, vanillaTick);
			check((int) get(Hud.class, hud, "toolHighlightTimer") == started - 1,
				"Selected-item text countdown advances instead of freezing forever");
			player.getInventory().setSelectedSlot(1);
			wrapper.invoke(minecraft.gui, hud, false, vanillaTick);
			int switched = (int) get(Hud.class, hud, "toolHighlightTimer");
			check(switched >= started && ((ItemStack) get(Hud.class, hud, "lastToolHighlight")).is(Items.STONE),
				"Switching placeholder slots restarts the vanilla item-name notification");
			wrapper.invoke(minecraft.gui, hud, true, vanillaTick);
			check((int) get(Hud.class, hud, "toolHighlightTimer") == switched,
				"Paused HUD timing keeps vanilla semantics");
			for (int tick = 0; tick < switched; tick++) wrapper.invoke(minecraft.gui, hud, false, vanillaTick);
			check((int) get(Hud.class, hud, "toolHighlightTimer") == 0,
				"Selected-item text reaches zero without requiring a slot change");
			player.getInventory().setSelectedSlot(2);
			wrapper.invoke(minecraft.gui, hud, false, vanillaTick);
			check((int) get(Hud.class, hud, "toolHighlightTimer") == 0,
				"Selecting an empty placeholder slot clears stale item text immediately");
		} finally {
			set(Options.class, minecraft.options, "notificationDisplayTime", previousDisplayTime);
			player.getInventory().setItem(0, previousItem0);
			player.getInventory().setItem(1, previousItem1);
			player.getInventory().setItem(2, previousItem2);
			player.getInventory().setSelectedSlot(previousSelectedSlot);
			camera.setEntity(previousCameraEntity);
		}
	}

	private static void verifyHud() throws ReflectiveOperationException {
		RecordingGraphics graphics = allocate(RecordingGraphics.class);
		graphics.rectangles = new ArrayList<>();
		graphics.texts = new ArrayList<>();
		LoadingHud.draw(new LoadingCanvas(graphics), new ProgressTracker());
		check(graphics.rectangles.size() == 2 && graphics.rectangles.stream().allMatch(r -> r[3] - r[1] == 2),
			"Only the two progress-bar fills are submitted, never the central chunk rectangle");
		check(graphics.texts.size() == 1 && graphics.rectangles.getFirst()[1] < 300,
			"Only vanilla status text and its bar remain at the original position");
	}

	private static void seedScene(final Minecraft minecraft, final LocalPlayer player, final ClientLevel level, final MultiPlayerGameMode mode)
		throws ReflectiveOperationException {
		set(PlaceholderWorld.class, null, "level", level);
		set(PlaceholderWorld.class, null, "player", player);
		set(PlaceholderWorld.class, null, "gameMode", mode);
		set(PlaceholderWorld.class, null, "installed", true);
		Object hands = get(GameRenderer.class, minecraft.gameRenderer, "itemInHandRenderer");
		set(net.minecraft.client.renderer.ItemInHandRenderer.class, hands, "mainHandItem", player.getMainHandItem());
		set(net.minecraft.client.renderer.ItemInHandRenderer.class, hands, "offHandItem", player.getOffhandItem());
		minecraft.level = null;
		minecraft.player = null;
		minecraft.gameMode = null;
	}

	private static final class CapturingChat extends ChatComponent {
		private CapturingChat() { super(null); }
		@Override public void tick() {}
	}

	private static final class ProgressTracker extends LevelLoadTracker {
		@Override public boolean hasProgress() { return true; }
		@Override public float serverProgress() { return .75F; }
		@Override public ChunkLoadStatusView statusView() {
			return new ChunkLoadStatusView() {
				@Override public void moveTo(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension, net.minecraft.world.level.ChunkPos pos) {}
				@Override public int radius() { return 11; }
				@Override public ChunkStatus get(int x, int z) { throw new AssertionError("The central chunk map must not be drawn"); }
			};
		}
	}

	private static final class RecordingGraphics extends GuiGraphicsExtractor {
		List<int[]> rectangles;
		List<Component> texts;
		private RecordingGraphics() { super(null, null, 0, 0); }
		@Override public int guiWidth() { return 800; }
		@Override public int guiHeight() { return 600; }
		@Override public void fill(int x1, int y1, int x2, int y2, int color) { rectangles.add(new int[]{x1, y1, x2, y2}); }
		@Override public void centeredText(Font font, Component text, int x, int y, int color) { texts.add(text); }
	}

	private static Method method(final Class<?> type, final String fragment) { return method(type, fragment, -1); }
	private static Method method(final Class<?> type, final String fragment, final int parameters) {
		Method method = Arrays.stream(type.getDeclaredMethods()).filter(m -> m.getName().contains(fragment)
			&& (parameters < 0 || m.getParameterCount() == parameters)).findFirst().orElseThrow();
		method.setAccessible(true);
		return method;
	}
	private static <T> T allocate(final Class<T> type) throws ReflectiveOperationException {
		Field field = Unsafe.class.getDeclaredField("theUnsafe");
		field.setAccessible(true);
		return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
	}
	private static void set(final Class<?> type, final Object target, final String name, final Object value) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}
	private static Object get(final Class<?> type, final Object target, final String name) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(target);
	}
	private static void check(final boolean condition, final String message) {
		assertions++;
		if (!condition) throw new AssertionError(message);
	}
}
