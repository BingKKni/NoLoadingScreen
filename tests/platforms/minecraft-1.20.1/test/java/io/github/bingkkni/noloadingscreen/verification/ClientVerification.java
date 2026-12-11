package io.github.bingkkni.noloadingscreen.verification;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.compat.CompatibilityMixinPlugin;
import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import io.github.bingkkni.noloadingscreen.compat.SodiumCompatibility;
import io.github.bingkkni.noloadingscreen.compat.WaveyCapesCompatibility;
import io.github.bingkkni.noloadingscreen.core.AnvilRegionReader;
import io.github.bingkkni.noloadingscreen.core.CapeState;
import io.github.bingkkni.noloadingscreen.core.JoinClassWarmup;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.LocalSkinContinuity;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderRegistries;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.PreloadMotionState;
import io.github.bingkkni.noloadingscreen.core.PromotableClientLevel;
import io.github.bingkkni.noloadingscreen.core.RetainedLightQueue;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.TitleAnimation;
import io.github.bingkkni.noloadingscreen.core.TransferHud;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import io.github.bingkkni.noloadingscreen.core.platform.RegistryLoader;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import sun.misc.Unsafe;

/** Headless JDK 17 CLIENT verification shared across Fabric 1.20.1, Forge 1.20.1, Forge 1.19.2, and Forge 1.18.2. */
public final class ClientVerification {
	private static int assertions;

	private ClientVerification() {}

	public static void run() throws Exception {
		int javaFeature = Runtime.version().feature();
		String javaVer = System.getProperty("java.version");
		String javaHome = System.getProperty("java.home");
		check(
			javaFeature == 17,
			"Verification MUST execute on genuine Java 17, got feature=" + javaFeature + " version=" + javaVer
		);
		System.out.println("Verified genuine Java 17 runtime: version=" + javaVer + " home=" + javaHome);

		ClassLoader loader = ClientVerification.class.getClassLoader();
		String coreConfig = System.getProperty("nls.mixinConfig", "noloadingscreen.mixins.json");
		Set<String> targets = new LinkedHashSet<>();
		int coreMixins = collectTargets(loader, coreConfig, null, targets);
		int compatMixins = collectTargets(
			loader, "noloadingscreen.compat.mixins.json", new CompatibilityMixinPlugin(), targets
		);
		check(coreMixins >= 25 && !targets.isEmpty(), "Incomplete Mixin inventory: " + coreMixins);
		for (String target : targets) {
			Class<?> transformed = Class.forName(target, false, loader);
			check(hasNlsMemberOrInterface(transformed), "No transformed nls$ hook or interface found in " + target);
			System.out.println("Verified transformed CLIENT target: " + target);
		}

		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();

		PlaceholderMovementTest.main(new String[0]);
		JoinClassWarmupVerification.run();
		verifyConfigAndMigration();
		verifyConfigurationLifecycle();
		verifyPlaceholderMouseBinding();
		verifyRemoteReadiness();
		verifyLanguageResources();
		verifyPlaceholderRegistries();
		verifySettingsCommandAndTitleAnimation();
		verifyCapeSkinAndLightQueue();
		verifyPreloadContracts();
		verifyLoadingWorkFrameBudget();
		verifyOptionalCompatProbes();

		System.out.println(
			"Java 17 CLIENT verification PASSED (" + coreConfig + "): "
				+ coreMixins + " core Mixins, "
				+ compatMixins + " active compat Mixins, "
				+ targets.size() + " transformed targets, "
				+ assertions + " assertions on Java " + javaVer
		);
	}

