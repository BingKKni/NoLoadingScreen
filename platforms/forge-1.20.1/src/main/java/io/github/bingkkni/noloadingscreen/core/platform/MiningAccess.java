package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.BlockHitResult;

/** Forge 挖掘交互适配，通过公开命中上下文 API 触发破坏粒子。 */
public final class MiningAccess {
    private MiningAccess() {}

    public static double reach(final Minecraft client, final LocalPlayer player) {
        return client.gameMode.getPickRange();
    }

    public static void crack(final Minecraft client, final BlockHitResult hit) {
        client.particleEngine.addBlockHitEffects(hit.getBlockPos(), hit);
    }
}
