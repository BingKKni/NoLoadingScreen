package io.github.bingkkni.noloadingscreen.verification;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import cpw.mods.modlauncher.TransformingClassLoader;
import io.github.bingkkni.noloadingscreen.compat.CompatibilityMixinPlugin;
import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import io.github.bingkkni.noloadingscreen.compat.SodiumCompatibility;
import io.github.bingkkni.noloadingscreen.compat.WaveyCapesCompatibility;
import io.github.bingkkni.noloadingscreen.core.CapeState;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.ImmersiveStage;
import io.github.bingkkni.noloadingscreen.core.JoinClassWarmup;
import io.github.bingkkni.noloadingscreen.core.LoadingWork;
import io.github.bingkkni.noloadingscreen.core.LocalSkinContinuity;
import io.github.bingkkni.noloadingscreen.core.LocalSkinPreloader;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.RetainedLightQueue;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.TitleAnimation;
import io.github.bingkkni.noloadingscreen.core.TransferHud;
import io.github.bingkkni.noloadingscreen.core.platform.ImmersivePlatform;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.entity.player.RemoteClientPlayerEntity;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.play.client.CConfirmTeleportPacket;
import net.minecraft.network.play.client.CEntityActionPacket;
import net.minecraft.network.play.client.CInputPacket;
import net.minecraft.network.play.client.CKeepAlivePacket;
import net.minecraft.network.play.client.CMoveVehiclePacket;
import net.minecraft.network.play.client.CPlayerPacket;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.vector.Vector3d;
import net.minecraft.util.registry.Bootstrap;
import net.minecraft.util.registry.DynamicRegistries;
import net.minecraft.util.registry.Registry;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeContainer;
import net.minecraft.world.biome.Biomes;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import sun.misc.Unsafe;

/** Runs inside Forge 1.16.5's native CLIENT TransformingClassLoader on genuine Java 8 (1.8). */
public final class ForgeClientVerification {
	private static int assertions;

	private ForgeClientVerification() {}

