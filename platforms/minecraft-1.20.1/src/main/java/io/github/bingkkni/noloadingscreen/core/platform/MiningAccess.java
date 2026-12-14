package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.BlockHitResult;

/** 原版挖掘距离与敲击方块粒子触发入口。 */
public final class MiningAccess {
    private MiningAccess() {}

    public static double reach(final Minecraft client, final LocalPlayer player) {
        return client.gameMode.getPickRange();
    }

    public static void crack(final Minecraft client, final BlockHitResult hit) {
        client.particleEngine.crack(hit.getBlockPos(), hit.getDirection());
    }
}