	private static void verifyPlaceholderMouseBinding() throws Exception {
		var client = (Minecraft) unsafe().allocateInstance(Minecraft.class);
		var mouse = (MouseHandler) unsafe().allocateInstance(MouseHandler.class);
		var level = (ClientLevel) unsafe().allocateInstance(ClientLevel.class);
		var player = (net.minecraft.client.player.LocalPlayer) unsafe().allocateInstance(net.minecraft.client.player.LocalPlayer.class);
		var mode = (net.minecraft.client.multiplayer.MultiPlayerGameMode) unsafe().allocateInstance(net.minecraft.client.multiplayer.MultiPlayerGameMode.class);
		Field singleton = net.minecraft.client.Minecraft.class.getDeclaredField("instance");
		singleton.setAccessible(true);
		Object previous = singleton.get(null);
		singleton.set(null, client);
		setField(PlaceholderWorld.class, null, "installed", true);
		setField(PlaceholderWorld.class, null, "level", level);
		setField(PlaceholderWorld.class, null, "player", player);
		setField(PlaceholderWorld.class, null, "gameMode", mode);
		try {
			int wrappers = 0;
			for (Method method : net.minecraft.client.MouseHandler.class.getDeclaredMethods()) {
				if (!method.getName().contains("nls$bindPlaceholderMouse")) continue;
				wrappers++;
				method.setAccessible(true);
				for (boolean fail : new boolean[]{false, true}) {
					IllegalStateException failure = new IllegalStateException("mouse callback failure");
					Operation<Void> callback = args -> {
						check(client.level == level && client.player == player && client.gameMode == mode,
							"Mouse callback sees a complete placeholder owner even outside the wait loop");
						check(args[0].equals(1L) && args[1].equals(2.0) && args[2].equals(3.0),
							"Mouse callback arguments and operation chain remain unchanged");
						if (fail) throw failure;
						return null;
					};
					try {
						method.invoke(mouse, 1L, 2.0, 3.0, callback);
						check(!fail, "Mouse callback exception was not swallowed");
					} catch (java.lang.reflect.InvocationTargetException thrown) {
						check(fail && thrown.getCause() == failure, "Mouse callback preserves original failure identity");
					}
					check(client.level == null && client.player == null && client.gameMode == null,
						"Mouse callback restores unbound fields after normal and exceptional exits");
				}
				var incoming = (ClientLevel) unsafe().allocateInstance(ClientLevel.class);
				client.level = incoming;
				method.invoke(mouse, 1L, 2.0, 3.0, (Operation<Void>) args -> {
					check(client.level == incoming && client.player == null,
						"Mouse binding cannot replace an arriving live world");
					return null;
				});
				check(client.level == incoming, "Live world identity survives mouse callback");
				client.level = null;
			}
			check(wrappers > 0, "Transformed mouse binding wrapper is present");
			setField(MouseHandler.class, mouse, "minecraft", client);
			setField(MouseHandler.class, mouse, "mouseGrabbed", true);
			setField(Minecraft.class, client, "windowActive", true);
			setField(MouseHandler.class, mouse, "accumulatedDX", 12.0);
			setField(MouseHandler.class, mouse, "accumulatedDY", -8.0);
			setField(PlaceholderWorld.class, null, "installed", false);
			mouse.turnPlayer();
			for (String axis : List.of("accumulatedDX", "accumulatedDY")) {
				Field delta = MouseHandler.class.getDeclaredField(axis);
				delta.setAccessible(true);
				check(delta.getDouble(mouse) == 0.0, "Playerless turn discards " + axis);
			}
		} finally {
			setField(PlaceholderWorld.class, null, "installed", false);
			setField(PlaceholderWorld.class, null, "level", null);
			setField(PlaceholderWorld.class, null, "player", null);
			setField(PlaceholderWorld.class, null, "gameMode", null);
			singleton.set(null, previous);
		}
	}

	private static boolean hasNlsMemberOrInterface(final Class<?> transformed) {
		for (Method method : transformed.getDeclaredMethods()) {
			if (method.getName().contains("nls$")) return true;
		}
		for (Field field : transformed.getDeclaredFields()) {
			if (field.getName().contains("nls$")) return true;
		}
		return CapeState.class.isAssignableFrom(transformed)
			|| RetainedLightQueue.class.isAssignableFrom(transformed)
			|| TransferHud.TextEffects.class.isAssignableFrom(transformed);
	}

