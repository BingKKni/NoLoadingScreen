package io.github.bingkkni.noloadingscreen.core.mixin;

import javax.annotation.Nullable;
import net.minecraft.client.gui.screen.ConnectingScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.network.NetworkManager;
import net.minecraft.util.text.ITextComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ConnectingScreen.class)
public interface ConnectingScreenAccessor {
	@Nullable
	@Accessor("connection")
	NetworkManager nls$connection();

	@Nullable
	@Accessor("parent")
	Screen nls$parent();

	@Nullable
	@Accessor("status")
	ITextComponent nls$status();

	@Accessor("aborted")
	void nls$setAborted(boolean aborted);
}
