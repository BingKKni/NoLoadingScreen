package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import java.util.List;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraftforge.common.ForgeConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 防止 Forge 26.x 图集 mip 等级超出动画帧尺寸上限。 */
@Mixin(SpriteLoader.class)
public abstract class ForgeSpriteLoaderMixin {
    // 动画帧存在尺寸不足时提前放开图集降级，避免纹理与上传视图失配
    @WrapOperation(method = "stitch", at = @At(value = "INVOKE",
        target = "Lnet/minecraftforge/common/ForgeConfig$Client;allowMipmapLowering()Z"))
    private boolean nls$allowSafeAnimationMipmaps(final ForgeConfig.Client config, final Operation<Boolean> original,
        final List<SpriteContents> sprites, final int maxMipmapLevels, final Executor executor) {
        if (original.call(config)) return true;

        for (SpriteContents sprite : sprites) {
            if (!sprite.isAnimated()) continue;
            // 按较短边计算安全 mip 上限，确保每级宽高均非零
            int maxSafeLevel = 31 - Integer.numberOfLeadingZeros(Math.min(sprite.width(), sprite.height()));
            if (maxMipmapLevels > maxSafeLevel) {
                NoLoadingScreen.LOGGER.warn(
                    "Allowing atlas mipmap lowering for animated sprite {} ({}x{}, requested level {}, safe maximum {})",
                    sprite.name(), sprite.width(), sprite.height(), maxMipmapLevels, maxSafeLevel);
                // 必须在拼接前放行原版降级，否则纹理创建与上传循环的 mip 视图不一致
                return true;
            }
        }
        // 无超限动画帧时保留 Forge 原配置
        return false;
    }
}