	private static int collectTargets(
		final ClassLoader loader,
		final String configName,
		final CompatibilityMixinPlugin plugin,
		final Set<String> targets
	) throws Exception {
		int count = 0;
		try (InputStream resource = loader.getResourceAsStream(configName)) {
			check(resource != null, "Missing Mixin config " + configName);
			JsonObject config = JsonParser.parseReader(new InputStreamReader(resource, StandardCharsets.UTF_8))
				.getAsJsonObject();
			String pkg = config.get("package").getAsString();
			for (JsonElement item : config.getAsJsonArray("client")) {
				String name = item.getAsString();
				String fqcn = pkg + "." + name;
				if (plugin != null && !plugin.shouldApplyMixin("", fqcn)) continue;
				String path = pkg.replace('.', '/') + '/' + name + ".class";
				ClassNode node = new ClassNode();
				try (InputStream bytes = loader.getResourceAsStream(path)) {
					check(bytes != null, "Missing compiled Mixin class " + path);
					new ClassReader(bytes).accept(node, ClassReader.SKIP_CODE);
				}
				if (name.equals("MouseHandlerMixin")) verifyCursorSelector(node);
				boolean found = false;
				List<AnnotationNode> annotations = node.invisibleAnnotations == null
					? Collections.emptyList()
					: node.invisibleAnnotations;
				for (AnnotationNode annotation : annotations) {
					if (!"Lorg/spongepowered/asm/mixin/Mixin;".equals(annotation.desc)) continue;
					found = true;
					for (int i = 0; i < annotation.values.size(); i += 2) {
						String key = (String) annotation.values.get(i);
						if ("value".equals(key)) {
							for (Object target : (List<?>) annotation.values.get(i + 1)) {
								targets.add(((Type) target).getClassName());
							}
						} else if ("targets".equals(key)) {
							for (Object target : (List<?>) annotation.values.get(i + 1)) {
								targets.add(((String) target).replace('/', '.'));
							}
						}
					}
				}
				check(found, "Missing @Mixin annotation on " + fqcn);
				count++;
			}
		}
		return count;
	}

	private static void verifyConfigurationLifecycle() throws Exception {
		Class<?> minecraftType = net.minecraft.client.Minecraft.class;
		Object client = unsafe().allocateInstance(minecraftType);
		Field instance = minecraftType.getDeclaredField("instance");
		instance.setAccessible(true);
		Object previousClient = instance.get(null);
		Field configField = NoLoadingScreenConfig.class.getDeclaredField("instance");
		configField.setAccessible(true);
		Object previousConfig = configField.get(null);
		NoLoadingScreenConfig requested = new NoLoadingScreenConfig();
		requested.enabled = false;
		requested.overlayEnterWorld = true;
		requested.preloadMode = true;
		instance.set(null, client);
		configField.set(null, requested);
		try {
			NoLoadingScreen.onPreparingResources();
			check(NoLoadingScreen.preparingWorld() && !NoLoadingScreen.acceleratesLoading(), "Disabled preparation captures policy before feature gates");
			requested.enabled = true;
			NoLoadingScreen.onSingleplayerLoadStart(null, null);
			NoLoadingScreen.onLevelTornDown();
			check(!NoLoadingScreen.acceleratesLoading() && !WorldPreload.active(), "Boot and teardown cannot enable a disabled transition halfway");
			NoLoadingScreen.onPlaceholderFailed();
			check(NoLoadingScreenConfig.transitionActive(), "Placeholder fallback retains loading policy");
			NoLoadingScreen.onScreenChanging((net.minecraft.client.gui.screens.TitleScreen) unsafe().allocateInstance(net.minecraft.client.gui.screens.TitleScreen.class));
			check(!NoLoadingScreenConfig.transitionActive(), "Menu cancellation releases disabled policy");
			Field local = minecraftType.getDeclaredField("isLocalServer");
			local.setAccessible(true);
			local.setBoolean(client, true);
			NoLoadingScreen.onRespawnStarting(true);
			requested.loadNewDimension = false;
			check(NoLoadingScreen.acceleratesLoading(), "Dimension entry retains its enabled policy after editing");
			NoLoadingScreen.onDisconnected();
			NoLoadingScreen.onRespawnStarting(true);
			check(!NoLoadingScreen.acceleratesLoading(), "Next dimension entry adopts the edited policy despite overlay being enabled");
			net.minecraft.client.multiplayer.ClientLevel level = (net.minecraft.client.multiplayer.ClientLevel) unsafe().allocateInstance(net.minecraft.client.multiplayer.ClientLevel.class);
			net.minecraft.client.player.LocalPlayer player = (net.minecraft.client.player.LocalPlayer) unsafe().allocateInstance(net.minecraft.client.player.LocalPlayer.class);
			ReadyChunks chunks = (ReadyChunks) unsafe().allocateInstance(ReadyChunks.class);
			setField(net.minecraft.client.multiplayer.ClientLevel.class, level, "chunkSource", chunks);
			setField(net.minecraft.world.entity.Entity.class, player, "level", level);
			setField(net.minecraft.world.entity.Entity.class, player, "chunkPosition", new net.minecraft.world.level.ChunkPos(0, 0));
			setField(minecraftType, client, "level", level);
			setField(minecraftType, client, "player", player);
			setField(minecraftType, client, "screen", unsafe().allocateInstance(net.minecraft.client.gui.screens.ReceivingLevelScreen.class));
			requested.loadNewDimension = true;
			NoLoadingScreen.tickPlaceholder();
			check(NoLoadingScreenConfig.transitionActive(), "Vanilla loading screen retains disabled policy");
			setField(minecraftType, client, "screen", null);
			NoLoadingScreen.tickPlaceholder();
			check(NoLoadingScreenConfig.transitionActive(), "Vanilla arrival still waits for the actual player chunk");
			chunks.ready = true;
			NoLoadingScreen.tickPlaceholder();
			check(!NoLoadingScreenConfig.transitionActive(), "Vanilla arrival completes disabled policy without accelerated timers");
			setField(minecraftType, client, "level", null);
			setField(minecraftType, client, "player", null);
			NoLoadingScreen.onRespawnStarting(true);
			check(NoLoadingScreen.acceleratesLoading(), "Next entry after vanilla completion adopts requested settings");
		} finally {
			NoLoadingScreen.onDisconnected();
			instance.set(null, previousClient);
			configField.set(null, previousConfig);
		}
	}

