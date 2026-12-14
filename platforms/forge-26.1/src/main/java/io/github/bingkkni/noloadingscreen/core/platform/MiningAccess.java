package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.BlockHitResult;

/** Forge 26.1 挖掘交互适配，通过公开命中上下文保留方块粒子扩展输入。 */
public final class MiningAccess {
    private MiningAccess() {}

    public static double reach(final Minecraft client, final LocalPlayer player) {
        return player.blockInteractionRange();
    }

    public static void crack(final Minecraft client, final BlockHitResult hit) {
        client.level.addBreakingBlockEffect(hit.getBlockPos(), hit);
    }
}
