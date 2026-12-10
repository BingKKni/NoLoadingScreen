package io.github.bingkkni.noloadingscreen.core.platform;

import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.ExtensionPoint;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.network.FMLNetworkConstants;
import org.apache.commons.lang3.tuple.Pair;

@Mod(NoLoadingScreen.MOD_ID)
public final class ForgeBootstrap {
	public ForgeBootstrap() {
		ModLoadingContext.get().registerExtensionPoint(
			ExtensionPoint.DISPLAYTEST,
			new Supplier<Pair<Supplier<String>, BiPredicate<String, Boolean>>>() {
				@Override
				public Pair<Supplier<String>, BiPredicate<String, Boolean>> get() {
					return Pair.of(
						new Supplier<String>() {
							@Override
							public String get() {
								return FMLNetworkConstants.IGNORESERVERONLY;
							}
						},
						new BiPredicate<String, Boolean>() {
							@Override
							public boolean test(final String remote, final Boolean isServer) {
								return true;
							}
						}
					);
				}
			}
		);
		if (FMLEnvironment.dist == Dist.CLIENT) {
			Client.initialize();
		}
	}

	private static final class Client {
		private static void initialize() {
			NoLoadingScreen.initialize();
			ModLoadingContext.get().registerExtensionPoint(
				ExtensionPoint.CONFIGGUIFACTORY,
				new Supplier<BiFunction<Minecraft, Screen, Screen>>() {
					@Override
					public BiFunction<Minecraft, Screen, Screen> get() {
						return new BiFunction<Minecraft, Screen, Screen>() {
							@Override
							public Screen apply(final Minecraft mc, final Screen parent) {
								return new NoLoadingScreenOptionsScreen(parent);
							}
						};
					}
				}
			);
		}
	}
}
