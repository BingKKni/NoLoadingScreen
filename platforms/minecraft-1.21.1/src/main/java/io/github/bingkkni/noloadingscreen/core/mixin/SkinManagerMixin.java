package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.authlib.GameProfile;
import io.github.bingkkni.noloadingscreen.core.SkinLookup;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.SkinManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SkinManager.class)
public abstract class SkinManagerMixin {
	@WrapOperation(
		method = "lookupInsecure",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/resources/SkinManager;getOrLoad(Lcom/mojang/authlib/GameProfile;)Ljava/util/concurrent/CompletableFuture;"
		)
	)
	private CompletableFuture<PlayerSkin> nls$observeSkinFuture(
		final SkinManager manager,
		final GameProfile profile,
		final Operation<CompletableFuture<PlayerSkin>> original,
		@Share("nls$skinFuture") final LocalRef<CompletableFuture<PlayerSkin>> captured
	) {
		CompletableFuture<PlayerSkin> future = original.call(manager, profile);
		captured.set(future);
		return future;
	}

	@ModifyReturnValue(method = "lookupInsecure", at = @At("RETURN"))
	private Supplier<PlayerSkin> nls$trackLookup(
		final Supplier<PlayerSkin> original,
		@Share("nls$skinFuture") final LocalRef<CompletableFuture<PlayerSkin>> captured
	) {
		return captured.get() == null ? original : new SkinLookup(original, captured.get());
	}
}
