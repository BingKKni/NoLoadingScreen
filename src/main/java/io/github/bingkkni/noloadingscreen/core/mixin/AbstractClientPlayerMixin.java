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
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.level.GameType;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 桥接本地玩家皮肤延续与占位阶段游戏模式、皮肤展示。 */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
	@Shadow protected abstract @Nullable PlayerInfo getPlayerInfo();

	// 皮肤未加载完成时回退到延续皮肤或预加载缓存
	@ModifyReturnValue(method = "getSkin", at = @At("RETURN"))
	private PlayerSkin nls$bridgeLocalSkin(final PlayerSkin original) {
		Minecraft minecraft = Minecraft.getInstance();
		AbstractClientPlayer player = (AbstractClientPlayer) (Object) this;
		// 渲染热路径先排除远端玩家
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
		if (!pending || original != DefaultPlayerSkin.get(player.getUUID())) return original;
		PlayerSkin cached = LocalSkinPreloader.get(player.getUUID());
		return cached != null ? cached : original;
	}

	// 占位玩家返回本地模式
	@ModifyReturnValue(method = "gameMode", at = @At("RETURN"))
	private @Nullable GameType nls$offlineSurvivalMode(final @Nullable GameType original) {
		return (Object) this instanceof LocalPlayer player && PlaceholderWorld.owns(player)
			? PlaceholderWorld.localMode()
			: original;
	}

	// 占位玩家优先使用占位场景缓存皮肤
	@Inject(method = "getSkin", at = @At("HEAD"), cancellable = true)
	private void nls$placeholderSkin(final CallbackInfoReturnable<PlayerSkin> cir) {
		PlayerSkin skin = PlaceholderWorld.skinFor((AbstractClientPlayer) (Object) this);
		if (skin != null) cir.setReturnValue(skin);
	}
}
