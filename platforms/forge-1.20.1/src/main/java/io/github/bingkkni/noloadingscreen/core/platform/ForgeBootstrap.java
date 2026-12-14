package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.ClientDiagnostics;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingCanvas;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingHud;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.NetworkConstants;

/** Forge 1.20.1 模组入口，注册纯客户端声明、加载叠加层与配置界面。 */
@Mod(NoLoadingScreen.MOD_ID)
@SuppressWarnings("removal")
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
		private static void registerOverlays(final RegisterGuiOverlaysEvent event) {
			ClientDiagnostics.event("overlay", "registered");
			event.registerAboveAll("loading", (gui, graphics, partialTick, width, height) -> {
				boolean visible = NoLoadingScreen.shouldDrawOverlay();
				if (ClientDiagnostics.ENABLED) ClientDiagnostics.changed("overlay.visible", Boolean.toString(visible));
				if (visible) {
					ClientDiagnostics.count("overlayFrames");
					LoadingHud.draw(new LoadingCanvas(graphics), NoLoadingScreen.overlayListener());
				}
			});
		}

		private static void initialize() {
			NoLoadingScreen.initialize();
			FMLJavaModLoadingContext.get().getModEventBus().addListener(Client::registerOverlays);
			ModLoadingContext.get().registerExtensionPoint(
				ConfigScreenHandler.ConfigScreenFactory.class,
				() -> new ConfigScreenHandler.ConfigScreenFactory(
					(minecraft, parent) -> new NoLoadingScreenOptionsScreen(parent)
				)
			);
		}
	}
}
