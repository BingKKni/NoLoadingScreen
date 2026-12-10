package io.github.bingkkni.noloadingscreen.core;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.multiplayer.PlayerController;
import net.minecraft.client.world.ClientWorld;

/** Snapshot of the outgoing world taken right before vanilla clears client fields (Java 8). */
final class OutgoingWorld {
	private final ClientWorld level;
	private final ClientPlayerEntity player;
	@Nullable private final PlayerController gameMode;
	@Nullable private final PlaceholderPermissions permissions;

	OutgoingWorld(
		final ClientWorld level,
		final ClientPlayerEntity player,
		@Nullable final PlayerController gameMode,
		@Nullable final PlaceholderPermissions permissions
	) {
		this.level = level;
		this.player = player;
		this.gameMode = gameMode;
		this.permissions = permissions;
	}

	ClientWorld level() {
		return this.level;
	}

	ClientPlayerEntity player() {
		return this.player;
	}

	@Nullable
	static OutgoingWorld capture() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.level != null && minecraft.player != null && !minecraft.player.isDeadOrDying()
			? new OutgoingWorld(
				minecraft.level,
				minecraft.player,
				minecraft.gameMode,
				PlaceholderPermissions.capture(minecraft.player, minecraft.gameMode)
			)
			: null;
	}

	boolean install(final boolean dismissScreen) {
		return this.permissions == null
			? PlaceholderWorld.adopt(this.level, this.player, this.gameMode, dismissScreen)
			: PlaceholderWorld.adopt(this.level, this.player, this.gameMode, dismissScreen, this.permissions);
	}
}
