package io.github.bingkkni.noloadingscreen.verification;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.bingkkni.noloadingscreen.core.AnvilRegionReader;
import io.github.bingkkni.noloadingscreen.core.CapeState;
import io.github.bingkkni.noloadingscreen.core.LocalSkinContinuity;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.PreloadMotionState;
import io.github.bingkkni.noloadingscreen.core.PromotableClientLevel;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.TitleAnimation;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.core.platform.WorldPreloadPlatform;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import sun.misc.Unsafe;

/** 1.21.1 8-toggle config, language, preload-contract, cape, skin, and command regression suite. */
public final class SandboxVerification {
	private static int assertions;

	private SandboxVerification() {}

	public static void run() throws Exception {
		assertions = 0;
		var config = new NoLoadingScreenConfig();
		check(config.enabled && config.overlayEnterWorld && config.overlayCreateWorld && config.overlayJoinServer
			&& !config.overlayLoadNewDimension && !config.overlaySaveWorld && !config.overlayLoadNewWorld
			&& config.loadWorld && config.preloadMode
			&& config.loadNewDimension && config.saveWorld
			&& !config.joinServer && config.loadNewWorld,
			"Default config matches confirmed defaults across all 8 toggles with preloadMode ON");

		config.joinServer = true;
		check(config.singleplayerPreload() && config.multiplayerJoin(), "Enabled master switch allows preload and joinServer");
		config.loadWorld = false;
		config.createWorld = false;
		check(!config.singleplayerLoadWorld() && !config.singleplayerPreload(),
			"Preload mode is inactive whenever singleplayer loadWorld is off");
		config.loadWorld = true;
		config.enabled = false;
		check(!config.singleplayerLoadWorld() && !config.singleplayerPreload()
			&& !config.singleplayerDimension() && !config.singleplayerSave()
			&& !config.multiplayerJoin() && !config.multiplayerTransfer(),
			"Master switch overrides all six scenarios");

		Path tempConfig = Files.createTempFile("nls-legacy-config-", ".json");
		try {
			Files.writeString(
				tempConfig,
				"""
				{
				  "enabled": true,
				  "loadingOverlay": true,
				  "immersiveMode": false,
				  "placeholderFreeMove": true,
				  "allowFlightAndNoclip": true,
				  "retainWorldOnKick": true,
				  "multiplayerWaitSeconds": 45
				}
				"""
			);
			NoLoadingScreenConfig loaded = NoLoadingScreenConfig.loadFrom(tempConfig);
			check(loaded.enabled && loaded.overlayEnterWorld
				&& loaded.loadWorld && !loaded.preloadMode
				&& loaded.loadNewDimension && loaded.saveWorld
				&& !loaded.joinServer && loaded.loadNewWorld,
				"Legacy config migrates cleanly with safe defaults");
			loaded.saveTo(tempConfig);
			String saved = Files.readString(tempConfig);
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

		verifyLanguageResources();
		verifyPreloadContracts();
		verifyPlayerCapeContinuity();

		TitleAnimation normal = TitleAnimation.limit(96, 10, 70, 20, 0.0F);
		check(normal != null && normal.ticks() == 96 && normal.alpha(96, 0.0F) == 102, "Normal title duration stays unchanged");
		TitleAnimation longFadeIn = TitleAnimation.limit(539946, 199980, 199980, 199980, 0.0F);
		check(longFadeIn != null && longFadeIn.ticks() == 97 && Math.abs(longFadeIn.alpha(97, 0.0F) - 76) <= 1, "Long fade-in caps without opacity jump");
		TitleAnimation expired = TitleAnimation.limit(0, 10, 70, 20, 0.0F);
		check(expired.ticks() == 0 && expired.alpha(0, 0.0F) == 0, "Expired title has zero ticks and alpha");

		UUID id = UUID.randomUUID();
		PlayerSkin defaultSkin = DefaultPlayerSkin.get(id);
		PlayerSkin customSkin = SkinPreloadVerification.skin("custom-body", PlayerSkin.Model.SLIM);
		PlayerSkin capeSkin = new PlayerSkin(
			defaultSkin.texture(),
			null,
			ResourceLocation.fromNamespaceAndPath("noloadingscreen", "test/cape"),
			null,
			PlayerSkin.Model.WIDE,
			true
		);
		LocalSkinContinuity.clear();
		check(LocalSkinContinuity.resolve(id, customSkin, false) == customSkin, "Completed skin is remembered");
		PlayerSkin bridged = LocalSkinContinuity.resolve(id, capeSkin, true);
		check(bridged.texture().equals(customSkin.texture()) && bridged.capeTexture().equals(capeSkin.capeTexture()),
			"Pending default body bridges remembered skin while preserving current cape");
		check(LocalSkinContinuity.resolve(id, defaultSkin, false) == defaultSkin, "Resolved default skin is not overridden");
		LocalSkinContinuity.clear();

		var installed = PlaceholderWorld.class.getDeclaredField("installed");
		installed.setAccessible(true);
		boolean previous = installed.getBoolean(null);
		try {
			installed.setBoolean(null, true);
			boolean enabled = NoLoadingScreenConfig.get().enabled;
			try {
				NoLoadingScreenConfig.get().enabled = false;
				check(NoLoadingScreen.isLoading(), "Disabling mod inside retained scene keeps outgoing-message guards");
			} finally {
				NoLoadingScreenConfig.get().enabled = enabled;
			}
		} finally {
			installed.setBoolean(null, previous);
		}
		for (String cmd : new String[]{"/nls", "/noloadingscreen", "/noloadscreens", " /nls "}) {
			check(SettingsCommand.matches(cmd), "SettingsCommand recognizes " + cmd);
		}
		check(!SettingsCommand.matches("/nls extra") && !SettingsCommand.matches("/gamemode creative"),
			"SettingsCommand ignores unrelated commands");
		check(!SettingsCommand.execute("/say unchanged"), "Unrelated commands are not executed");
		System.out.println("SandboxVerification: " + assertions + " assertions passed (1.21.1 8-toggle config, lang, preload contracts, cape/skin continuity, title animation, settings command).");
	}

	private static void verifyPlayerCapeContinuity() throws Exception {
		var unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
		unsafeField.setAccessible(true);
		Unsafe unsafe = (Unsafe) unsafeField.get(null);
		LocalPlayer source = (LocalPlayer) unsafe.allocateInstance(LocalPlayer.class);
		source.xCloak = 0.0;
		source.yCloak = 80.0;
		source.zCloak = -0.75;
		source.xCloakO = 0.0;
		source.yCloakO = 80.0;
		source.zCloakO = -0.60;
		source.walkDist = 4.2F;
		source.walkDistO = 4.0F;
		source.bob = 0.08F;
		source.oBob = 0.07F;
		Vec3 anchor = new Vec3(0.0, 80.0, 0.0);
		CapeState.Snapshot snapshot = ((CapeState) source).nls$capture(anchor);
		check(snapshot.current().z < -0.5, "Cape offset captured relative to player");

		LocalPlayer target = (LocalPlayer) unsafe.allocateInstance(LocalPlayer.class);
		Vec3 serverAnchor = new Vec3(1024.0, 64.0, -512.0);
		((CapeState) target).nls$restore(snapshot, serverAnchor, 90.0F);
		CapeState.Snapshot rotated = ((CapeState) target).nls$capture(serverAnchor);
		near(rotated.current(), snapshot.current().yRot((float) -Math.PI / 2), "Server yaw rotates relative cape offset");
		check(rotated.walk() == snapshot.walk() && rotated.bob() == snapshot.bob(), "Cape restore preserves walkDist and bob");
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
		check(zhPreload.split("\n", -1).length == 2 && enPreload.split("\n", -1).length == 2,
			"Preload mode tooltips preserve real two-line newline split in ZH and EN");
	}

	private static JsonObject readLang(final String path) throws Exception {
		try (InputStream in = SandboxVerification.class.getResourceAsStream(path)) {
			check(in != null, "Language resource exists: " + path);
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	private static void verifyPreloadContracts() {
		check(PromotableClientLevel.class.isAssignableFrom(ClientLevel.class),
			"1.21.1 ClientLevel implements PromotableClientLevel");
		check(WorldPreloadPlatform.currentDataVersion() > 0, "1.21.1 exposes valid DataVersion");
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

	private static void near(final Vec3 actual, final Vec3 expected, final String message) {
		check(actual.distanceTo(expected) < 1.0E-5, message);
	}

	private static void check(final boolean value, final String message) {
		assertions++;
		if (!value) throw new AssertionError(message);
	}
}
