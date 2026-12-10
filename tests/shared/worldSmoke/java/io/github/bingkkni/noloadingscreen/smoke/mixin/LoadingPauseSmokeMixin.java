package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.smoke.LoadingPauseSmoke;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class LoadingPauseSmokeMixin {
    @Inject(method = "handleLogin", at = @At("HEAD"))
    private void nls$verifyPreviewPause(final CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (client.isSameThread()) LoadingPauseSmoke.sample(client);
    }

    @Inject(method = "handleLogin", at = @At("RETURN"))
    private void nls$verifyHandoffPause(final CallbackInfo ci) {
        LoadingPauseSmoke.afterLogin(Minecraft.getInstance());
    }
}
