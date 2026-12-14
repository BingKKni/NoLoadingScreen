package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.BlockHitResult;

/** 26.3 挖掘距离与合并式破坏粒子/音效反馈适配。 */
public final class MiningAccess {
    private MiningAccess() {}

    public static double reach(final Minecraft client, final LocalPlayer player) {
        return player.blockInteractionRange();
    }

    public static void crack(final Minecraft client, final BlockHitResult hit) {
        client.level.addBreakingBlockEffects(hit.getBlockPos(), hit.getDirection(), client.player.tickCount % 4 == 0);
    }
}