	public static void main(final String[] args) throws Exception {
		String javaSpec = System.getProperty("java.specification.version");
		String javaVer = System.getProperty("java.version");
		String javaHome = System.getProperty("java.home");
		check(
			"1.8".equals(javaSpec),
			"Verification MUST execute on genuine Java 8 (1.8), got spec=" + javaSpec + " version=" + javaVer
		);
		System.out.println("Verified genuine Java 8 runtime: version=" + javaVer + " home=" + javaHome);

		check(
			FMLLoader.getDist() == Dist.CLIENT
				&& MixinEnvironment.getCurrentEnvironment().getSide() == MixinEnvironment.Side.CLIENT,
			"Verification requires native Forge 1.16.5 CLIENT transformation"
		);
		check(
			LoadingModList.get() != null && LoadingModList.get().getErrors().isEmpty(),
			"Forge 1.16.5 discovery failed: " + (LoadingModList.get() == null ? "null" : LoadingModList.get().getErrors())
		);
		check(
			LoadingModList.get().getModFileById(NoLoadingScreen.MOD_ID) != null,
			"Forge 1.16.5 did not discover NoLoadingScreen"
		);
		ClassLoader loader = ForgeClientVerification.class.getClassLoader();
		check(
			loader instanceof TransformingClassLoader,
			"Verifier must run inside ModLauncher TransformingClassLoader, got " + loader
		);

		Set<String> targets = new LinkedHashSet<String>();
		int coreMixins = collectTargets(loader, "noloadingscreen.forge.mixins.json", null, targets);
		int compatMixins = collectTargets(
			loader, "noloadingscreen.compat.mixins.json", new CompatibilityMixinPlugin(), targets
		);
		check(coreMixins >= 30 && !targets.isEmpty(), "Incomplete Mixin inventory: " + coreMixins);
		for (String target : targets) {
			Class<?> transformed = Class.forName(target, false, loader);
			boolean hasHook = hasNlsMemberOrInterface(transformed);
			check(hasHook, "No transformed nls$ hook or interface found in " + target);
			System.out.println("Verified CLIENT target: " + target);
		}

		verifyReleaseJarBytecodeAndRefmap();

		Bootstrap.bootStrap();
		PlaceholderMovementTest.main(new String[0]);
		ImmersiveChunkQueueTest.main(new String[0]);
		verifyConfigAndMigration();
		verifyConfigurationLifecycle();
		SavingLifecycleVerification.run();
		verifyLanguageResources();
		verifySettingsCommandAndTitleAnimation();
		verifyCapeAndSkinContinuity();
		verifyImmersiveDecorationsChunksAndPacketGates();
		verifyLoadingWorkFrameBudget();
		verifyClassWarmupAndOptionalCompat();

		System.out.println(
			"Forge 1.16.5 Java 8 CLIENT verification PASSED: "
				+ coreMixins + " core Mixins, "
				+ compatMixins + " active compat Mixins, "
				+ targets.size() + " transformed targets, "
				+ assertions + " assertions on Java " + javaVer
		);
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
		InputStream resource = loader.getResourceAsStream(configName);
		check(resource != null, "Missing Mixin config " + configName);
		try {
			JsonObject config = new JsonParser()
				.parse(new InputStreamReader(resource, StandardCharsets.UTF_8))
				.getAsJsonObject();
			String pkg = config.get("package").getAsString();
			for (JsonElement item : config.getAsJsonArray("client")) {
				String name = item.getAsString();
				String fqcn = pkg + "." + name;
				if (plugin != null && !plugin.shouldApplyMixin("", fqcn)) continue;
				String path = pkg.replace('.', '/') + '/' + name + ".class";
				ClassNode node = new ClassNode();
				InputStream bytes = loader.getResourceAsStream(path);
				check(bytes != null, "Missing compiled Mixin class " + path);
				try {
					new ClassReader(bytes).accept(node, ClassReader.SKIP_CODE);
				} finally {
					bytes.close();
				}
				boolean found = false;
				List<AnnotationNode> annotations = node.invisibleAnnotations == null
					? Collections.<AnnotationNode>emptyList()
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
		} finally {
			resource.close();
		}
		return count;
	}

	private static void verifyReleaseJarBytecodeAndRefmap() throws Exception {
		String artifactProp = System.getProperty("nls.verify.artifact");
		check(artifactProp != null && !artifactProp.isEmpty(), "Missing -Dnls.verify.artifact");
		File artifact = new File(artifactProp);
		check(artifact.isFile(), "Release artifact JAR does not exist: " + artifact.getAbsolutePath());
		check(
			"NoLoadingScreen-1.3-Forge-1.16.5.jar".equals(artifact.getName()),
			"Unexpected release artifact name: " + artifact.getName()
		);

		int classCount = 0;
		int maxMajor = 0;
		ZipFile zip = new ZipFile(artifact);
		try {
			ZipEntry refmapEntry = zip.getEntry("noloadingscreen.refmap.json");
			check(refmapEntry != null, "Missing noloadingscreen.refmap.json in release JAR");
			String refmapText = readEntryUtf8(zip, refmapEntry);
			JsonObject refmap = new JsonParser().parse(refmapText).getAsJsonObject();
			check(
				refmap.has("mappings") && refmap.getAsJsonObject("mappings").size() > 0,
				"noloadingscreen.refmap.json has empty mappings"
			);
			check(
				refmapText.contains("func_") || refmapText.contains("field_"),
				"noloadingscreen.refmap.json lacks SRG member mappings"
			);

			check(zip.getEntry("LICENSE_MixinExtras") != null, "Bundled MixinExtras license is retained");
			check(zip.getEntry("io/github/bingkkni/noloadingscreen/internal/mixinextras/MixinExtrasBootstrap.class") != null,
				"MixinExtras is privately relocated in the release");
			check(zip.getEntry("com/llamalad7/mixinextras/MixinExtrasBootstrap.class") == null
				&& zip.getEntry("META-INF/services/javax.annotation.processing.Processor") == null,
				"Release contains no unrelocated runtime or annotation processor service");
			String savingTarget = refmap.getAsJsonObject("mappings")
				.getAsJsonObject("io/github/bingkkni/noloadingscreen/core/mixin/MinecraftMixin")
				.get("clearLevel(Lnet/minecraft/client/gui/screen/Screen;)V").getAsString();
			check(savingTarget.contains("func_213231_b"), "Save wrapper selector has the production SRG mapping");

			ZipEntry packEntry = zip.getEntry("pack.mcmeta");
			check(packEntry != null, "Missing pack.mcmeta in release JAR");
			JsonObject packJson = new JsonParser().parse(readEntryUtf8(zip, packEntry)).getAsJsonObject();
			int packFormat = packJson.getAsJsonObject("pack").get("pack_format").getAsInt();
			check(packFormat == 6, "Expected 1.16.5 pack_format == 6, got " + packFormat);

			ZipEntry capeEntry = zip.getEntry("io/github/bingkkni/noloadingscreen/core/mixin/PlayerEntityCapeMixin.class");
			check(capeEntry != null, "Missing PlayerEntityCapeMixin.class in release JAR");
			ClassNode capeNode = new ClassNode();
			new ClassReader(readEntryBytes(zip, capeEntry)).accept(capeNode, ClassReader.SKIP_CODE);
			boolean hasSrgShadow = false;
			boolean hasNamedShadow = false;
			for (org.objectweb.asm.tree.FieldNode fn : capeNode.fields) {
				if (fn.name.startsWith("field_")) hasSrgShadow = true;
				if ("xCloak".equals(fn.name)) hasNamedShadow = true;
			}
			check(hasSrgShadow && !hasNamedShadow, "Expected SRG-remapped @Shadow fields in PlayerEntityCapeMixin");

			Enumeration<? extends ZipEntry> entries = zip.entries();
			while (entries.hasMoreElements()) {
				ZipEntry entry = entries.nextElement();
				if (entry.isDirectory() || !entry.getName().endsWith(".class")) continue;
				byte[] bytes = readEntryBytes(zip, entry);
				DataInputStream data = new DataInputStream(new ByteArrayInputStream(bytes));
				check(data.readInt() == 0xCAFEBABE, "Invalid class magic in " + entry.getName());
				data.readUnsignedShort();
				int major = data.readUnsignedShort();
				boolean bundledLibrary = entry.getName().startsWith("io/github/bingkkni/noloadingscreen/internal/mixinextras/");
				check(bundledLibrary ? major <= 52 : major == 52,
					"Expected Java 8-compatible bundled code and exact major 52 mod code in " + entry.getName() + ", got " + major);
				if (major > maxMajor) maxMajor = major;
				classCount++;
			}
		} finally {
			zip.close();
		}
		check(classCount >= 45 && maxMajor == 52, "Unexpected class count or max major: " + classCount + " / " + maxMajor);
		String sha256 = sha256Hex(Files.readAllBytes(artifact.toPath()));
		System.out.println(
			"Verified release JAR " + artifact.getName()
				+ " (" + classCount + " classes, mod major==52 and bundled major<=52, pack_format==6, valid SRG refmap, SHA256=" + sha256 + ")"
		);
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
		requested.loadingOverlay = true;
		requested.immersiveMode = true;
		instance.set(null, client);
		configField.set(null, requested);
		try {
			NoLoadingScreen.onPreparingResources();
			check(NoLoadingScreen.preparingWorld() && !NoLoadingScreen.acceleratesLoading(), "Disabled preparation captures policy before feature gates");
			requested.enabled = true;
			NoLoadingScreen.onSingleplayerLoadStart(null, null);
			NoLoadingScreen.onLevelTornDown();
			check(!NoLoadingScreen.acceleratesLoading() && !ImmersiveLoading.active(), "Boot and teardown cannot enable a disabled transition halfway");
			NoLoadingScreen.onPlaceholderFailed();
			check(NoLoadingScreenConfig.transitionActive(), "Placeholder fallback retains loading policy");
			NoLoadingScreen.onScreenChanging((net.minecraft.client.gui.screen.MainMenuScreen) unsafe().allocateInstance(net.minecraft.client.gui.screen.MainMenuScreen.class));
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
			net.minecraft.client.world.ClientWorld level = (net.minecraft.client.world.ClientWorld) unsafe().allocateInstance(net.minecraft.client.world.ClientWorld.class);
			net.minecraft.client.entity.player.ClientPlayerEntity player = (net.minecraft.client.entity.player.ClientPlayerEntity) unsafe().allocateInstance(net.minecraft.client.entity.player.ClientPlayerEntity.class);
			ReadyChunks chunks = (ReadyChunks) unsafe().allocateInstance(ReadyChunks.class);
			setField(net.minecraft.client.world.ClientWorld.class, level, "chunkSource", chunks);
			setField(net.minecraft.entity.Entity.class, player, "level", level);
			setField(net.minecraft.entity.Entity.class, player, "position", net.minecraft.util.math.vector.Vector3d.ZERO);
			setField(minecraftType, client, "level", level);
			setField(minecraftType, client, "player", player);
			setField(minecraftType, client, "screen", unsafe().allocateInstance(net.minecraft.client.gui.screen.DownloadTerrainScreen.class));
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

	private static final class ReadyChunks extends net.minecraft.client.multiplayer.ClientChunkProvider {
		boolean ready;
		private ReadyChunks() { super(null, 0); }
		@Override public boolean hasChunk(final int x, final int z) { return this.ready; }
	}

	private static void verifyConfigAndMigration() throws Exception {
		NoLoadingScreenConfig config = new NoLoadingScreenConfig();
		check(
			config.enabled && !config.loadingOverlay
				&& config.loadWorld && !config.immersiveMode
				&& config.loadNewDimension && config.saveWorld
				&& !config.joinServer && config.loadNewWorld,
			"Default 1.3 config matches confirmed defaults across all 8 toggles"
		);

		config.immersiveMode = true;
		config.joinServer = true;
		check(config.singleplayerImmersive() && config.multiplayerJoin(), "Enabled master switch allows immersive and joinServer");
		config.loadWorld = false;
		check(!config.singleplayerLoadWorld() && !config.singleplayerImmersive(), "Immersive mode requires singleplayer loadWorld");
		config.loadWorld = true;
		config.enabled = false;
		check(
			!config.singleplayerLoadWorld() && !config.singleplayerImmersive()
				&& !config.singleplayerDimension() && !config.singleplayerSave()
				&& !config.multiplayerJoin() && !config.multiplayerTransfer(),
			"Master switch overrides all six scenarios"
		);

		Path tempConfig = Files.createTempFile("nls-1165-legacy-config-", ".json");
		try {
			String legacyJson = "{\n"
				+ "  \"enabled\": true,\n"
				+ "  \"loadingOverlay\": true,\n"
				+ "  \"placeholderFreeMove\": true,\n"
				+ "  \"allowFlightAndNoclip\": true,\n"
				+ "  \"retainWorldOnKick\": true,\n"
				+ "  \"multiplayerWaitSeconds\": 45\n"
				+ "}\n";
			Files.write(tempConfig, legacyJson.getBytes(StandardCharsets.UTF_8));
			NoLoadingScreenConfig loaded = NoLoadingScreenConfig.loadFrom(tempConfig);
			check(
				loaded.enabled && loaded.loadingOverlay
					&& loaded.loadWorld && !loaded.immersiveMode
					&& loaded.loadNewDimension && loaded.saveWorld
					&& !loaded.joinServer && loaded.loadNewWorld,
				"Legacy config migrates cleanly with safe 1.3 defaults"
			);
			loaded.saveTo(tempConfig);
			String saved = new String(Files.readAllBytes(tempConfig), StandardCharsets.UTF_8);
			check(
				saved.contains("\"enabled\"") && saved.contains("\"loadingOverlay\"")
					&& saved.contains("\"loadWorld\"") && saved.contains("\"immersiveMode\"")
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
		String zhImmersive = zh.get("noloadingscreen.option.immersiveMode.tooltip").getAsString();
		String enImmersive = en.get("noloadingscreen.option.immersiveMode.tooltip").getAsString();
		check(
			zhImmersive.split("\n", -1).length == 2 && enImmersive.split("\n", -1).length == 2,
			"Immersive mode tooltips preserve real two-line newline split in ZH and EN"
		);
	}

	private static JsonObject readLang(final String path) throws Exception {
		InputStream in = ForgeClientVerification.class.getResourceAsStream(path);
		check(in != null, "Language resource exists: " + path);
		try {
			return new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		} finally {
			in.close();
		}
	}

	private static void verifySettingsCommandAndTitleAnimation() throws Exception {
		String[] validCmds = {"/nls", "/noloadingscreen", "/noloadscreens", " /nls "};
		for (String cmd : validCmds) {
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

	private static void verifyCapeAndSkinContinuity() throws Exception {
		Unsafe unsafe = unsafe();
		RemoteClientPlayerEntity playerA =
			(RemoteClientPlayerEntity) unsafe.allocateInstance(RemoteClientPlayerEntity.class);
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

		Vector3d posA = new Vector3d(0.0, 80.0, 0.0);
		CapeState.Snapshot captured = ((CapeState) playerA).nls$capture(posA);
		check(captured.current().z < -0.5, "Captured cape offset is relative to player");

		RemoteClientPlayerEntity playerB =
			(RemoteClientPlayerEntity) unsafe.allocateInstance(RemoteClientPlayerEntity.class);
		Vector3d posB = new Vector3d(4096.0, 64.0, -3000.0);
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
		LocalSkinPreloader.SkinEntry custom = new LocalSkinPreloader.SkinEntry(customLoc, null, null, "slim");
		LocalSkinPreloader.SkinEntry pendingWithCape = new LocalSkinPreloader.SkinEntry(defaultSkin, capeLoc, null, "default");
		LocalSkinContinuity.clear();
		check(LocalSkinContinuity.resolve(id, custom, false) == custom, "Resolved custom skin is remembered");
		LocalSkinPreloader.SkinEntry bridged = LocalSkinContinuity.resolve(id, pendingWithCape, true);
		check(
			customLoc.equals(bridged.skin()) && capeLoc.equals(bridged.cape()) && "slim".equals(bridged.model()),
			"Pending lookup bridges remembered skin while preserving cape"
		);
		LocalSkinContinuity.clear();
	}

	private static void verifyImmersiveDecorationsChunksAndPacketGates() throws Exception {
		check(ImmersivePlatform.isDeferredDecoration(Blocks.GRASS.defaultBlockState()), "Grass is deferred in Stage 6");
		check(ImmersivePlatform.isDeferredDecoration(Blocks.FERN.defaultBlockState()), "Fern is deferred in Stage 6");
		check(ImmersivePlatform.isDeferredDecoration(Blocks.TALL_GRASS.defaultBlockState()), "Tall grass is deferred in Stage 6");
		check(ImmersivePlatform.isDeferredDecoration(Blocks.POPPY.defaultBlockState()), "Poppy is deferred in Stage 6");
		check(ImmersivePlatform.isDeferredDecoration(Blocks.DANDELION.defaultBlockState()), "Dandelion is deferred in Stage 6");
		check(ImmersivePlatform.isDeferredDecoration(Blocks.DEAD_BUSH.defaultBlockState()), "Dead bush is deferred in Stage 6");
		check(ImmersivePlatform.isDeferredDecoration(Blocks.ANVIL.defaultBlockState()), "AnvilBlock is deferred in Stage 6");
		check(ImmersivePlatform.isDeferredDecoration(Blocks.SEAGRASS.defaultBlockState()), "Seagrass is deferred in Stage 6");
		check(ImmersivePlatform.isDeferredDecoration(Blocks.KELP.defaultBlockState()), "Kelp is deferred in Stage 6");
		check(ImmersivePlatform.isDeferredDecoration(Blocks.LILY_PAD.defaultBlockState()), "Lily pad is deferred in Stage 6");
		check(ImmersivePlatform.isDeferredDecoration(Blocks.CRIMSON_ROOTS.defaultBlockState()), "Crimson roots are deferred in Stage 6");
		check(ImmersivePlatform.isDeferredDecoration(Blocks.NETHER_SPROUTS.defaultBlockState()), "Nether sprouts are deferred in Stage 6");
		check(!ImmersivePlatform.isDeferredDecoration(Blocks.STONE.defaultBlockState()), "Stone terrain stays in Stage 6");
		check(!ImmersivePlatform.isDeferredDecoration(Blocks.DIRT.defaultBlockState()), "Dirt terrain stays in Stage 6");
		check(!ImmersivePlatform.isDeferredDecoration(Blocks.OAK_LOG.defaultBlockState()), "Tree logs stay in Stage 6");
		check(!ImmersivePlatform.isDeferredDecoration(Blocks.OAK_LEAVES.defaultBlockState()), "Tree leaves stay in Stage 6");
		check(!ImmersivePlatform.isDeferredDecoration(Blocks.WATER.defaultBlockState()), "Water fluid stays in Stage 6");

		// Verify Stage 4/5 air-shell biome retention and Stage 6 decoration stripping (including water preservation)
		DynamicRegistries.Impl registries = DynamicRegistries.builtin();
		Registry<Biome> biomeReg = registries.registryOrThrow(Registry.BIOME_REGISTRY);
		Biome desert = biomeReg.getOrThrow(Biomes.DESERT);
		int desertId = biomeReg.getId(desert);
		int[] biomeIds = new int[BiomeContainer.BIOMES_SIZE];
		for (int i = 0; i < biomeIds.length; i++) biomeIds[i] = desertId;
		BiomeContainer biomes = new BiomeContainer(biomeReg, biomeIds);

		check(ImmersivePlatform.chunkPosOfBlockUpdate(new net.minecraft.network.play.server.SUpdateLightPacket()) == ImmersivePlatform.NO_CHUNK,
			"Legacy light packets remain independent of terrain replacement and partial section masks");
		net.minecraft.network.play.server.SChunkDataPacket partial = new net.minecraft.network.play.server.SChunkDataPacket();
		setField(partial.getClass(), partial, "availableSections", Integer.valueOf(1 << 4));
		check(!ImmersivePlatform.isFullChunkPacket(partial), "Section payload is not treated as a full replacement");
		check(ImmersivePlatform.chunkReplacementSections(partial).test(4)
			&& !ImmersivePlatform.chunkReplacementSections(partial).test(3)
			&& !ImmersivePlatform.chunkReplacementSections(partial).test(20), "Legacy partial mask replaces only the encoded section");
		setField(partial.getClass(), partial, "fullChunk", Boolean.TRUE);
		check(ImmersivePlatform.isFullChunkPacket(partial) && ImmersivePlatform.chunkReplacementSections(partial).test(3),
			"Full legacy payload replaces omitted sections as well");
		net.minecraft.network.play.server.SUnloadChunkPacket unload = new net.minecraft.network.play.server.SUnloadChunkPacket(3, -4);
		check(ImmersivePlatform.chunkPosOfUnloadPacket(unload) == ImmersivePlatform.packChunk(3, -4), "Legacy unload invalidates the exact chunk key");
		Unsafe unsafe = unsafe();
		Chunk testChunk = (Chunk) unsafe.allocateInstance(Chunk.class);
		setField(Chunk.class, testChunk, "sections", new ChunkSection[16]);
		setField(Chunk.class, testChunk, "biomes", biomes);
		setField(Chunk.class, testChunk, "blockEntities", new java.util.HashMap<BlockPos, Object>());
		setField(Chunk.class, testChunk, "chunkPos", new ChunkPos(0, 0));

		ChunkSection sec = new ChunkSection(64);
		sec.setBlockState(1, 0, 1, Blocks.STONE.defaultBlockState(), false);
		sec.setBlockState(1, 1, 1, Blocks.GRASS.defaultBlockState(), false);
		sec.setBlockState(2, 1, 2, Blocks.ANVIL.defaultBlockState(), false);
		sec.setBlockState(3, 1, 3, Blocks.SEAGRASS.defaultBlockState(), false);
		testChunk.getSections()[4] = sec;

		final List<BlockPos> strippedPositions = new ArrayList<BlockPos>();
		int stripped = ImmersivePlatform.stripDecorationsFromChunk(testChunk, new BiConsumer<BlockPos, BlockState>() {
			@Override
			public void accept(final BlockPos pos, final BlockState state) {
				strippedPositions.add(pos);
			}
		});
		check(stripped == 3 && strippedPositions.size() == 3, "Stage 6 strips grass, anvil, and seagrass before meshing");
		check(sec.getBlockState(1, 0, 1).is(Blocks.STONE), "Stage 6 preserves base stone terrain");
		check(sec.getBlockState(1, 1, 1).isAir(), "Stage 6 replaces dry grass with air");
		check(sec.getBlockState(2, 1, 2).isAir(), "Stage 6 replaces anvil with air");
		check(sec.getBlockState(3, 1, 3).is(Blocks.WATER), "Stage 6 preserves water fluid when stripping aquatic seagrass");

		ImmersivePlatform.clearSectionsToAirKeepBiomes(testChunk);
		check(testChunk.getSections()[4] == Chunk.EMPTY_SECTION, "Stage 4/5 clears near sections to empty air shell");
		check(testChunk.getBiomes() == biomes && testChunk.getBiomes().getNoiseBiome(0, 16, 0) == desert,
			"Stage 4/5 retains real BiomeContainer on air-shell chunk");

		try {
			ImmersiveLoading.beginSession();
			check(ImmersiveLoading.stage() == ImmersiveStage.STAGE_1_BLACK_VOID, "Immersive session starts in Stage 1");
			check(
				ImmersiveLoading.forcesBlackClear()
					&& !ImmersiveLoading.allowsCloudsPass()
					&& !ImmersiveLoading.allowsSkyPass()
					&& ImmersiveLoading.masksBiomeSkyColor(),
				"Stage 1 forces black clear and blocks early clouds, sky, and biome tint"
			);
			check(
				ImmersiveLoading.blocksOutgoingPacket(
					(CPlayerPacket) unsafe.allocateInstance(CPlayerPacket.PositionRotationPacket.class)
				),
				"Premature CPlayerPacket is blocked during immersive loading"
			);
			check(
				ImmersiveLoading.blocksOutgoingPacket((CMoveVehiclePacket) unsafe.allocateInstance(CMoveVehiclePacket.class)),
				"Premature CMoveVehiclePacket is blocked during immersive loading"
			);
			check(
				ImmersiveLoading.blocksOutgoingPacket((CInputPacket) unsafe.allocateInstance(CInputPacket.class)),
				"Premature CInputPacket is blocked during immersive loading"
			);
			check(
				ImmersiveLoading.blocksOutgoingPacket((CEntityActionPacket) unsafe.allocateInstance(CEntityActionPacket.class)),
				"Premature CEntityActionPacket is blocked during immersive loading"
			);
			check(
				!ImmersiveLoading.blocksOutgoingPacket(
					(CConfirmTeleportPacket) unsafe.allocateInstance(CConfirmTeleportPacket.class)
				),
				"Teleport confirmation control packet remains unblocked"
			);
			check(
				!ImmersiveLoading.blocksOutgoingPacket((CKeepAlivePacket) unsafe.allocateInstance(CKeepAlivePacket.class)),
				"KeepAlive control packet remains unblocked"
			);
		} finally {
			ImmersiveLoading.reset();
			check(!ImmersiveLoading.active(), "Immersive reset leaves clean inactive state");
		}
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

		LoadingWork.frameLimit(LoadingWork.UNLIMITED_FRAMERATE_CUTOFF);
		long uncappedBudget = ((Long) budgetMethod.invoke(null, Long.valueOf(System.nanoTime()))).longValue();
		check(uncappedBudget == 8_000_000L, "Uncapped 260 FPS keeps base 8ms packet budget");
		LoadingWork.reset();
	}

	private static void verifyClassWarmupAndOptionalCompat() throws Exception {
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

	private static void setField(final Class<?> owner, final Object instance, final String name, final Object value)
		throws Exception {
		Field f = owner.getDeclaredField(name);
		f.setAccessible(true);
		f.set(instance, value);
	}

	private static byte[] readEntryBytes(final ZipFile zip, final ZipEntry entry) throws Exception {
		InputStream in = zip.getInputStream(entry);
		try {
			java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
			byte[] buf = new byte[4096];
			int read;
			while ((read = in.read(buf)) != -1) out.write(buf, 0, read);
			return out.toByteArray();
		} finally {
			in.close();
		}
	}

	private static String readEntryUtf8(final ZipFile zip, final ZipEntry entry) throws Exception {
		return new String(readEntryBytes(zip, entry), StandardCharsets.UTF_8);
	}

	private static String sha256Hex(final byte[] bytes) throws Exception {
		byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
		StringBuilder sb = new StringBuilder(digest.length * 2);
		for (byte b : digest) {
			sb.append(String.format("%02x", Integer.valueOf(b & 0xFF)));
		}
		return sb.toString();
	}

	private static void check(final boolean condition, final String message) {
		assertions++;
		if (!condition) throw new AssertionError(message);
	}
}
