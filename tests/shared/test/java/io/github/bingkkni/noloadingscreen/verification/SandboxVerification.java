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
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.github.bingkkni.noloadingscreen.core.LoadingScenario;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.TitleAnimation;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.client.entity.ClientAvatarState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.phys.Vec3;

/** Exercises visual state, settings, translations, preload gates and continuity. */
public final class SandboxVerification {
	private static int assertions;

	public static void run() throws Exception {
		var config = new NoLoadingScreenConfig();
		check(config.enabled && config.overlayEnterWorld && config.overlayCreateWorld && config.overlayJoinServer
			&& !config.overlayLoadNewDimension && !config.overlaySaveWorld && !config.overlayLoadNewWorld
			&& config.loadWorld && config.createWorld && config.preloadMode
			&& config.loadNewDimension && config.saveWorld
			&& !config.joinServer && config.loadNewWorld,
			"Default feature and overlay policies match the scenario defaults");
		check(!config.showsOverlay(LoadingScenario.MULTIPLAYER_JOIN_SERVER) && config.overlayJoinServer,
			"A disabled feature suppresses the overlay without altering its preference");

		// Master switch and loadWorld -> preloadMode dependency hierarchy
		config.joinServer = true;
		check(config.singleplayerPreload() && config.multiplayerJoin(), "Enabled master switch allows preload and joinServer");
		config.loadWorld = false;
		check(!config.singleplayerLoadWorld() && !config.singleplayerPreload()
			&& config.singleplayerAnyWorldLoad() && config.singleplayerCreatePreload()
			&& config.showsOverlay(LoadingScenario.SINGLEPLAYER_CREATE_WORLD),
			"Creation can preload and show its overlay independently of entering a world");
		config.createWorld = false;
		config.normalize();
		check(!config.preloadMode, "Disabling both world-load scenarios forces preload off");
		config.setPreloadMode(true);
		check(!config.preloadMode, "Enabling preloadMode is ignored while loadWorld is off");
		config.setLoadWorld(true);
		config.setPreloadMode(true);
		check(config.preloadMode, "Enabling preloadMode succeeds once loadWorld is on");
		config.preloadMode = false;
		config.enabled = false;
		check(!config.singleplayerLoadWorld() && !config.singleplayerPreload()
			&& !config.singleplayerDimension() && !config.singleplayerSave()
			&& !config.multiplayerJoin() && !config.multiplayerTransfer(),
			"Master switch overrides all six scenarios");

		// Legacy config backward compatibility & migration (immersiveMode -> preloadMode)
		Path tempConfig = Files.createTempFile("nls-legacy-config-", ".json");
		try {
			Files.writeString(
				tempConfig,
				"""
				{
				  "enabled": true,
				  "loadingOverlay": true,
				  "loadWorld": true,
				  "immersiveMode": true
				}
				"""
			);
			NoLoadingScreenConfig migrated = NoLoadingScreenConfig.loadFrom(tempConfig);
			check(migrated.overlayEnterWorld && migrated.overlayCreateWorld && migrated.overlayLoadNewDimension
				&& migrated.overlaySaveWorld && migrated.overlayJoinServer && migrated.overlayLoadNewWorld,
				"Legacy overlay enabled migrates to every overlay scenario");
			check(migrated.preloadMode && migrated.loadWorld, "Legacy immersiveMode key migrates to preloadMode");

			Files.writeString(tempConfig, "{\"loadingOverlay\":false}");
			NoLoadingScreenConfig defaults = NoLoadingScreenConfig.loadFrom(tempConfig);
			check(defaults.overlayEnterWorld && defaults.overlayCreateWorld && defaults.overlayJoinServer
				&& !defaults.overlayLoadNewDimension && !defaults.overlaySaveWorld && !defaults.overlayLoadNewWorld,
				"Legacy overlay disabled retains the new defaults");

			Files.writeString(tempConfig, "{\"loadWorld\":false,\"createWorld\":true,\"loadingOverlay\":true,\"overlayEnterWorld\":false}");
			NoLoadingScreenConfig split = NoLoadingScreenConfig.loadFrom(tempConfig);
			check(!split.loadWorld && split.singleplayerCreatePreload() && !split.overlayEnterWorld && !split.overlaySaveWorld,
				"Explicit settings override legacy migrations");

			Files.writeString(
				tempConfig,
				"""
				{
				  "enabled": true,
				  "loadingOverlay": true,
				  "loadWorld": false,
				  "immersiveMode": true,
				  "placeholderFreeMove": true,
				  "allowFlightAndNoclip": true,
				  "retainWorldOnKick": true,
				  "multiplayerWaitSeconds": 45
				}
				"""
			);
			NoLoadingScreenConfig loaded = NoLoadingScreenConfig.loadFrom(tempConfig);
			check(loaded.enabled && loaded.overlayEnterWorld
				&& !loaded.loadWorld && !loaded.createWorld && !loaded.preloadMode
				&& loaded.loadNewDimension && loaded.saveWorld
				&& !loaded.joinServer && loaded.loadNewWorld,
				"Config load normalizes preloadMode off when loadWorld is false");
			loaded.setLoadWorld(true);
			check(loaded.loadWorld && !loaded.preloadMode, "Re-enabling loadWorld keeps preloadMode off until toggled");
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
				"Saving config persists scenario settings and strips obsolete keys"
			);
		} finally {
			Files.deleteIfExists(tempConfig);
		}

