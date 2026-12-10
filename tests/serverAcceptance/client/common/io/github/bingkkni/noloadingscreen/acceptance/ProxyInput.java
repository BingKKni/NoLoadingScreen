package io.github.bingkkni.noloadingscreen.acceptance;

import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWNativeWin32;
import org.lwjgl.system.windows.User32;

/** Held keys need native GLFW state because vanilla polls it when grabbing the mouse. */
public final class ProxyInput {
    private ProxyInput() {}
    public static void forward(Minecraft client, boolean down) {
        if (org.lwjgl.system.Platform.get() != org.lwjgl.system.Platform.WINDOWS) {
            throw new UnsupportedOperationException("Proxy held-input acceptance requires the Windows window-message adapter");
        }
        long window = Platform.window(client);
        long handle = GLFWNativeWin32.glfwGetWin32Window(window);
        long details = 1L | ((long) GLFW.glfwGetKeyScancode(GLFW.GLFW_KEY_W) << 16);
        if (!down) details |= (1L << 30) | (1L << 31);
        // Deliver only to this test client's window; no global input or foreground-window changes.
        User32.SendMessage(handle, down ? User32.WM_KEYDOWN : User32.WM_KEYUP, 0x57, details);
        Lifecycle.check(GLFW.glfwGetKey(window, GLFW.GLFW_KEY_W) == (down ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE),
            "native held-W state did not match targeted window input");
    }
}
