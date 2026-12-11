package io.github.bingkkni.noloadingscreen.smoke.mixin;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import io.github.bingkkni.noloadingscreen.smoke.NativeFeedbackSmoke;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WorldPreload.class, remap = false)
public abstract class FeedbackTeleportMixin {
    @Unique private static Vec3 nls$before;

    @Inject(method = "preserveAcrossInitialTeleport", at = @At("HEAD"))
    private static void nls$beforeInitialTeleport(final CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        nls$before = null;
        if (!client.isSameThread() || !WorldPreload.isPromotedSession() || NativeFeedbackSmoke.teleports != 0) return;
        nls$before = client.player.position();
        try {
            var x = WorldPreload.class.getDeclaredField("serverSyncedX");
            var y = WorldPreload.class.getDeclaredField("serverSyncedY");
            var z = WorldPreload.class.getDeclaredField("serverSyncedZ");
            x.setAccessible(true); y.setAccessible(true); z.setAccessible(true);
            double advanced = nls$before.distanceTo(new Vec3(x.getDouble(null), y.getDouble(null), z.getDouble(null)));
            NoLoadingScreen.LOGGER.info("[world-gpu] Client advanced {} blocks after server snapshot", advanced);
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }

    @Inject(method = "preserveAcrossInitialTeleport", at = @At("RETURN"))
    private static void nls$afterInitialTeleport(final CallbackInfo ci) {
        if (nls$before == null) return;
        var after = Minecraft.getInstance().player.position();
        if (after.distanceTo(nls$before) > 0.5) throw new AssertionError("Initial login packet rolled back live preload movement: before=" + nls$before + " after=" + after);
        NativeFeedbackSmoke.teleports++;
        nls$before = null;
    }
}
