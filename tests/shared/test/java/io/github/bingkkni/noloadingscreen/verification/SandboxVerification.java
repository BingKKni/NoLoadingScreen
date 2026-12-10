package io.github.bingkkni.noloadingscreen.verification;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.bingkkni.noloadingscreen.core.CapeState;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.ImmersiveStage;
import io.github.bingkkni.noloadingscreen.core.LocalSkinContinuity;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.TitleAnimation;
import io.github.bingkkni.noloadingscreen.core.platform.ImmersivePlatform;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.client.entity.ClientAvatarState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import sun.misc.Unsafe;

/** Shared visual-state, command, 8-toggle config, language, immersive-gate, and continuity regression suite. */
public final class SandboxVerification {
	private static int assertions;

	public static void run() throws Exception {
		var config = new NoLoadingScreenConfig();
		check(config.enabled && !config.loadingOverlay
			&& config.loadWorld && !config.immersiveMode
			&& config.loadNewDimension && config.saveWorld
			&& !config.joinServer && config.loadNewWorld,
			"Default 1.3 config matches confirmed defaults across all 8 toggles");

		// Master switch and loadWorld -> immersiveMode dependency hierarchy
		config.immersiveMode = true;
		config.joinServer = true;
		check(config.singleplayerImmersive() && config.multiplayerJoin(), "Enabled master switch allows immersive and joinServer");
		config.loadWorld = false;
		check(!config.singleplayerLoadWorld() && !config.singleplayerImmersive(),
			"Immersive mode is inactive whenever singleplayer loadWorld is off");
		config.setLoadWorld(false);
		check(!config.immersiveMode, "Turning off loadWorld forces immersiveMode off");
		config.setImmersiveMode(true);
		check(!config.immersiveMode, "Enabling immersiveMode is ignored while loadWorld is off");
		config.setLoadWorld(true);
		config.setImmersiveMode(true);
		check(config.immersiveMode, "Enabling immersiveMode succeeds once loadWorld is on");
		config.immersiveMode = false;
		config.enabled = false;
		check(!config.singleplayerLoadWorld() && !config.singleplayerImmersive()
			&& !config.singleplayerDimension() && !config.singleplayerSave()
			&& !config.multiplayerJoin() && !config.multiplayerTransfer(),
			"Master switch overrides all six scenarios");

		// Legacy 1.2 / 1.1 config backward compatibility & migration
		Path tempConfig = Files.createTempFile("nls-legacy-config-", ".json");
		try {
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
			check(loaded.enabled && loaded.loadingOverlay
				&& !loaded.loadWorld && !loaded.immersiveMode
				&& loaded.loadNewDimension && loaded.saveWorld
				&& !loaded.joinServer && loaded.loadNewWorld,
				"Config load normalizes immersiveMode off when loadWorld is false");
			loaded.setLoadWorld(true);
			check(loaded.loadWorld && !loaded.immersiveMode, "Re-enabling loadWorld keeps immersiveMode off until toggled");
			loaded.saveTo(tempConfig);
			String saved = Files.readString(tempConfig);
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

		verifyLanguageResources();
		verifyImmersiveDecorationsAndPacketGates();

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
		System.out.println("SandboxVerification: " + assertions + " assertions passed (8-toggle config, lang, immersive gates, cape/skin continuity, title animation, settings command).");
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
		check(zhImmersive.equals("启用预加载模式机制，让区块提前在眼前触达。\n这会改变世界载入机制，可能会出现意外状况（如提前移动导致出生点位置错误），请谨慎启用！"),
			"ZH immersiveMode tooltip matches preload description");
		check(zhImmersive.split("\n", -1).length == 2 && enImmersive.split("\n", -1).length == 2,
			"Immersive mode tooltips preserve real two-line newline split in ZH and EN");
	}

	private static JsonObject readLang(final String path) throws Exception {
		try (InputStream in = NoLoadingScreen.class.getResourceAsStream(path)) {
			check(in != null, "Language resource exists: " + path);
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	private static void verifyImmersiveDecorationsAndPacketGates() throws Exception {
		var bootstrappedField = net.minecraft.server.Bootstrap.class.getDeclaredField("isBootstrapped");
		bootstrappedField.setAccessible(true);
		if (bootstrappedField.getBoolean(null)) {
			check(ImmersivePlatform.isDeferredDecoration(Blocks.SHORT_GRASS.defaultBlockState()), "Short grass is deferred in Stage 6");
			check(ImmersivePlatform.isDeferredDecoration(Blocks.TALL_GRASS.defaultBlockState()), "Tall grass is deferred in Stage 6");
			check(ImmersivePlatform.isDeferredDecoration(Blocks.POPPY.defaultBlockState()), "Poppy flower is deferred in Stage 6");
			check(ImmersivePlatform.isDeferredDecoration(Blocks.ANVIL.defaultBlockState()), "Solid AnvilBlock is deferred in Stage 6");
			check(ImmersivePlatform.isDeferredDecoration(Blocks.SEAGRASS.defaultBlockState()), "Aquatic seagrass is deferred in Stage 6");
			check(!ImmersivePlatform.isDeferredDecoration(Blocks.STONE.defaultBlockState()), "Basic stone terrain stays in Stage 6");
			check(!ImmersivePlatform.isDeferredDecoration(Blocks.OAK_LOG.defaultBlockState()), "Tree logs stay in Stage 6");
			check(!ImmersivePlatform.isDeferredDecoration(Blocks.OAK_LEAVES.defaultBlockState()), "Tree leaves stay in Stage 6");
		}

		var unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
		unsafeField.setAccessible(true);
		Unsafe unsafe = (Unsafe) unsafeField.get(null);
		try {
			ImmersiveLoading.beginSession();
			check(ImmersiveLoading.stage() == ImmersiveStage.STAGE_1_BLACK_VOID, "Immersive session starts in Stage 1 black void");
			check(ImmersiveLoading.forcesBlackClear() && !ImmersiveLoading.allowsCloudsPass() && !ImmersiveLoading.allowsSkyPass(),
				"Stage 1 forces black clear and blocks early clouds and sky");
			check(ImmersiveLoading.blocksOutgoingPacket((ServerboundMovePlayerPacket) unsafe.allocateInstance(ServerboundMovePlayerPacket.StatusOnly.class)),
				"Premature player movement packet is blocked during immersive loading");
			check(ImmersiveLoading.blocksOutgoingPacket((ServerboundPlayerLoadedPacket) unsafe.allocateInstance(ServerboundPlayerLoadedPacket.class)),
				"Premature ServerboundPlayerLoadedPacket is blocked during immersive loading");
			check(!ImmersiveLoading.blocksOutgoingPacket((ServerboundAcceptTeleportationPacket) unsafe.allocateInstance(ServerboundAcceptTeleportationPacket.class)),
				"Teleport confirmation control packet remains unblocked");
			check(!ImmersiveLoading.blocksOutgoingPacket((ServerboundKeepAlivePacket) unsafe.allocateInstance(ServerboundKeepAlivePacket.class)),
				"KeepAlive control packet remains unblocked");
			check(!ImmersiveLoading.blocksOutgoingPacket((ServerboundChunkBatchReceivedPacket) unsafe.allocateInstance(ServerboundChunkBatchReceivedPacket.class)),
				"Chunk batch acknowledgement packet remains unblocked");
		} finally {
			ImmersiveLoading.reset();
			check(!ImmersiveLoading.active(), "Immersive reset leaves clean inactive state");
		}
	}

	private static void near(final Vec3 actual, final Vec3 expected, final String message) {
		check(actual.distanceTo(expected) < 1.0E-5, message);
	}

	private static void check(final boolean value, final String message) {
		assertions++;
		if (!value) throw new AssertionError(message);
	}
}