		verifyLanguageResources();
		verifyPreloadMotionContracts();

		// Cape continuity
		var state = new ClientAvatarState();
		Vec3 position = new Vec3(0, 80, 0);
		state.tick(position, Vec3.ZERO);
		for (int i = 0; i < 40; i++) {
			position = position.add(0, 0, .28);
			state.tick(position, new Vec3(0, 0, .28));
			state.addWalkDistance(.168F);
			state.updateBob(.1F);
		}
		CapeState.Snapshot moving = ((CapeState) state).nls$capture(position);
		check(moving.current().z < -.5, "Walking cape lags behind the body");
		check(!moving.current().equals(moving.previous()), "Cape interpolation retains its last two positions");
		var incoming = new ClientAvatarState();
		Vec3 serverPosition = new Vec3(4096, -20, -3000);
		((CapeState) incoming).nls$restore(moving, serverPosition, 0);
		CapeState.Snapshot copied = ((CapeState) incoming).nls$capture(serverPosition);
		near(copied.current(), moving.current(), "New world keeps relative cape position");
		near(copied.previous(), moving.previous(), "New world keeps cape velocity/interpolation");
		check(copied.walk() == moving.walk() && copied.bob() == moving.bob(), "Handoff does not restart walk/bob phase");
		incoming.tick(serverPosition, Vec3.ZERO);
		check(((CapeState) incoming).nls$capture(serverPosition).current().length() > .2, "First real tick settles instead of snapping");
		((CapeState) incoming).nls$restore(moving, serverPosition, 90);
		near(((CapeState) incoming).nls$capture(serverPosition).current(), moving.current().yRot((float) -Math.PI / 2), "Server yaw rotates relative cape offset");

		// TitleAnimation clamping without opacity jump (including fractional tick precision)
		TitleAnimation normal = TitleAnimation.limit(96, 10, 70, 20, 0.0F);
		check(normal != null && normal.ticks() == 96 && normal.alpha(96, 0.0F) == 102, "Normal title duration stays unchanged");
		TitleAnimation longFadeIn = TitleAnimation.limit(539946, 199980, 199980, 199980, 0.0F);
		check(longFadeIn != null && longFadeIn.ticks() == 97 && Math.abs(longFadeIn.alpha(97, 0.0F) - 76) <= 1, "Long fade-in caps to vanilla max without opacity jump");
		TitleAnimation longFadeOut = TitleAnimation.limit(139986, 10, 70, 199980, 0.0F);
		check(longFadeOut != null && longFadeOut.ticks() == 14 && Math.abs(longFadeOut.alpha(14, 0.0F) - 178) <= 1, "Long fade-out caps to 20-tick rate preserving opacity");
		TitleAnimation fractional = TitleAnimation.limit(2667, 1000, 1000, 1000, 0.375F);
		check(fractional != null, "Fractional fade-in remains active");
		int alphaBefore = (int) (((3000 - (2667 - 0.375)) * 255.0) / 1000.0);
		check(Math.abs(fractional.alpha(fractional.ticks(), 0.375F) - alphaBefore) <= 1, "Fractional-tick clamping preserves exact frame opacity");
		TitleAnimation repeated = TitleAnimation.limit(
			fractional.remainingAtTick(fractional.ticks()), fractional.fadeIn(), fractional.stay(), fractional.fadeOut(), 0.375F
		);
		check(repeated != null && repeated.ticks() == fractional.ticks(), "Repeated transfers do not re-quantize retained title");
		TitleAnimation expired = TitleAnimation.limit(0, 10, 70, 20, 0.0F);
		check(expired.ticks() == 0 && expired.alpha(0, 0.0F) == 0, "Expired title has zero ticks and alpha");