	private static void verifyCursorSelector(final ClassNode node) {
		Set<String> selectors = new LinkedHashSet<>();
		for (var method : node.methods) {
			if (!method.name.equals("nls$bindPlaceholderMouse")) continue;
			for (var annotations : List.of(
				method.visibleAnnotations == null ? List.<AnnotationNode>of() : method.visibleAnnotations,
				method.invisibleAnnotations == null ? List.<AnnotationNode>of() : method.invisibleAnnotations)) {
				for (AnnotationNode annotation : annotations) {
					if (!annotation.desc.equals("Lcom/llamalad7/mixinextras/injector/wrapmethod/WrapMethod;")) continue;
					int index = annotation.values.indexOf("method");
					if (index >= 0) {
						for (Object selector : (List<?>) annotation.values.get(index + 1)) selectors.add((String) selector);
					}
				}
			}
		}
		check(selectors.contains("onMove(JDD)V") && selectors.contains("onScroll(JDD)V"),
			"Cursor and scroll selectors both use the placeholder binding");
	}

	private static void verifyRemoteReadiness() throws Exception {
		Minecraft client = (Minecraft) unsafe().allocateInstance(Minecraft.class);
		Field instance = Minecraft.class.getDeclaredField("instance");
		instance.setAccessible(true);
		Object previousClient = instance.get(null);
		Field config = NoLoadingScreenConfig.class.getDeclaredField("instance");
		config.setAccessible(true);
		Object previousConfig = config.get(null);
		instance.set(null, client);
		config.set(null, new NoLoadingScreenConfig());
		try {
			ClientLevel level = (ClientLevel) unsafe().allocateInstance(ClientLevel.class);
			ReadyChunks chunks = (ReadyChunks) unsafe().allocateInstance(ReadyChunks.class);
			setField(ClientLevel.class, level, "chunkSource", chunks);
			LocalPlayer first = readinessPlayer(level);
			NoLoadingScreen.onRespawnStarting(false);
			client.level = level;
			client.player = first;
			RecordingReceivingScreen early = new RecordingReceivingScreen();
			client.screen = early;
			NoLoadingScreen.onWaitingForNewLevel(first, level);
			NoLoadingScreen.onPlayerPositionReceived(first, level);
			check(client.screen == early && early.closes == 0, "Position alone keeps terrain screen mounted");
			chunks.ready = true;
			NoLoadingScreen.onChunkReceived(level);
			check(client.screen == null && early.closes == 1, "Ready terrain uses the mounted screen's close path");

			LocalPlayer second = readinessPlayer(level);
			NoLoadingScreen.onRespawnStarting(false);
			client.player = second;
			NoLoadingScreen.onWaitingForNewLevel(second, level);
			NoLoadingScreen.onPlayerPositionReceived(first, level);
			NoLoadingScreen.onPlayerPositionReceived(second, (ClientLevel) unsafe().allocateInstance(ClientLevel.class));
			check(!NoLoadingScreen.canReleaseTerrain(), "A retained chunk cannot reuse the old player or level's position");
			NoLoadingScreen.onPlayerPositionReceived(second, level);
			check(!NoLoadingScreenConfig.transitionActive() && !NoLoadingScreen.beforePlayerTick(second),
				"A same-level replacement accepts its own position and resumes normal ticks");
			RecordingReceivingScreen late = new RecordingReceivingScreen();
			Method mount = java.util.Arrays.stream(Minecraft.class.getDeclaredMethods())
				.filter(method -> method.getName().contains("nls$returnToPlaceholder"))
				.findFirst().orElseThrow();
			mount.setAccessible(true);
			mount.invoke(client, late, (Operation<Void>) args -> {
				client.screen = (ReceivingLevelScreen) args[0];
				return null;
			});
			NoLoadingScreen.tickPlaceholder();
			check(client.screen == null && late.closes == 1, "A late terrain screen closes once after readiness");

			NoLoadingScreen.onRespawnStarting(false);
			LocalPlayer third = readinessPlayer(level);
			client.player = third;
			client.screen = late;
			NoLoadingScreen.onWaitingForNewLevel(third, level);
			RecordingReceivingScreen unrelated = new RecordingReceivingScreen();
			client.screen = unrelated;
			NoLoadingScreen.onPlayerPositionReceived(third, level);
			check(client.screen == unrelated && unrelated.closes == 0 && late.closes == 1,
				"Readiness cannot close a screen other than the tracked instance");
		} finally {
			NoLoadingScreen.onDisconnected();
			instance.set(null, previousClient);
			config.set(null, previousConfig);
		}
	}

