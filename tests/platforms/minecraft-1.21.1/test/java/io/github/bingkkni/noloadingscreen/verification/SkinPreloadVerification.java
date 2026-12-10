package io.github.bingkkni.noloadingscreen.verification;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import io.github.bingkkni.noloadingscreen.core.LocalSkinPreloader;
import io.github.bingkkni.noloadingscreen.core.platform.ProfileLookup;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.SkinManager;
import net.minecraft.resources.ResourceLocation;

/** Deterministic futures and fake texture loader for 1.21.1 LocalSkinPreloader. */
final class SkinPreloadVerification {
	private static final UUID PLAYER_ID = new UUID(0, 1);
	private static final UUID OTHER_ID = new UUID(0, 2);
	private static int assertions;

	private SkinPreloadVerification() {}

	static void run() {
		assertions = 0;
		LocalSkinPreloader.preload(PLAYER_ID, CompletableFuture.completedFuture(null), new TestSkinManager(CompletableFuture.completedFuture(null)), Runnable::run);
		check(LocalSkinPreloader.get(PLAYER_ID) == null, "No skin before startup");
		verifyAsyncPipeline();
		verifyFallbacks();
		verifyReplacement();
		System.out.println("SkinPreloadVerification: " + assertions + " assertions passed (1.21.1 async profile/texture readiness, fallback, retention and account isolation).");
	}

	private static void verifyAsyncPipeline() {
		CompletableFuture<Object> profile = new CompletableFuture<>();
		CompletableFuture<PlayerSkin> texture = new CompletableFuture<>();
		TestSkinManager manager = new TestSkinManager(texture);
		ArrayDeque<Runnable> clientTasks = new ArrayDeque<>();
		LocalSkinPreloader.preload(PLAYER_ID, profile, manager, clientTasks::add);
		check(LocalSkinPreloader.get(PLAYER_ID) == null && manager.requests == 0 && clientTasks.isEmpty(),
			"An unresolved profile cannot block or start texture loading");
		GameProfile completeProfile = new GameProfile(PLAYER_ID, "SkinTest");
		completeProfile.getProperties().put("textures", new Property("textures", "test-texture-metadata"));
		profile.complete(ProfileLookup.result(completeProfile));
		check(manager.requests == 0 && clientTasks.size() == 1, "Profile completion schedules skin lookup on client executor");
		clientTasks.removeFirst().run();
		check(manager.requests == 1 && manager.profile == completeProfile, "Passes full original profile");
		check(LocalSkinPreloader.get(PLAYER_ID) == null, "Texture registration still pending");
		PlayerSkin readySkin = skin("preloaded", PlayerSkin.Model.SLIM);
		texture.complete(readySkin);
		for (int i = 0; i < 20; i++) {
			check(LocalSkinPreloader.get(PLAYER_ID) == readySkin, "Retains completed skin without extra lookups");
		}
		check(manager.requests == 1, "No duplicate requests");
		check(LocalSkinPreloader.get(OTHER_ID) == null, "Never exposes skin to another account");
	}

	private static void verifyFallbacks() {
		TestSkinManager manager = new TestSkinManager(CompletableFuture.completedFuture(null));
		LocalSkinPreloader.preload(PLAYER_ID, CompletableFuture.completedFuture(null), manager, Runnable::run);
		check(LocalSkinPreloader.get(PLAYER_ID) == null && manager.requests == 0, "Offline profile keeps vanilla fallback");
		LocalSkinPreloader.preload(PLAYER_ID, CompletableFuture.failedFuture(new IllegalStateException("Expected profile failure")), manager, Runnable::run);
		check(LocalSkinPreloader.get(PLAYER_ID) == null && manager.requests == 0, "Profile failure caught cleanly");
		preload(PLAYER_ID, CompletableFuture.failedFuture(new IllegalStateException("Expected texture failure")));
		check(LocalSkinPreloader.get(PLAYER_ID) == null, "Failed texture future caught cleanly");
		LocalSkinPreloader.preload(PLAYER_ID, CompletableFuture.completedFuture(ProfileLookup.result(new GameProfile(OTHER_ID, "Other"))), manager, Runnable::run);
		check(LocalSkinPreloader.get(PLAYER_ID) == null && manager.requests == 0, "Mismatched profile rejected");
	}

	private static void verifyReplacement() {
		CompletableFuture<PlayerSkin> oldTexture = new CompletableFuture<>();
		preload(PLAYER_ID, oldTexture);
		PlayerSkin replacement = skin("replacement", PlayerSkin.Model.WIDE);
		preload(OTHER_ID, CompletableFuture.completedFuture(replacement));
		oldTexture.complete(skin("old", PlayerSkin.Model.SLIM));
		check(LocalSkinPreloader.get(OTHER_ID) == replacement && LocalSkinPreloader.get(PLAYER_ID) == null,
			"Late completion from old account cannot overwrite current lookup");
	}

	private static void preload(final UUID playerId, final CompletableFuture<PlayerSkin> texture) {
		LocalSkinPreloader.preload(
			playerId,
			CompletableFuture.completedFuture(ProfileLookup.result(new GameProfile(playerId, "SkinTest"))),
			new TestSkinManager(texture),
			Runnable::run
		);
	}

	static PlayerSkin skin(final String name, final PlayerSkin.Model model) {
		return new PlayerSkin(
			ResourceLocation.fromNamespaceAndPath("noloadingscreen", "test/" + name),
			null,
			ResourceLocation.fromNamespaceAndPath("noloadingscreen", "test/" + name + "_cape"),
			ResourceLocation.fromNamespaceAndPath("noloadingscreen", "test/" + name + "_elytra"),
			model,
			false
		);
	}

	private static final class TestSkinManager extends SkinManager {
		private final CompletableFuture<PlayerSkin> texture;
		private int requests;
		private GameProfile profile;

		private TestSkinManager(final CompletableFuture<PlayerSkin> texture) {
			super(null, Path.of("."), null, Runnable::run);
			this.texture = texture;
		}

		@Override
		public CompletableFuture<PlayerSkin> getOrLoad(final GameProfile profile) {
			this.requests++;
			this.profile = profile;
			return this.texture;
		}
	}

	private static void check(final boolean condition, final String message) {
		assertions++;
		if (!condition) throw new AssertionError(message);
	}
}