		// LocalSkinContinuity
		UUID id = UUID.randomUUID();
		PlayerSkin defaultSkin = DefaultPlayerSkin.get(id);
		PlayerSkin customSkin = SkinPreloadVerification.skin("custom-body", PlayerModelType.SLIM);
		PlayerSkin capeSkin = new PlayerSkin(defaultSkin.body(), customSkin.body(), null, PlayerModelType.WIDE, true);
		LocalSkinContinuity.clear();
		check(LocalSkinContinuity.resolve(id, customSkin, false) == customSkin, "Completed skin is remembered");
		PlayerSkin bridged = LocalSkinContinuity.resolve(id, capeSkin, true);
		check(bridged.body().equals(customSkin.body()) && bridged.cape().equals(capeSkin.cape()), "Pending default body bridges remembered skin while preserving current cape");
		check(LocalSkinContinuity.resolve(id, defaultSkin, false) == defaultSkin, "Resolved default skin is not overridden");
		LocalSkinContinuity.clear();

		// Loading guard and SettingsCommand
		var installed = PlaceholderWorld.class.getDeclaredField("installed");
		installed.setAccessible(true);
		boolean previous = installed.getBoolean(null);
		try {
			installed.setBoolean(null, true);
			boolean enabled = NoLoadingScreenConfig.get().enabled;
			try {
				NoLoadingScreenConfig.get().enabled = false;
				check(NoLoadingScreen.isLoading(), "Disabling the mod inside a retained scene cannot release outgoing-message guards");
			} finally {
				NoLoadingScreenConfig.get().enabled = enabled;
			}
		} finally {
			installed.setBoolean(null, previous);
		}
		for (String cmd : new String[]{"/nls", "/noloadingscreen", "/noloadscreens", " /nls "}) {
			check(SettingsCommand.matches(cmd), "SettingsCommand recognizes " + cmd);
		}
		check(!SettingsCommand.matches("/nls extra") && !SettingsCommand.matches("/gamemode creative") && !SettingsCommand.matches("/say hi"),
			"SettingsCommand ignores unrelated or extra-argument commands");
		check(!SettingsCommand.execute("/say unchanged"), "Unrelated commands are not executed");
		var local = SettingsCommand.complete("/n", 2).join().getList();
		check(local.size() == 3 && local.stream().allMatch(s -> SettingsCommand.matches(s.apply("/n"))),
			"Local completions replace the prefix with each settings alias");
		var remote = new SuggestionsBuilder("/n", 1).suggest("nls").suggest("native").buildFuture();
		var merged = SettingsCommand.merge("/n", 2, remote).join().getList();
		check(merged.size() == 4 && merged.stream().anyMatch(s -> s.getText().equals("native")),
			"Merged completions retain remote commands and deduplicate an overlapping alias");
		check(SettingsCommand.highlight("/nls", null).getReader().getCursor() == 4
			&& SettingsCommand.highlight("/nl", null).getReader().getCursor() == 3
			&& SettingsCommand.highlight("/unknown", null) == null,
			"Settings commands and their prefixes do not receive an unparsed highlight");
		System.out.println("SandboxVerification: " + assertions + " assertions passed (8-toggle config, lang, preload gates, cape/skin continuity, title animation, settings command).");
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
		check("预加载模式".equals(zh.get("noloadingscreen.option.preloadMode").getAsString()), "ZH preloadMode label matches spec");
		check("Preload Mode".equals(en.get("noloadingscreen.option.preloadMode").getAsString()), "EN preloadMode label matches spec");
		String zhPreload = zh.get("noloadingscreen.option.preloadMode.tooltip").getAsString();
		String enPreload = en.get("noloadingscreen.option.preloadMode.tooltip").getAsString();
		check(zhPreload.split("\n", -1).length == 2 && enPreload.split("\n", -1).length == 2,
			"Preload mode tooltips preserve real two-line newline split in ZH and EN");
	}

	private static JsonObject readLang(final String path) throws Exception {
		try (InputStream in = NoLoadingScreen.class.getResourceAsStream(path)) {
			check(in != null, "Language resource exists: " + path);
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	private static void verifyPreloadMotionContracts() {
		long[] spiral = AnvilRegionReader.spiralChunks(3, -2, 2);
		check(spiral.length == 25, "Preload spiral covers 5x5 chunks");
		check(AnvilRegionReader.unpackX(spiral[0]) == 3 && AnvilRegionReader.unpackZ(spiral[0]) == -2,
			"Preload spiral begins at spawn chunk");
		PreloadMotionState nan = new PreloadMotionState(
			"minecraft:overworld", Double.NaN, 64.0, 0.0, 0.0, 64.0, 0.0,
			0.0, 0.0, 0.0, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F,
			false, false, true, false, false, true
		);
		check(!nan.isFinite(), "PreloadMotionState rejects non-finite coordinates");
	}

	private static void near(final Vec3 actual, final Vec3 expected, final String message) {
		check(actual.distanceTo(expected) < 1.0E-5, message);
	}

	private static void check(final boolean value, final String message) {
		assertions++;
		if (!value) throw new AssertionError(message);
	}
}
