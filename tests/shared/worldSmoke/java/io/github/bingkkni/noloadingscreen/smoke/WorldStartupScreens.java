package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.platform.ClientUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** Uses the loader's public proceed button; errors never provide that button. */
public final class WorldStartupScreens {
    public static void continueWarnings(Minecraft client) {
        var screen = ClientUi.screen(client);
        if (screen == null || !screen.getClass().getSimpleName().equals("LoadingErrorScreen")) return;
        String proceed = Component.translatable("fml.button.continue.launch").getString();
        for (var child : screen.children()) {
            if (child instanceof AbstractButton button && button.active && button.getMessage().getString().equals(proceed)) {
                System.out.println("[world-gpu] acknowledging loader warnings through " + proceed);
                button.onPress(new InputWithModifiers() {
                    public int input() { return 257; }
                    public int modifiers() { return 0; }
                });
                return;
            }
        }
        throw new AssertionError("Loader issue screen has no active proceed button");
    }
}