	private static LocalPlayer readinessPlayer(final ClientLevel level) throws Exception {
		LocalPlayer player = (LocalPlayer) unsafe().allocateInstance(LocalPlayer.class);
		setField(net.minecraft.world.entity.Entity.class, player, "level", level);
		setField(net.minecraft.world.entity.Entity.class, player, "position", Vec3.ZERO);
		setField(net.minecraft.world.entity.Entity.class, player, "chunkPosition", new net.minecraft.world.level.ChunkPos(0, 0));
		return player;
	}

	private static final class RecordingReceivingScreen extends ReceivingLevelScreen {
		int closes;

		@Override
		public void onClose() {
			this.closes++;
			Minecraft.getInstance().screen = null;
		}
	}

	private static final class ReadyChunks extends net.minecraft.client.multiplayer.ClientChunkCache {
		boolean ready;
		private ReadyChunks() { super(null, 0); }
		@Override public boolean hasChunk(final int x, final int z) { return this.ready; }
	}

	private static void verifyConfigAndMigration() throws Exception {
		NoLoadingScreenConfig config = new NoLoadingScreenConfig();
		check(
			config.enabled && config.overlayEnterWorld && config.overlayCreateWorld && config.overlayJoinServer
			&& !config.overlayLoadNewDimension && !config.overlaySaveWorld && !config.overlayLoadNewWorld
				&& config.loadWorld && config.preloadMode
				&& config.loadNewDimension && config.saveWorld
				&& !config.joinServer && config.loadNewWorld,
			"Default config matches confirmed defaults across all 8 toggles with preloadMode ON"
		);

		config.joinServer = true;
		check(config.singleplayerPreload() && config.multiplayerJoin(), "Master switch allows preload and joinServer");
		config.loadWorld = false;
		config.createWorld = false;
		check(!config.singleplayerLoadWorld() && !config.singleplayerPreload(), "Preload mode requires loadWorld");
		config.loadWorld = true;
		config.enabled = false;
		check(
			!config.singleplayerLoadWorld() && !config.singleplayerPreload()
				&& !config.singleplayerDimension() && !config.singleplayerSave()
				&& !config.multiplayerJoin() && !config.multiplayerTransfer(),
			"Master switch overrides all six scenarios"
		);

		Path tempConfig = Files.createTempFile("nls-j17-legacy-config-", ".json");
		try {
			String legacyJson = "{\n"
				+ "  \"enabled\": true,\n"
				+ "  \"loadingOverlay\": true,\n"
				+ "  \"immersiveMode\": false,\n"
				+ "  \"placeholderFreeMove\": true,\n"
				+ "  \"allowFlightAndNoclip\": true,\n"
				+ "  \"retainWorldOnKick\": true,\n"
				+ "  \"multiplayerWaitSeconds\": 45\n"
				+ "}\n";
			Files.writeString(tempConfig, legacyJson, StandardCharsets.UTF_8);
			NoLoadingScreenConfig loaded = NoLoadingScreenConfig.loadFrom(tempConfig);
			check(
				loaded.enabled && loaded.overlayEnterWorld
					&& loaded.loadWorld && !loaded.preloadMode
					&& loaded.loadNewDimension && loaded.saveWorld
					&& !loaded.joinServer && loaded.loadNewWorld,
				"Legacy config migrates cleanly with safe defaults"
			);
			loaded.saveTo(tempConfig);
			String saved = Files.readString(tempConfig, StandardCharsets.UTF_8);
			check(
				saved.contains("\"enabled\"") && saved.contains("\"overlayEnterWorld\"") && !saved.contains("\"loadingOverlay\"")
					&& saved.contains("\"loadWorld\"") && saved.contains("\"preloadMode\"")
					&& !saved.contains("\"immersiveMode\"")
					&& saved.contains("\"loadNewDimension\"") && saved.contains("\"saveWorld\"")
					&& saved.contains("\"joinServer\"") && saved.contains("\"loadNewWorld\"")
					&& !saved.contains("retainWorldOnKick")
					&& !saved.contains("allowFlightAndNoclip")
					&& !saved.contains("placeholderFreeMove")
					&& !saved.contains("multiplayerWaitSeconds"),
				"Saving config persists all 8 supported fields and strips obsolete keys"
			);
		} finally {
			Files.deleteIfExists(tempConfig);
		}
	}

