package io.github.bingkkni.noloadingscreen.core.mixin;

import javax.annotation.Nullable;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ChatScreen.class)
public interface ChatScreenInputAccessor {
	@Nullable
	@Accessor("input")
	TextFieldWidget nls$input();
}
