package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import io.github.bingkkni.noloadingscreen.core.LocalSkinContinuity;
import io.github.bingkkni.noloadingscreen.core.LocalSkinPreloader;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 在占位阶段与跨服切图过渡期保持本地玩家皮肤、模型与披风纹理连续。 */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
	@Shadow protected abstract @Nullable PlayerInfo getPlayerInfo();
	@Shadow public abstract String getModelName();

	@Unique
	private boolean nls$isSkinPending(final @Nullable PlayerInfo info) {
		if (info == null) return true;
		PlayerInfoAccessor accessor = (PlayerInfoAccessor) info;
		return !accessor.nls$pendingTextures()
			|| !accessor.nls$textureLocations().containsKey(MinecraftProfileTexture.Type.SKIN);
	}

	// 占位玩家优先返回占位缓存皮肤
	@Inject(method = "getSkinTextureLocation", at = @At("HEAD"), cancellable = true)
	private void nls$placeholderSkin(final CallbackInfoReturnable<ResourceLocation> cir) {
		ResourceLocation skin = PlaceholderWorld.skinFor((AbstractClientPlayer) (Object) this);
		if (skin != null) cir.setReturnValue(skin);
	}

	// 占位玩家优先返回占位缓存模型名（slim/default）
	@Inject(method = "getModelName", at = @At("HEAD"), cancellable = true)
	private void nls$placeholderModel(final CallbackInfoReturnable<String> cir) {
		String model = PlaceholderWorld.modelFor((AbstractClientPlayer) (Object) this);
		if (model != null) cir.setReturnValue(model);
	}

	// 皮肤尚未下发时以跨服延续或预载皮肤兜底，避免闪现默认皮肤
	@ModifyReturnValue(method = "getSkinTextureLocation", at = @At("RETURN"))
	private ResourceLocation nls$bridgeLocalSkin(final ResourceLocation original) {
		Minecraft minecraft = Minecraft.getInstance();
		AbstractClientPlayer player = (AbstractClientPlayer) (Object) this;
		if (player != minecraft.player || !NoLoadingScreenConfig.effective().enabled || PlaceholderWorld.active()) {
			return original;
		}
		PlayerInfo info = this.getPlayerInfo();
		boolean pending = nls$isSkinPending(info);
		String currentModel = info != null && info.getModelName() != null
			? info.getModelName()
			: DefaultPlayerSkin.getSkinModelName(player.getUUID());
		if (!minecraft.isLocalServer()) {
			ResourceLocation continued = LocalSkinContinuity.resolveSkin(player.getUUID(), original, currentModel, pending);
			if (!continued.equals(original) || !pending) return continued;
		}
		if (!pending || !original.equals(DefaultPlayerSkin.getDefaultSkin(player.getUUID()))) return original;
		ResourceLocation cached = LocalSkinPreloader.skinLocation(player.getUUID());
		return cached != null ? cached : original;
	}

	// 皮肤未就绪时同步兜底玩家手臂模型名
	@ModifyReturnValue(method = "getModelName", at = @At("RETURN"))
	private String nls$bridgeLocalModel(final String original) {
		Minecraft minecraft = Minecraft.getInstance();
		AbstractClientPlayer player = (AbstractClientPlayer) (Object) this;
		if (player != minecraft.player || !NoLoadingScreenConfig.effective().enabled || PlaceholderWorld.active()) {
			return original;
		}
		boolean pending = nls$isSkinPending(this.getPlayerInfo());
		if (!minecraft.isLocalServer()) {
			String continued = LocalSkinContinuity.resolveModel(player.getUUID(), original, pending);
			if (!continued.equals(original) || !pending) return continued;
		}
		if (!pending) return original;
		String cached = LocalSkinPreloader.modelName(player.getUUID());
		return cached != null ? cached : original;
	}

	// 占位与切服过渡期延续或预载本地玩家披风纹理
	@ModifyReturnValue(method = "getCloakTextureLocation", at = @At("RETURN"))
	private @Nullable ResourceLocation nls$bridgeLocalCape(final @Nullable ResourceLocation original) {
		Minecraft minecraft = Minecraft.getInstance();
		AbstractClientPlayer player = (AbstractClientPlayer) (Object) this;
		if (player != minecraft.player || !NoLoadingScreenConfig.effective().enabled) return original;
		if (PlaceholderWorld.active() && PlaceholderWorld.syntheticActive()) {
			ResourceLocation preloaded = LocalSkinPreloader.capeLocation(player.getUUID());
			return preloaded != null ? preloaded : original;
		}
		boolean pending = this.getPlayerInfo() == null
			|| !((PlayerInfoAccessor) this.getPlayerInfo()).nls$textureLocations().containsKey(MinecraftProfileTexture.Type.CAPE);
		if (!minecraft.isLocalServer()) {
			ResourceLocation continued = LocalSkinContinuity.resolveCape(player.getUUID(), original, pending);
			if (continued != null) return continued;
		}
		return original != null ? original : LocalSkinPreloader.capeLocation(player.getUUID());
	}
}
