package io.github.bingkkni.noloadingscreen.core.platform;

import com.mojang.authlib.GameProfile;
import io.github.bingkkni.noloadingscreen.core.PlaceholderConnection;
import io.github.bingkkni.noloadingscreen.core.PreloadLevelTarget;
import io.github.bingkkni.noloadingscreen.core.mixin.ClientPlayNetHandlerAccessor;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.multiplayer.PlayerController;
import net.minecraft.client.network.play.ClientPlayNetHandler;
import net.minecraft.client.util.ClientRecipeBook;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.Fluids;
import net.minecraft.profiler.IProfiler;
import net.minecraft.stats.StatisticsManager;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagRegistryManager;
import net.minecraft.util.RegistryKey;
import net.minecraft.util.registry.DynamicRegistries;
import net.minecraft.util.registry.Registry;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DimensionType;
import net.minecraft.world.World;

/** Synthesises an isolated client world and offline player on Minecraft 1.16.5. */
public final class SceneFactory {
	private static final long NOON = 6000L;

	public static final class Scene {
		private final ClientWorld level;
		private final ClientPlayNetHandler listener;

		public Scene(final ClientWorld level, final ClientPlayNetHandler listener) {
			this.level = level;
			this.listener = listener;
		}

		public ClientWorld level() {
			return this.level;
		}

		public ClientPlayNetHandler listener() {
			return this.listener;
		}
	}

	private SceneFactory() {}

	public static Scene createLevel(
		final Minecraft minecraft,
		final PlaceholderConnection connection,
		final DynamicRegistries.Impl registries,
		@Nullable final DimensionType dimensionType,
		@Nullable final RegistryKey<World> dimension,
		final int radius
	) {
		return createLevel(
			minecraft, connection, registries, dimensionType, dimension,
			radius, false, false, false, 0L, null
		);
	}

	public static Scene createLevel(
		final Minecraft minecraft,
		final PlaceholderConnection connection,
		final DynamicRegistries.Impl registries,
		@Nullable final DimensionType dimensionType,
		@Nullable final RegistryKey<World> dimension,
		final int chunkRadius,
		final boolean hardcore,
		final boolean isFlat,
		final boolean isDebug,
		final long biomeZoomSeed,
		@Nullable final WorldPreloadPlatform.WorldEnvironment environment
	) {
		ensureClientTagsBound();
		GameProfile profile = minecraft.getUser().getGameProfile();
		if (profile.getId() == null) {
			profile = new GameProfile(PlayerEntity.createPlayerUUID(profile), profile.getName());
		}
		ClientPlayNetHandler listener = new ClientPlayNetHandler(minecraft, null, connection, profile);
		((ClientPlayNetHandlerAccessor) listener).nls$setRegistryAccess(registries);
		connection.attach(listener);

		DimensionType type = dimensionType != null
			? dimensionType
			: registries.registryOrThrow(Registry.DIMENSION_TYPE_REGISTRY).getOrThrow(DimensionType.OVERWORLD_LOCATION);

		ClientWorld.ClientWorldInfo levelData =
			new ClientWorld.ClientWorldInfo(Difficulty.NORMAL, hardcore, isFlat);
		long initialTicks = environment != null ? environment.overworldTicks() : NOON;
		levelData.setGameTime(initialTicks);
		levelData.setDayTime(initialTicks);

		ClientWorld level = new ClientWorld(
			listener,
			levelData,
			dimension != null ? dimension : World.OVERWORLD,
			type,
			chunkRadius,
			new Supplier<IProfiler>() {
				@Override
				public IProfiler get() {
					return minecraft.getProfiler();
				}
			},
			minecraft.levelRenderer,
			isDebug,
			biomeZoomSeed
		);
		if (environment != null) {
			level.setRainLevel(environment.rainLevel());
			level.setThunderLevel(environment.thunderLevel());
		}
		((PreloadLevelTarget) listener).nls$bindLevel(level);
		return new Scene(level, listener);
	}

	public static ClientPlayerEntity createPlayer(final PlayerController controller, final ClientWorld level) {
		return controller.createPlayer(level, new StatisticsManager(), new ClientRecipeBook());
	}

	private static void ensureClientTagsBound() {
		try {
			FluidTags.WATER.contains(Fluids.EMPTY);
		} catch (IllegalStateException unbound) {
			TagRegistryManager.resetAllToEmpty();
		}
	}
}
