package io.github.bingkkni.noloadingscreen.core.platform;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.BlockHitResult;

/** Native reach and hit-particle entry points. */
public final class MiningAccess {
    private MiningAccess() {}

    public static double reach(final Minecraft client, final LocalPlayer player) {
        return player.blockInteractionRange();
    }

    public static void crack(final Minecraft client, final BlockHitResult hit) {
        client.level.addBreakingBlockEffect(hit.getBlockPos(), hit.getDirection());
    }
}
