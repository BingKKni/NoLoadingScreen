package io.github.bingkkni.noloadingscreen.core.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 读取 26.3 SwingState 当前挥手进度字段。 */
@Mixin(LivingEntity.SwingState.class)
public interface SwingStateAccessor {
	@Accessor("animation") float nls$animation();
}
