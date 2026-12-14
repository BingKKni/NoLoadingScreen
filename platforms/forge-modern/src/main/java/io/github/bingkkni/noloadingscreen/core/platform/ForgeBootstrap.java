package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

/** Forge 现代版本模组入口，仅在客户端初始化核心与配置界面。 */
@Mod(NoLoadingScreen.MOD_ID)
public final class ForgeBootstrap {
    public ForgeBootstrap(FMLJavaModLoadingContext context) {
        if (FMLEnvironment.dist == Dist.CLIENT) Client.initialize(context);
    }

    // 隔离客户端类引用，避免专用服务端触发类解析
    private static final class Client {
        private static void initialize(FMLJavaModLoadingContext context) {
            NoLoadingScreen.initialize();
            context.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory(
                    (minecraft, parent) -> new NoLoadingScreenOptionsScreen(parent)));
        }
    }
}
