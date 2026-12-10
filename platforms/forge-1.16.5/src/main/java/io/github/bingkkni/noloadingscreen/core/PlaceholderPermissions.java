package io.github.bingkkni.noloadingscreen.core;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.multiplayer.PlayerController;
import net.minecraft.client.network.play.NetworkPlayerInfo;
import net.minecraft.entity.player.PlayerAbilities;
import net.minecraft.world.GameType;

/** Preserves the player's server-assigned game mode and abilities across world adoption (Java 8). */
final class PlaceholderPermissions {
	private final GameType mode;
	private final boolean mayfly;
	private final boolean flying;
	private final boolean instabuild;
	private final boolean mayBuild;
	private final boolean invulnerable;
	private final float walkingSpeed;
	private final float flyingSpeed;

	PlaceholderPermissions(
		final GameType mode,
		final boolean mayfly,
		final boolean flying,
		final boolean instabuild,
		final boolean mayBuild,
		final boolean invulnerable,
		final float walkingSpeed,
		final float flyingSpeed
	) {
		this.mode = mode;
		this.mayfly = mayfly;
		this.flying = flying;
		this.instabuild = instabuild;
		this.mayBuild = mayBuild;
		this.invulnerable = invulnerable;
		this.walkingSpeed = walkingSpeed;
		this.flyingSpeed = flyingSpeed;
	}

	static PlaceholderPermissions capture(
		final ClientPlayerEntity player, @Nullable final PlayerController controller
	) {
		GameType mode = controller != null ? controller.getPlayerMode() : GameType.SURVIVAL;
		if (controller == null && player.connection != null) {
			NetworkPlayerInfo info = player.connection.getPlayerInfo(player.getUUID());
			if (info != null && info.getGameMode() != null) {
				mode = info.getGameMode();
			}
		}
		if (mode == null || mode == GameType.NOT_SET) {
			mode = GameType.SURVIVAL;
		}
		PlayerAbilities abilities = player.abilities;
		return new PlaceholderPermissions(
			mode,
			abilities.mayfly,
			abilities.flying,
			abilities.instabuild,
			abilities.mayBuild,
			abilities.invulnerable,
			abilities.getWalkingSpeed(),
			abilities.getFlyingSpeed()
		);
	}

	void apply(final ClientPlayerEntity player) {
		PlayerController controller = Minecraft.getInstance().gameMode;
		if (controller != null) {
			controller.setLocalMode(this.mode);
		}
		PlayerAbilities abilities = player.abilities;
		abilities.mayfly = this.mayfly;
		abilities.flying = this.flying;
		abilities.instabuild = this.instabuild;
		abilities.mayBuild = this.mayBuild;
		abilities.invulnerable = this.invulnerable;
		abilities.setWalkingSpeed(this.walkingSpeed);
		abilities.setFlyingSpeed(this.flyingSpeed);
	}
}
