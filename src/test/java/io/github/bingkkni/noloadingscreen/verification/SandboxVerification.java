package io.github.bingkkni.noloadingscreen.verification;

import io.github.bingkkni.noloadingscreen.core.CapeState;
import io.github.bingkkni.noloadingscreen.core.LocalSkinContinuity;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.TitleAnimation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.client.entity.ClientAvatarState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.phys.Vec3;

/** Shared visual-state, command, config, title animation, and skin-continuity regression suite. */
public final class SandboxVerification {
	private static int assertions;

	public static void run() throws Exception {
		var config = new NoLoadingScreenConfig();
		check(config.enabled && !config.loadingOverlay, "Default config has enabled=true and loadingOverlay=false");

		// Legacy config backward compatibility: unknown historical keys load silently and save cleanly.
		Path tempConfig = Files.createTempFile("nls-legacy-config-", ".json");
		try {
			Files.writeString(
				tempConfig,
				"""
				{
				  "enabled": true,
				  "loadingOverlay": true,
				  "placeholderFreeMove": true,
				  "allowFlightAndNoclip": true,
				  "retainWorldOnKick": true,
				  "multiplayerWaitSeconds": 45
				}
				"""
			);
			NoLoadingScreenConfig loaded = NoLoadingScreenConfig.loadFrom(tempConfig);
			check(loaded.enabled && loaded.loadingOverlay, "Legacy config preserves supported fields");
			loaded.saveTo(tempConfig);
			String saved = Files.readString(tempConfig);
			check(
				saved.contains("\"enabled\"") && saved.contains("\"loadingOverlay\"")
					&& !saved.contains("retainWorldOnKick")
					&& !saved.contains("allowFlightAndNoclip")
					&& !saved.contains("placeholderFreeMove")
					&& !saved.contains("multiplayerWaitSeconds"),
				"Saving config outputs clean two-field JSON"
			);
		} finally {
			Files.deleteIfExists(tempConfig);
		}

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
		System.out.println("SandboxVerification: " + assertions + " assertions passed (config compat, cape/skin continuity, title animation, settings command).");
	}

	private static void near(final Vec3 actual, final Vec3 expected, final String message) {
		check(actual.distanceTo(expected) < 1.0E-5, message);
	}

	private static void check(final boolean value, final String message) {
		assertions++;
		if (!value) throw new AssertionError(message);
	}
}