	private static void verifyLanguageResources() throws Exception {
		JsonObject zh = readLang("/assets/noloadingscreen/lang/zh_cn.json");
		JsonObject en = readLang("/assets/noloadingscreen/lang/en_us.json");
		check("NoLoadingScreen 设置".equals(zh.get("noloadingscreen.options.title").getAsString()), "ZH title matches spec");
		check("NoLoadingScreen Settings".equals(en.get("noloadingscreen.options.title").getAsString()), "EN title matches spec");
		check("Mod 总开关".equals(zh.get("noloadingscreen.options.category.master").getAsString()), "ZH master header matches spec");
		check("单人游戏场景开关".equals(zh.get("noloadingscreen.options.category.singleplayer").getAsString()), "ZH singleplayer header matches spec");
		check("多人游戏场景开关".equals(zh.get("noloadingscreen.options.category.multiplayer").getAsString()), "ZH multiplayer header matches spec");
		check("信息浮层".equals(zh.get("noloadingscreen.option.loadingOverlay").getAsString()), "ZH loadingOverlay renamed to 信息浮层");
		String zhPreload = zh.get("noloadingscreen.option.preloadMode.tooltip").getAsString();
		String enPreload = en.get("noloadingscreen.option.preloadMode.tooltip").getAsString();
		check(
			zhPreload.split("\n", -1).length == 2 && enPreload.split("\n", -1).length == 2,
			"Preload mode tooltips preserve two-line newline split in ZH and EN"
		);
	}

