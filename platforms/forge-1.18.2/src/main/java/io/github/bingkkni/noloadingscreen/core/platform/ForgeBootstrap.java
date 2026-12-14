package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.ClientDiagnostics;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCanvas;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigGuiHandler;
import net.minecraftforge.client.gui.OverlayRegistry;
import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkConstants;

/** Forge 1.18.2 模组入口，通过 OverlayRegistry 与 ConfigGuiHandler 注册客户端扩展。 */
@Mod(NoLoadingScreen.MOD_ID)
public final class ForgeBootstrap {
	public ForgeBootstrap() {
		ModLoadingContext.get().registerExtensionPoint(
			IExtensionPoint.DisplayTest.class,
			() -> new IExtensionPoint.DisplayTest(() -> NetworkConstants.IGNORESERVERONLY, (remote, isServer) -> true)
		);
		if (FMLEnvironment.dist == Dist.CLIENT) {
			Client.initialize();
		}
	}

	private static final class Client {
		private static void onClientSetup(final FMLClientSetupEvent event) {
			event.enqueueWork(() -> {
				ClientDiagnostics.event("overlay", "registered");
				OverlayRegistry.registerOverlayTop("NoLoadingScreen Loading HUD", (gui, poseStack, partialTick, width, height) -> {
					boolean visible = NoLoadingScreen.shouldDrawOverlay();
					if (ClientDiagnostics.ENABLED) ClientDiagnostics.changed("overlay.visible", Boolean.toString(visible));
					if (visible) {
						ClientDiagnostics.count("overlayFrames");
						LoadingHud.draw(new LoadingCanvas(poseStack), NoLoadingScreen.overlayListener());
					}
				});
			});
		}

		private static void initialize() {
			NoLoadingScreen.initialize();
			FMLJavaModLoadingContext.get().getModEventBus().addListener(Client::onClientSetup);
			ModLoadingContext.get().registerExtensionPoint(
				ConfigGuiHandler.ConfigGuiFactory.class,
				() -> new ConfigGuiHandler.ConfigGuiFactory(
					(minecraft, parent) -> new NoLoadingScreenOptionsScreen(parent)
				)
			);
		}
	}
}
