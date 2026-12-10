package mesh.mixin;

import mesh.WorldMeasurement;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class FrameMixin {
    @Inject(method = "method_1523", at = @At("HEAD"), remap = false)
    private void mesh$isolatePointer(boolean tick, CallbackInfo ci) {
        Minecraft client = (Minecraft) (Object) this;
        if (client.mouseHandler.isMouseGrabbed()) client.mouseHandler.releaseMouse();
    }

    @Inject(method = "method_1523", at = @At("RETURN"), remap = false)
    private void mesh$frame(boolean tick, CallbackInfo ci) {
        try {
            WorldMeasurement.frame((Minecraft) (Object) this);
        } catch (Throwable failure) {
            failure.printStackTrace();
            Runtime.getRuntime().halt(1);
        }
    }
}
