package io.github.bingkkni.noloadingscreen.core.mixin;

import io.github.bingkkni.noloadingscreen.core.LocalSkinContinuity;
import io.github.bingkkni.noloadingscreen.core.LocalSkinPreloader;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.player.AbstractClientPlayerEntity;
import net.minecraft.client.entity.player.ClientPlayerEntity;
import net.minecraft.client.network.play.NetworkPlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.GameType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayerEntity.class)
public abstract class AbstractClientPlayerEntityMixin {
	@Shadow @Nullable protected abstract NetworkPlayerInfo getPlayerInfo();

	@Inject(method = "getPlayerInfo", at = @At("HEAD"), cancellable = true)
	private void nls$safePlayerInfoWhenUnbound(final CallbackInfoReturnable<NetworkPlayerInfo> cir) {
		if (Minecraft.getInstance().getConnection() == null) {
			cir.setReturnValue(null);
		}
	}

	@Inject(method = "isSpectator", at = @At("HEAD"), cancellable = true)
	private void nls$placeholderSpectator(final CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof ClientPlayerEntity
			&& PlaceholderWorld.owns((ClientPlayerEntity) (Object) this)) {
			cir.setReturnValue(Boolean.valueOf(PlaceholderWorld.localMode() == GameType.SPECTATOR));
		} else if (PlaceholderWorld.isBuilding() || Minecraft.getInstance().getConnection() == null) {
			cir.setReturnValue(Boolean.FALSE);
		}
	}

	@Inject(method = "isCreative", at = @At("HEAD"), cancellable = true)
	private void nls$placeholderCreative(final CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof ClientPlayerEntity
			&& PlaceholderWorld.owns((ClientPlayerEntity) (Object) this)) {
			cir.setReturnValue(Boolean.valueOf(PlaceholderWorld.localMode() == GameType.CREATIVE));
		} else if (PlaceholderWorld.isBuilding() || Minecraft.getInstance().getConnection() == null) {
			cir.setReturnValue(Boolean.FALSE);
		}
	}

	@Inject(method = "getSkinTextureLocation", at = @At("HEAD"), cancellable = true)
	private void nls$placeholderSkin(final CallbackInfoReturnable<ResourceLocation> cir) {
		AbstractClientPlayerEntity self = (AbstractClientPlayerEntity) (Object) this;
		LocalSkinPreloader.SkinEntry placeholder = PlaceholderWorld.skinFor(self);
		if (placeholder != null) {
			cir.setReturnValue(placeholder.skin());
		}
	}

	@Inject(method = "getSkinTextureLocation", at = @At("RETURN"), cancellable = true)
	private void nls$bridgeLocalSkin(final CallbackInfoReturnable<ResourceLocation> cir) {
		LocalSkinPreloader.SkinEntry bridged = nls$resolveBridgedSkin(cir.getReturnValue());
		if (bridged != null && !bridged.skin().equals(cir.getReturnValue())) {
			cir.setReturnValue(bridged.skin());
		}
	}

	@Inject(method = "getCloakTextureLocation", at = @At("HEAD"), cancellable = true)
	private void nls$placeholderCape(final CallbackInfoReturnable<ResourceLocation> cir) {
		AbstractClientPlayerEntity self = (AbstractClientPlayerEntity) (Object) this;
		LocalSkinPreloader.SkinEntry placeholder = PlaceholderWorld.skinFor(self);
		if (placeholder != null && placeholder.cape() != null) {
			cir.setReturnValue(placeholder.cape());
		}
	}

	@Inject(method = "getElytraTextureLocation", at = @At("HEAD"), cancellable = true)
	private void nls$placeholderElytra(final CallbackInfoReturnable<ResourceLocation> cir) {
		AbstractClientPlayerEntity self = (AbstractClientPlayerEntity) (Object) this;
		LocalSkinPreloader.SkinEntry placeholder = PlaceholderWorld.skinFor(self);
		if (placeholder != null && placeholder.elytra() != null) {
			cir.setReturnValue(placeholder.elytra());
		}
	}

	@Inject(method = "getModelName", at = @At("HEAD"), cancellable = true)
	private void nls$placeholderModel(final CallbackInfoReturnable<String> cir) {
		AbstractClientPlayerEntity self = (AbstractClientPlayerEntity) (Object) this;
		LocalSkinPreloader.SkinEntry placeholder = PlaceholderWorld.skinFor(self);
		if (placeholder != null) {
			cir.setReturnValue(placeholder.model());
			return;
		}
		LocalSkinPreloader.SkinEntry bridged = nls$resolveBridgedSkin(null);
		if (bridged != null) {
			cir.setReturnValue(bridged.model());
		}
	}

	@Unique
	@Nullable
	private LocalSkinPreloader.SkinEntry nls$resolveBridgedSkin(@Nullable final ResourceLocation currentSkin) {
		Minecraft minecraft = Minecraft.getInstance();
		AbstractClientPlayerEntity player = (AbstractClientPlayerEntity) (Object) this;
		if (minecraft == null
			|| player != minecraft.player
			|| !NoLoadingScreenConfig.effective().enabled
			|| PlaceholderWorld.active()) {
			return null;
		}
		NetworkPlayerInfo info = this.getPlayerInfo();
		boolean pending = info == null || !info.isSkinLoaded();
		ResourceLocation skin = currentSkin != null
			? currentSkin
			: (info != null ? info.getSkinLocation() : DefaultPlayerSkin.getDefaultSkin(player.getUUID()));
		ResourceLocation cape = info != null ? info.getCapeLocation() : null;
		ResourceLocation elytra = info != null ? info.getElytraLocation() : null;
		String model = info != null ? info.getModelName() : DefaultPlayerSkin.getSkinModelName(player.getUUID());
		LocalSkinPreloader.SkinEntry current = new LocalSkinPreloader.SkinEntry(skin, cape, elytra, model);
		if (!minecraft.isLocalServer()) {
			LocalSkinPreloader.SkinEntry continued = LocalSkinContinuity.resolve(player.getUUID(), current, pending);
			if (continued != current || !pending) return continued;
		}
		if (!pending || !DefaultPlayerSkin.getDefaultSkin(player.getUUID()).equals(skin)) {
			return current;
		}
		return LocalSkinPreloader.get(player.getUUID());
	}
}
