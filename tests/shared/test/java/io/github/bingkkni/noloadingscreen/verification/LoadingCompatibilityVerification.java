package io.github.bingkkni.noloadingscreen.verification;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.bingkkni.noloadingscreen.compat.SodiumCompatibility;
import io.github.bingkkni.noloadingscreen.core.PlaceholderConnection;
import io.github.bingkkni.noloadingscreen.core.PlaceholderRegistries;
import io.github.bingkkni.noloadingscreen.core.platform.SceneFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;

/** Optional checks against unmodified renderer/networking jars, without a GPU. */
final class LoadingCompatibilityVerification {
	static void run() throws Exception {
		check(SodiumCompatibility.enabled(), "Sodium compatibility activates dynamically");
		check(
			Arrays.stream(LevelExtractor.class.getDeclaredMethods())
				.anyMatch(m -> m.getName().contains("nls$detachBeforeWorldReplacement")),
			"Non-intrusive Sodium world handoff mixin applied to LevelExtractor"
		);
		SodiumCompatibility.prepareClasses();
		Method transfer = Arrays.stream(ClientPacketListener.class.getDeclaredMethods())
			.filter(m -> m.getName().contains("nls$configurationStarted")).findFirst().orElseThrow();
		check(transfer.getParameterTypes()[1] == Operation.class, "Adoption wraps the whole handler, after ViaFabricPlus RETURN hooks");
		check(Arrays.stream(ClientPacketListener.class.getDeclaredMethods()).anyMatch(m -> m.getName().contains("enableAutoRead")),
			"The actual ViaFabricPlus live-channel tail is present");
		verifyStrictDeferenceNetworkingCleanup();
		System.out.println("Loading compatibility checks passed with Sodium "
			+ FabricLoader.getInstance().getModContainer("sodium").orElseThrow().getMetadata().getVersion());
	}

	private static void verifyStrictDeferenceNetworkingCleanup() throws Exception {
		boolean guardRemoved;
		try {
			Class.forName("io.github.bingkkni.noloadingscreen.core.PlayAddonGuard");
			guardRemoved = false;
		} catch (ClassNotFoundException expected) {
			guardRemoved = true;
		}
		check(guardRemoved, "Reflective PlayAddonGuard has been eliminated in favor of vanilla disconnect retirement");

		Class<?> networking = Class.forName("net.fabricmc.fabric.impl.networking.client.ClientNetworkingImpl");
		Field slot = Arrays.stream(networking.getDeclaredFields()).filter(f -> Modifier.isStatic(f.getModifiers())
			&& f.getType().getSimpleName().equals("ClientPlayNetworkAddon")).findFirst().orElseThrow();
		slot.setAccessible(true);
		check(slot.get(null) == null, "Fabric play addon slot starts empty");

		RegistryAccess.Frozen registries = PlaceholderRegistries.ready();
		if (registries != null && Minecraft.getInstance() != null && Minecraft.getInstance().getUser() != null) {
			PlaceholderConnection offline = new PlaceholderConnection();
			SceneFactory.Scene scene = SceneFactory.createLevel(
				Minecraft.getInstance(),
				offline,
				registries,
				FeatureFlags.DEFAULT_FLAGS,
				registries.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD),
				Level.OVERWORLD,
				2,
				63
			);
			offline.retire(scene.listener());
			check(slot.get(null) == null, "Vanilla PlaceholderConnection.retire clears Fabric play addon without reflection");
		}
	}

	private static void check(final boolean condition, final String message) {
		if (!condition) throw new AssertionError(message);
	}
}
