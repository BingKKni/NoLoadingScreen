package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.bingkkni.noloadingscreen.core.LocalSkinContinuity;
import io.github.bingkkni.noloadingscreen.core.LocalSkinPreloader;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SkinLookup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.level.GameType;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
	@Shadow protected abstract @Nullable PlayerInfo getPlayerInfo();

	@ModifyReturnValue(method = "getSkin", at = @At("RETURN"))
	private PlayerSkin nls$bridgeLocalSkin(final PlayerSkin original) {
		Minecraft minecraft = Minecraft.getInstance();
		AbstractClientPlayer player = (AbstractClientPlayer) (Object) this;
		if (player != minecraft.player
			|| !NoLoadingScreenConfig.effective().enabled
			|| PlaceholderWorld.active()) {
			return original;
		}
		PlayerInfo info = this.getPlayerInfo();
		boolean pending = info == null
			|| ((PlayerInfoAccessor) info).nls$skinLookup() instanceof SkinLookup lookup && lookup.pending();
		if (!minecraft.isLocalServer()) {
			PlayerSkin continued = LocalSkinContinuity.resolve(player.getUUID(), original, pending);
			if (continued != original || !pending) return continued;
		}
		if (!pending || !original.texture().equals(DefaultPlayerSkin.get(player.getUUID()).texture())) {
			return original;
		}
		PlayerSkin cached = LocalSkinPreloader.get(player.getUUID());
		return cached != null ? cached : original;
	}

	@ModifyReturnValue(method = "isSpectator", at = @At("RETURN"))
	private boolean nls$offlineSpectatorMode(final boolean original) {
		return (Object) this instanceof LocalPlayer player && PlaceholderWorld.owns(player)
			? PlaceholderWorld.localMode() == GameType.SPECTATOR
			: original;
	}

	@ModifyReturnValue(method = "isCreative", at = @At("RETURN"))
	private boolean nls$offlineCreativeMode(final boolean original) {
		return (Object) this instanceof LocalPlayer player && PlaceholderWorld.owns(player)
			? PlaceholderWorld.localMode() == GameType.CREATIVE
			: original;
	}

	@Inject(method = "getSkin", at = @At("HEAD"), cancellable = true)
	private void nls$placeholderSkin(final CallbackInfoReturnable<PlayerSkin> cir) {
		PlayerSkin skin = PlaceholderWorld.skinFor((AbstractClientPlayer) (Object) this);
		if (skin != null) cir.setReturnValue(skin);
	}
}