	private static JsonObject readLang(final String path) throws Exception {
		try (InputStream in = ClientVerification.class.getResourceAsStream(path)) {
			check(in != null, "Language resource exists: " + path);
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	private static void verifyPlaceholderRegistries() {
		RegistryAccess.Frozen registries = RegistryLoader.load();
		check(registries != null, "RegistryLoader.load() returns frozen client registries");
		PlaceholderRegistries.preload();
	}

	private static void verifySettingsCommandAndTitleAnimation() throws Exception {
		for (String cmd : new String[]{"/nls", "/noloadingscreen", "/noloadscreens", " /nls "}) {
			check(SettingsCommand.matches(cmd), "SettingsCommand recognizes " + cmd);
		}
		check(
			!SettingsCommand.matches("/nls extra")
				&& !SettingsCommand.matches("/gamemode creative")
				&& !SettingsCommand.matches("/say hi"),
			"SettingsCommand ignores unrelated or extra-argument commands"
		);
		check(!SettingsCommand.execute("/say unchanged"), "Unrelated commands are not executed");

		Field installed = PlaceholderWorld.class.getDeclaredField("installed");
		installed.setAccessible(true);
		boolean prevInstalled = installed.getBoolean(null);
		try {
			installed.setBoolean(null, true);
			boolean prevEnabled = NoLoadingScreenConfig.get().enabled;
			try {
				NoLoadingScreenConfig.get().enabled = false;
				check(NoLoadingScreen.isLoading(), "Disabling mod inside active placeholder keeps outgoing-message guard");
			} finally {
				NoLoadingScreenConfig.get().enabled = prevEnabled;
			}
		} finally {
			installed.setBoolean(null, prevInstalled);
		}

		TitleAnimation normal = TitleAnimation.limit(96, 10, 70, 20, 0.0F);
		check(normal != null && normal.ticks() == 96 && normal.alpha(96, 0.0F) == 102, "Normal title duration unchanged");
		TitleAnimation longFadeIn = TitleAnimation.limit(539946, 199980, 199980, 199980, 0.0F);
		check(longFadeIn != null && longFadeIn.ticks() == 97 && Math.abs(longFadeIn.alpha(97, 0.0F) - 76) <= 1, "Long fade-in caps cleanly");
		TitleAnimation fractional = TitleAnimation.limit(2667, 1000, 1000, 1000, 0.375F);
		int alphaBefore = (int) (((3000 - (2667 - 0.375)) * 255.0) / 1000.0);
		check(Math.abs(fractional.alpha(fractional.ticks(), 0.375F) - alphaBefore) <= 1, "Fractional-tick clamping preserves opacity");
	}

	private static void verifyCapeSkinAndLightQueue() throws Exception {
		Unsafe unsafe = unsafe();
		RemotePlayer playerA = (RemotePlayer) unsafe.allocateInstance(RemotePlayer.class);
		playerA.xCloak = 0.0;
		playerA.yCloak = 80.0;
		playerA.zCloak = -0.85;
		playerA.xCloakO = 0.0;
		playerA.yCloakO = 80.0;
		playerA.zCloakO = -0.60;
		playerA.walkDist = 3.5F;
		playerA.walkDistO = 3.3F;
		playerA.bob = 0.08F;
		playerA.oBob = 0.07F;

		Vec3 posA = new Vec3(0.0, 80.0, 0.0);
		CapeState.Snapshot captured = ((CapeState) playerA).nls$capture(posA);
		check(captured.current().z < -0.5, "Captured cape offset is relative to player");

		RemotePlayer playerB = (RemotePlayer) unsafe.allocateInstance(RemotePlayer.class);
		Vec3 posB = new Vec3(4096.0, 64.0, -3000.0);
		((CapeState) playerB).nls$restore(captured, posB, 90.0F);
		CapeState.Snapshot rotated = ((CapeState) playerB).nls$capture(posB);
		check(
			rotated.current().distanceTo(captured.current().yRot((float) (-Math.PI / 2.0))) < 1.0E-5,
			"Server yaw delta rotates relative cape offset accurately"
		);

		UUID id = UUID.randomUUID();
		ResourceLocation defaultSkin = DefaultPlayerSkin.getDefaultSkin(id);
		ResourceLocation customLoc = new ResourceLocation("noloadingscreen", "skins/custom_test");
		ResourceLocation capeLoc = new ResourceLocation("noloadingscreen", "capes/test_cape");
		LocalSkinContinuity.clear();
		check(
			customLoc.equals(LocalSkinContinuity.resolveSkin(id, customLoc, "slim", false)),
			"Resolved custom skin is remembered"
		);
		check(
			customLoc.equals(LocalSkinContinuity.resolveSkin(id, defaultSkin, "default", true))
				&& "slim".equals(LocalSkinContinuity.resolveModel(id, "default", true)),
			"Pending lookup bridges remembered custom skin and slim model"
		);
		check(
			capeLoc.equals(LocalSkinContinuity.resolveCape(id, capeLoc, false))
				&& capeLoc.equals(LocalSkinContinuity.resolveCape(id, null, true)),
			"Pending lookup bridges remembered cape location"
		);
		LocalSkinContinuity.clear();

		ClientLevel dummyLevel = (ClientLevel) unsafe.allocateInstance(ClientLevel.class);
		check(dummyLevel instanceof RetainedLightQueue, "ClientLevel implements RetainedLightQueue via ClientLevelMixin");
	}

	private static void verifyPreloadContracts() {
		check(PromotableClientLevel.class.isAssignableFrom(ClientLevel.class),
			"ClientLevel implements PromotableClientLevel");
		check(WorldPreloadPlatform.currentDataVersion() > 0, "Platform exposes valid DataVersion");
		long[] spiral = AnvilRegionReader.spiralChunks(0, 0, 2);
		check(spiral.length == 25, "Preload spiral covers 5x5 chunks");
		PreloadMotionState state = new PreloadMotionState(
			"minecraft:overworld", 0.0, 64.0, 0.0, 0.0, 64.0, 0.0,
			0.0, 0.0, 0.0, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F,
			true, false, true, false, false, true
		);
		check(state.isFinite(), "PreloadMotionState reports finite coordinates");
		WorldPreload.reset();
		check(!WorldPreload.active(), "WorldPreload reset leaves clean inactive state");
	}

	private static void verifyLoadingWorkFrameBudget() throws Exception {
		LoadingWork.reset();
		LoadingWork.worldArriving();
		Method budgetMethod = LoadingWork.class.getDeclaredMethod("framePacketBudget", long.class);
		budgetMethod.setAccessible(true);

		budgetMethod.invoke(null, Long.valueOf(System.nanoTime()));
		LoadingWork.frameLimit(10);
		long cappedBudget = ((Long) budgetMethod.invoke(null, Long.valueOf(System.nanoTime()))).longValue();
		check(cappedBudget > 8_000_000L, "Low capped FPS expands packet budget using idle frame headroom");

		LoadingWork.frameLimit(260);
		long uncappedBudget = ((Long) budgetMethod.invoke(null, Long.valueOf(System.nanoTime()))).longValue();
		check(uncappedBudget == 8_000_000L, "Uncapped 260 FPS keeps base 8ms packet budget");
		LoadingWork.reset();
	}

	private static void verifyOptionalCompatProbes() {
		JoinClassWarmup.prepare();
		if (SodiumCompatibility.enabled()) {
			SodiumCompatibility.prepareClasses();
		}
		if (EntityCullingCompatibility.enabled()) {
			EntityCullingCompatibility.prepareEntity(null);
			EntityCullingCompatibility.prepareBlockEntity(null);
		}
		if (WaveyCapesCompatibility.enabled()) {
			check(WaveyCapesCompatibility.capture(null) == null, "WaveyCapes null probe returns null");
		}
		check(LoaderServices.isModLoaded(NoLoadingScreen.MOD_ID), "LoaderServices detects NoLoadingScreen");
	}

	private static Unsafe unsafe() throws Exception {
		Field f = Unsafe.class.getDeclaredField("theUnsafe");
		f.setAccessible(true);
		return (Unsafe) f.get(null);
	}

	private static void setField(final Class<?> type, final Object target, final String name, final Object value) throws Exception {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private static void check(final boolean condition, final String message) {
		assertions++;
		if (!condition) throw new AssertionError(message);
	}
}
