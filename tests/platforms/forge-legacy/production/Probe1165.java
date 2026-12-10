package io.github.bingkkni.noloadingscreen.probe;

import com.mojang.authlib.GameProfile;
import io.github.bingkkni.noloadingscreen.compat.CompatibilityMixinPlugin;
import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import io.github.bingkkni.noloadingscreen.compat.SodiumCompatibility;
import io.github.bingkkni.noloadingscreen.compat.WaveyCapesCompatibility;
import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.ImmersiveStage;
import io.github.bingkkni.noloadingscreen.core.LoadingScenario;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreenConfig;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.SavingWorldView;
import io.github.bingkkni.noloadingscreen.core.SettingsCommand;
import io.github.bingkkni.noloadingscreen.core.gui.LoadingPauseScreen;
import io.github.bingkkni.noloadingscreen.core.gui.NoLoadingScreenOptionsScreen;
import io.github.bingkkni.noloadingscreen.core.platform.SceneRenderer;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import net.minecraft.block.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.IGuiEventListener;
import net.minecraft.client.gui.screen.ConnectingScreen;
import net.minecraft.client.gui.screen.DirtMessageScreen;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.DownloadTerrainScreen;
import net.minecraft.client.gui.screen.MainMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.WorldLoadProgressScreen;
import net.minecraft.client.gui.widget.Widget;
import net.minecraft.client.gui.widget.list.OptionsRowList;
import net.minecraft.client.renderer.entity.EntityRendererManager;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.resources.Language;
import net.minecraft.client.resources.LanguageManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.ArmorStandEntity;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.IPacket;
import net.minecraft.network.NettyPacketDecoder;
import net.minecraft.network.NettyPacketEncoder;
import net.minecraft.network.NettyVarint21FrameDecoder;
import net.minecraft.network.NettyVarint21FrameEncoder;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.PacketDirection;
import net.minecraft.network.ProtocolType;
import net.minecraft.network.handshake.client.CHandshakePacket;
import net.minecraft.network.login.client.CLoginStartPacket;
import net.minecraft.network.login.server.SLoginSuccessPacket;
import net.minecraft.network.play.client.CKeepAlivePacket;
import net.minecraft.network.play.client.CPlayerPacket;
import net.minecraft.network.play.server.SChunkDataPacket;
import net.minecraft.network.play.server.SDisconnectPacket;
import net.minecraft.network.play.server.SJoinGamePacket;
import net.minecraft.network.play.server.SPlayerPositionLookPacket;
import net.minecraft.network.play.server.SRespawnPacket;
import net.minecraft.network.play.server.STagsListPacket;
import net.minecraft.network.play.server.SUpdateChunkPositionPacket;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.IReorderingProcessor;
import net.minecraft.util.RegistryKey;
import net.minecraft.util.datafix.codec.DatapackCodec;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.registry.DynamicRegistries;
import net.minecraft.util.registry.Registry;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.util.text.TranslationTextComponent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DimensionType;
import net.minecraft.world.GameRules;
import net.minecraft.world.GameType;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.settings.DimensionGeneratorSettings;
import net.minecraft.world.server.ServerWorld;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.client.ConfigGuiHandler;
import net.minecraftforge.fml.client.gui.screen.ModListScreen;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;

@Mod("nls_prod_probe")
public final class Probe1165 {
	private static final String MODE = System.getProperty("nls.probe.mode", "compat");
	private static final String EXPECTED_MODS = System.getProperty("nls.probe.expectedMods", "");

	public Probe1165() {
		MinecraftForge.EVENT_BUS.register(this);
	}

	@SubscribeEvent
	public void onRenderTick(final TickEvent.RenderTickEvent event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc == null) return;
		if (event.phase == TickEvent.Phase.START) {
			sampleEveryTick(mc);
		} else if (event.phase == TickEvent.Phase.END) {
			onFrameEnd(mc);
		}
	}

	// Shared state
	private static boolean reentrant;
	private static boolean finished;
	private static int phaseFrames;
	private static boolean sawPlaceholder;
	private static boolean sawVanillaLoadScreen;
	private static boolean sawSavingWorldView;
	private static int maxImmersiveOrder;
	private static final Set<ImmersiveStage> seenStages = EnumSet.noneOf(ImmersiveStage.class);
	private static final long[] stageTimesMs = new long[8];
	private static long loadStartWallMs;

	private static void sampleEveryTick(final Minecraft mc) {
		if (finished) return;
		if (PlaceholderWorld.active()) sawPlaceholder = true;
		if (SavingWorldView.saving() || SavingWorldView.visible()) sawSavingWorldView = true;
		if (mc.screen instanceof WorldLoadProgressScreen || mc.screen instanceof DownloadTerrainScreen) {
			sawVanillaLoadScreen = true;
		}
		if (ImmersiveLoading.active()) {
			ImmersiveStage st = ImmersiveLoading.stage();
			if (st != ImmersiveStage.INACTIVE) {
				if (st.order() < maxImmersiveOrder) {
					fail("Immersive stage regressed from " + maxImmersiveOrder + " to " + st);
				}
				if (!seenStages.contains(st)) {
					seenStages.add(st);
					stageTimesMs[st.order()] = System.currentTimeMillis() - loadStartWallMs;
				}
				maxImmersiveOrder = st.order();
			}
			hookImmersiveOutboundGate(mc);
		}
	}

	private static void onFrameEnd(final Minecraft mc) {
		if (reentrant || finished) return;
		sampleEveryTick(mc);
		if (LoadingWaitLoop.active()) return;
		reentrant = true;
		try {
			if ("mandatory".equals(MODE)) {
				stepMandatory(mc);
			} else {
				stepCompat(mc);
			}
		} catch (Throwable t) {
			NoLoadingScreen.LOGGER.error("[NLS-PROD-PROBE] FAILED in mode=" + MODE + " step="
				+ ("mandatory".equals(MODE) ? mandatoryStep : compatStep), t);
			t.printStackTrace();
			Runtime.getRuntime().halt(2);
		} finally {
			reentrant = false;
		}
	}

	// =========================================================================
	// Compatibility scenarios
	// =========================================================================
	private enum CompatStep {
		BOOT,
		OPTIONS_CHECK,
		WAIT_IMMERSIVE_WORLD,
		IN_WORLD_VERIFY,
		WAIT_SAVE_BACK,
		DONE
	}

	private static CompatStep compatStep = CompatStep.BOOT;
	private static final String COMPAT_WORLD = "nls_1165_prod_compat";

	private static void stepCompat(final Minecraft mc) throws Exception {
		switch (compatStep) {
			case BOOT:
				if (mc.getOverlay() != null) {
					if (phaseFrames++ % 60 == 0) {
						NoLoadingScreen.LOGGER.info("[NLS-PROBE-BOOT] waiting on overlay={} screen={}",
							mc.getOverlay().getClass().getName(), mc.screen);
					}
					return;
				}
				if (!(mc.screen instanceof MainMenuScreen)) {
					if (mc.screen != null && phaseFrames++ % 15 == 0) {
						NoLoadingScreen.LOGGER.info("[NLS-PROBE-BOOT] non-MainMenu screen={} title='{}'",
							mc.screen.getClass().getName(), mc.screen.getTitle().getString());
						if (mc.screen.getClass().getName().contains("LoadingErrorScreen")) {
							if (!LoadingModList.get().getErrors().isEmpty()) {
								fail("Forge opened LoadingErrorScreen with errors: " + LoadingModList.get().getErrors());
							}
							NoLoadingScreen.LOGGER.info("[NLS-PROBE-BOOT] Dismissing warning-only LoadingErrorScreen (0 errors, warnings={})",
								net.minecraftforge.fml.ModLoader.get().getWarnings());
							mc.setScreen(new MainMenuScreen());
							phaseFrames = 0;
						}
					}
					return;
				}
				phaseFrames++;
				if (phaseFrames < 5) return;
				verifyProductionSrgAndJava8();
				verifyExpectedModsAndCompatHooks();
				check(SettingsCommand.execute("/nls") && mc.screen instanceof NoLoadingScreenOptionsScreen,
					"/nls failed to open NoLoadingScreenOptionsScreen");
				compatStep = CompatStep.OPTIONS_CHECK;
				phaseFrames = 0;
				break;

			case OPTIONS_CHECK:
				check(mc.screen instanceof NoLoadingScreenOptionsScreen, "Expected NoLoadingScreenOptionsScreen");
				phaseFrames++;
				if (phaseFrames < 5) return;
				NoLoadingScreenOptionsScreen opt = (NoLoadingScreenOptionsScreen) mc.screen;
				check(opt.optionList() != null && opt.optionList().children().size() == 7,
					"Expected 7 rows in NoLoadingScreenOptionsScreen");
				opt.onClose();

				NoLoadingScreenConfig cfg = NoLoadingScreenConfig.get();
				cfg.enabled = true;
				cfg.loadingOverlay = true;
				cfg.loadWorld = true;
				cfg.immersiveMode = true;
				cfg.loadNewDimension = true;
				cfg.saveWorld = true;
				cfg.save();

				resetLoadTrackers();
				startCreateWorld(mc, COMPAT_WORLD, 1165777L);
				compatStep = CompatStep.WAIT_IMMERSIVE_WORLD;
				phaseFrames = 0;
				break;

			case WAIT_IMMERSIVE_WORLD:
				check(!sawVanillaLoadScreen, "Vanilla loading screen leaked during immersive world create");
				if (mc.level != null && mc.player != null && !PlaceholderWorld.active()
					&& !ImmersiveLoading.active() && !NoLoadingScreen.isLoading()) {
					check(sawPlaceholder, "PlaceholderWorld did not activate during world create");
					check(maxImmersiveOrder == ImmersiveStage.STAGE_7_DECORATIONS_AND_ENTITIES.order(),
						"Did not reach Stage 7; seen=" + seenStages);
					check(seenStages.size() == 7, "Immersive create skipped stages: " + seenStages);
					compatStep = CompatStep.IN_WORLD_VERIFY;
					phaseFrames = 0;
				}
				break;

			case IN_WORLD_VERIFY:
				phaseFrames++;
				if (phaseFrames < 25) return;
				int rendered = SceneRenderer.countRenderedSections(mc);
				check(rendered > 0, "Expected rendered chunks > 0 in modded SRG world, got " + rendered);
				verifyInWorldWaveyCapes(mc);
				long totalImmersiveMs = System.currentTimeMillis() - loadStartWallMs;
				NoLoadingScreen.LOGGER.info(
					"[NLS-PROD-COMPAT] In-world verified: renderedSections={} immersiveTotalMs={} seenStages={}",
					Integer.valueOf(rendered), Long.valueOf(totalImmersiveMs), seenStages
				);
				sawSavingWorldView = false;
				compatStep = CompatStep.WAIT_SAVE_BACK;
				phaseFrames = 0;
				mc.level.disconnect();
				mc.clearLevel(new DirtMessageScreen(new TranslationTextComponent("menu.savingLevel")));
				mc.setScreen(new MainMenuScreen());
				break;

			case WAIT_SAVE_BACK:
				if (mc.level == null && mc.screen instanceof MainMenuScreen) {
					check(sawSavingWorldView, "SavingWorldView did not activate during save");
					finished = true;
					compatStep = CompatStep.DONE;
					String msg = "[NLS-PROD-COMPAT-PASS] java=" + System.getProperty("java.version")
						+ " naming=" + FMLLoader.getNaming()
						+ " stages=" + seenStages
						+ " stage7Ms=" + stageTimesMs[7]
						+ " savingView=" + sawSavingWorldView;
					NoLoadingScreen.LOGGER.info(msg);
					System.out.println(msg);
					mc.stop();
				}
				break;

			default:
				break;
		}
	}

	private static void verifyProductionSrgAndJava8() {
		String spec = System.getProperty("java.specification.version");
		String ver = System.getProperty("java.version");
		check("1.8".equals(spec), "Must run on genuine Java 8 (1.8), got spec=" + spec + " ver=" + ver);
		check(FMLLoader.isProduction(), "FMLLoader.isProduction() must be true");
		check("srg".equals(FMLLoader.getNaming()), "FMLLoader.getNaming() must be srg, got " + FMLLoader.getNaming());
		check(LoadingModList.get() != null && LoadingModList.get().getErrors().isEmpty(),
			"LoadingModList has errors: " + (LoadingModList.get() == null ? "null" : LoadingModList.get().getErrors()));
		check(hasNlsMember(Minecraft.class), "SRG Mixin failed to transform Minecraft.class");
	}

	private static void verifyExpectedModsAndCompatHooks() throws Exception {
		Set<String> expected = new HashSet<String>();
		if (EXPECTED_MODS != null && !EXPECTED_MODS.trim().isEmpty()) {
			for (String token : EXPECTED_MODS.split(",")) {
				String id = token.trim();
				if (!id.isEmpty()) {
					expected.add(id);
					check(ModList.get().isLoaded(id), "Expected cohort mod not loaded: " + id);
				}
			}
		}
		CompatibilityMixinPlugin plugin = new CompatibilityMixinPlugin();
		if (expected.contains("embeddium") || expected.contains("rubidium")) {
			check(SodiumCompatibility.enabled(), "SodiumCompatibility.enabled() must be true for embeddium/rubidium");
			check(plugin.shouldApplyMixin("net.minecraft.client.Minecraft",
				"io.github.bingkkni.noloadingscreen.compat.mixin.RendererWorldHandoffMixin"),
				"CompatibilityMixinPlugin did not activate RendererWorldHandoffMixin");
			SodiumCompatibility.prepareClasses();
		}
		if (expected.contains("entityculling")) {
			check(EntityCullingCompatibility.enabled(), "EntityCullingCompatibility.enabled() must be true");
			check(plugin.shouldApplyMixin("net.minecraft.client.renderer.entity.EntityRendererManager",
				"io.github.bingkkni.noloadingscreen.compat.mixin.RetainedEntityVisibilityMixin"),
				"CompatibilityMixinPlugin did not activate RetainedEntityVisibilityMixin");
			check(plugin.shouldApplyMixin("net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher",
				"io.github.bingkkni.noloadingscreen.compat.mixin.RetainedBlockEntityVisibilityMixin"),
				"CompatibilityMixinPlugin did not activate RetainedBlockEntityVisibilityMixin");
			check(hasNlsMember(EntityRendererManager.class),
				"RetainedEntityVisibilityMixin did not transform EntityRendererManager in SRG");
			check(hasNlsMember(TileEntityRendererDispatcher.class),
				"RetainedBlockEntityVisibilityMixin did not transform TileEntityRendererDispatcher in SRG");
			Optional<Class<?>> cullable = EntityCullingCompatibility.resolvedCullable();
			check(cullable.isPresent(), "EntityCulling Cullable#setTimeout() MethodHandle failed to bind");
			NoLoadingScreen.LOGGER.info("[NLS-PROD-COMPAT] Bound EntityCulling Cullable: {}", cullable.get().getName());
		}
	}

	private static void verifyInWorldWaveyCapes(final Minecraft mc) throws Exception {
		if (!ModList.get().isLoaded("waveycapes")) return;
		check(WaveyCapesCompatibility.enabled(), "WaveyCapesCompatibility.enabled() must be true");
		WaveyCapesCompatibility.capture(mc.player);
		Field failedField = WaveyCapesCompatibility.class.getDeclaredField("failed");
		failedField.setAccessible(true);
		Field holderField = WaveyCapesCompatibility.class.getDeclaredField("holder");
		holderField.setAccessible(true);
		check(!failedField.getBoolean(null) && holderField.get(null) != null,
			"WaveyCapes CapeHolder#getSimulation/setSimulation MethodHandle failed to bind on SRG ClientPlayerEntity");
		NoLoadingScreen.LOGGER.info("[NLS-PROD-COMPAT] Bound WaveyCapes CapeHolder: {}",
			((Class<?>) holderField.get(null)).getName());
	}

	// =========================================================================
	// UI, scenario precedence, singleplayer, packet gate, and TCP multiplayer
	// =========================================================================
	private enum MandatoryStep {
		BOOT_MODLIST_CONFIG,
		VERIFY_MODLIST_RENDER,
		VERIFY_CONFIG_FROM_MODLIST_ZH,
		VERIFY_OPTIONS_EN,
		SP_CREATE_LOADWORLD_OFF,
		SP_IN_WORLD_DIM_ON_TO_NETHER,
		SP_WAIT_NETHER_DIM_ON,
		SP_DIM_OFF_TO_END,
		SP_WAIT_END_DIM_OFF,
		SP_BACK_TO_OVERWORLD_AND_MARKERS,
		SP_WAIT_MARKERS_SYNC,
		SP_AFTER_SAVE_OFF_REOPEN_STANDARD,
		SP_WAIT_STANDARD_REOPEN,
		SP_AFTER_SAVE_ON_REOPEN_IMMERSIVE,
		SP_WAIT_IMMERSIVE_REOPEN,
		MP_START_SERVER_AND_JOIN_OFF,
		MP_JOIN_OFF_STALL_CHECK,
		MP_JOIN_OFF_WAIT_IN_WORLD,
		MP_LOAD_NEW_WORLD_OFF_RESPAWN,
		MP_LOAD_NEW_WORLD_OFF_STALL_CHECK,
		MP_LOAD_NEW_WORLD_OFF_WAIT_NETHER,
		MP_LOAD_NEW_WORLD_ON_SUBSERVER,
		MP_LOAD_NEW_WORLD_ON_SUBSERVER_STALL,
		MP_LOAD_NEW_WORLD_ON_SUBSERVER_WAIT,
		MP_LOAD_NEW_WORLD_ON_DIM_AND_KICK,
		MP_LOAD_NEW_WORLD_ON_KICK_ASSERT,
		MP_JOIN_ON_START,
		MP_JOIN_ON_LOGIN_STALL_CHECK,
		MP_JOIN_ON_WAIT_IN_WORLD,
		MP_IN_WORLD_KICK_ASSERT,
		MP_RECONNECT_START,
		MP_RECONNECT_WAIT_IN_WORLD,
		MP_CANCEL_START,
		MP_CANCEL_STALL_AND_ABORT,
		DONE
	}

	private static MandatoryStep mandatoryStep = MandatoryStep.BOOT_MODLIST_CONFIG;
	private static final String MANDATORY_WORLD = "nls_1165_mandatory";
	private static BlockPos anvilPos;
	private static BlockPos grassPos;
	private static BlockPos flowerPos;
	private static final AtomicBoolean markersPlaced = new AtomicBoolean();
	private static long standardReopenMs;
	private static long immersiveReopenMs;
	private static String immersiveReopenStages;

	// Outgoing movement packet gate probe during Immersive Mode
	private static Channel hookedImmersiveChannel;
	private static boolean injectedTestPacketsDuringImmersive;
	private static final AtomicInteger leakedPrematureMovePackets = new AtomicInteger();
	private static final AtomicInteger allowedControlPacketsDuringImmersive = new AtomicInteger();

	// Embedded TCP Multiplayer Server state
	private static EventLoopGroup mpBossGroup;
	private static EventLoopGroup mpWorkerGroup;
	private static Channel mpBindChannel;
	private static int mpPort;
	private static volatile Channel mpActiveClientChannel;
	private static volatile boolean mpStallInLogin;
	private static SJoinGamePacket mpOverworldJoinPkt;
	private static SJoinGamePacket mpSubserverJoinPkt;
	private static SRespawnPacket mpNetherRespawnPkt;
	private static STagsListPacket mpTagsPkt;
	private static SUpdateChunkPositionPacket mpCenterPkt;
	private static SPlayerPositionLookPacket mpPosPkt;
	private static final List<SChunkDataPacket> mpOverworldChunks = new ArrayList<SChunkDataPacket>();
	private static final List<SChunkDataPacket> mpNetherChunks = new ArrayList<SChunkDataPacket>();
	private static ClientWorld mpFirstRemoteLevel;

	private static void hookImmersiveOutboundGate(final Minecraft mc) {
		if (mc.getConnection() == null) return;
		NetworkManager nm = mc.getConnection().getConnection();
		if (nm == null || nm.channel() == null) return;
		Channel ch = nm.channel();
		if (ch != hookedImmersiveChannel) {
			hookedImmersiveChannel = ch;
			if (ch.pipeline().get("nls_probe_out") == null) {
				ch.pipeline().addFirst("nls_probe_out", new ChannelOutboundHandlerAdapter() {
					@Override
					public void write(final ChannelHandlerContext ctx, final Object msg, final ChannelPromise promise) throws Exception {
						if (ImmersiveLoading.active()) {
							if (msg instanceof CPlayerPacket.PositionPacket
								|| msg instanceof CPlayerPacket.RotationPacket
								|| (msg instanceof CPlayerPacket && !(msg instanceof CPlayerPacket.PositionRotationPacket))) {
								leakedPrematureMovePackets.incrementAndGet();
							} else if (msg instanceof CKeepAlivePacket) {
								allowedControlPacketsDuringImmersive.incrementAndGet();
							}
						}
						super.write(ctx, msg, promise);
					}
				});
			}
		}
		if (!injectedTestPacketsDuringImmersive && mc.player != null) {
			injectedTestPacketsDuringImmersive = true;
			mc.getConnection().send(new CPlayerPacket.PositionPacket(mc.player.getX(), mc.player.getY(), mc.player.getZ(), false));
			mc.getConnection().send(new CKeepAlivePacket(1165L));
		}
	}

	private static void stepMandatory(final Minecraft mc) throws Exception {
		switch (mandatoryStep) {
			case BOOT_MODLIST_CONFIG: {
				if (mc.getOverlay() != null || !(mc.screen instanceof MainMenuScreen)) return;
				phaseFrames++;
				if (phaseFrames < 5) return;
				verifyProductionSrgAndJava8();
				verifyExpectedModsAndCompatHooks();
				verifyScenarioPrecedenceAndMigration();
				switchLanguageSync(mc, "zh_cn");
				mc.setScreen(new ModListScreen(mc.screen));
				mandatoryStep = MandatoryStep.VERIFY_MODLIST_RENDER;
				phaseFrames = 0;
				break;
			}
			case VERIFY_MODLIST_RENDER: {
				check(mc.screen instanceof ModListScreen, "Expected ModListScreen");
				phaseFrames++;
				if (phaseFrames < 4) return;
				Optional<? extends ModContainer> container = ModList.get().getModContainerById(NoLoadingScreen.MOD_ID);
				check(container.isPresent(), "ModList missing noloadingscreen ModContainer");
				Optional<BiFunction<Minecraft, Screen, Screen>> factory =
					ConfigGuiHandler.getGuiFactoryFor(
						(net.minecraftforge.fml.loading.moddiscovery.ModInfo) container.get().getModInfo()
					);
				check(factory.isPresent(), "Forge Mods list Config button factory missing for noloadingscreen");
				Screen configScreen = factory.get().apply(mc, new MainMenuScreen());
				check(configScreen instanceof NoLoadingScreenOptionsScreen,
					"Config button factory did not return NoLoadingScreenOptionsScreen");
				mc.setScreen(configScreen);
				mandatoryStep = MandatoryStep.VERIFY_CONFIG_FROM_MODLIST_ZH;
				phaseFrames = 0;
				break;
			}
			case VERIFY_CONFIG_FROM_MODLIST_ZH: {
				check(mc.screen instanceof NoLoadingScreenOptionsScreen, "Expected ZH NoLoadingScreenOptionsScreen");
				phaseFrames++;
				if (phaseFrames < 4) return;
				verifyOptionsScreenLayout(mc, (NoLoadingScreenOptionsScreen) mc.screen, "NoLoadingScreen 设置");
				((NoLoadingScreenOptionsScreen) mc.screen).onClose();
				switchLanguageSync(mc, "en_us");
				mc.setScreen(new NoLoadingScreenOptionsScreen(new MainMenuScreen()));
				mandatoryStep = MandatoryStep.VERIFY_OPTIONS_EN;
				phaseFrames = 0;
				break;
			}
			case VERIFY_OPTIONS_EN: {
				check(mc.screen instanceof NoLoadingScreenOptionsScreen, "Expected EN NoLoadingScreenOptionsScreen");
				phaseFrames++;
				if (phaseFrames < 4) return;
				verifyOptionsScreenLayout(mc, (NoLoadingScreenOptionsScreen) mc.screen, "NoLoadingScreen Settings");
				((NoLoadingScreenOptionsScreen) mc.screen).onClose();

				// Scenario: loadWorld=OFF suppresses immersiveMode=ON and keeps vanilla loading screen
				NoLoadingScreenConfig cfg = NoLoadingScreenConfig.get();
				cfg.enabled = true;
				cfg.loadWorld = false;
				cfg.immersiveMode = true;
				cfg.loadNewDimension = true;
				cfg.saveWorld = false;
				cfg.save();
				check(!cfg.singleplayerImmersive(), "loadWorld=false must suppress singleplayerImmersive()");

				resetLoadTrackers();
				startCreateWorld(mc, MANDATORY_WORLD, 314159265L);
				mandatoryStep = MandatoryStep.SP_CREATE_LOADWORLD_OFF;
				phaseFrames = 0;
				break;
			}
			case SP_CREATE_LOADWORLD_OFF: {
				check(!PlaceholderWorld.active(), "PlaceholderWorld must NOT activate when loadWorld=false");
				check(!ImmersiveLoading.active(), "ImmersiveLoading must NOT activate when loadWorld=false");
				if (mc.level != null && mc.player != null) {
					check(sawVanillaLoadScreen, "Expected vanilla loading screen when loadWorld=false");
					check(maxImmersiveOrder == 0, "Immersive stages must remain 0 when loadWorld=false");
					mandatoryStep = MandatoryStep.SP_IN_WORLD_DIM_ON_TO_NETHER;
					phaseFrames = 0;
				}
				break;
			}
			case SP_IN_WORLD_DIM_ON_TO_NETHER: {
				phaseFrames++;
				if (phaseFrames < 15) return;
				NoLoadingScreenConfig.get().loadNewDimension = true;
				resetLoadTrackers();
				IntegratedServer server = mc.getSingleplayerServer();
				final UUID uuid = mc.player.getUUID();
				server.execute(new Runnable() {
					@Override
					public void run() {
						ServerPlayerEntity sp = server.getPlayerList().getPlayer(uuid);
						ServerWorld nether = server.getLevel(World.NETHER);
						sp.teleportTo(nether, 8.5, 70.0, 8.5, 0.0F, 0.0F);
					}
				});
				mandatoryStep = MandatoryStep.SP_WAIT_NETHER_DIM_ON;
				phaseFrames = 0;
				break;
			}
			case SP_WAIT_NETHER_DIM_ON: {
				check(!(mc.screen instanceof DownloadTerrainScreen),
					"DownloadTerrainScreen leaked when loadNewDimension=true");
				if (mc.level != null && mc.level.dimension() == World.NETHER && !PlaceholderWorld.active()) {
					phaseFrames++;
					if (phaseFrames >= 10) {
						mandatoryStep = MandatoryStep.SP_DIM_OFF_TO_END;
						phaseFrames = 0;
					}
				}
				break;
			}
			case SP_DIM_OFF_TO_END: {
				NoLoadingScreenConfig.get().loadNewDimension = false;
				resetLoadTrackers();
				IntegratedServer server = mc.getSingleplayerServer();
				final UUID uuid = mc.player.getUUID();
				server.execute(new Runnable() {
					@Override
					public void run() {
						ServerPlayerEntity sp = server.getPlayerList().getPlayer(uuid);
						ServerWorld theEnd = server.getLevel(World.END);
						sp.teleportTo(theEnd, 8.5, 70.0, 8.5, 0.0F, 0.0F);
					}
				});
				mandatoryStep = MandatoryStep.SP_WAIT_END_DIM_OFF;
				phaseFrames = 0;
				break;
			}
			case SP_WAIT_END_DIM_OFF: {
				check(!PlaceholderWorld.active(), "PlaceholderWorld must NOT activate when loadNewDimension=false");
				if (mc.level != null && mc.level.dimension() == World.END) {
					phaseFrames++;
					if (phaseFrames >= 10) {
						NoLoadingScreenConfig.get().loadNewDimension = true;
						mandatoryStep = MandatoryStep.SP_BACK_TO_OVERWORLD_AND_MARKERS;
						phaseFrames = 0;
					}
				}
				break;
			}
			case SP_BACK_TO_OVERWORLD_AND_MARKERS: {
				markersPlaced.set(false);
				IntegratedServer server = mc.getSingleplayerServer();
				final UUID uuid = mc.player.getUUID();
				server.execute(new Runnable() {
					@Override
					public void run() {
						ServerPlayerEntity sp = server.getPlayerList().getPlayer(uuid);
						ServerWorld ow = server.getLevel(World.OVERWORLD);
						ServerWorld nether = server.getLevel(World.NETHER);
						sp.teleportTo(ow, 8.5, 80.0, 8.5, 0.0F, 0.0F);
						BlockPos base = sp.blockPosition();
						ow.setBlockAndUpdate(base.below(), Blocks.STONE.defaultBlockState());
						ow.setBlockAndUpdate(base.east(2).below(), Blocks.STONE.defaultBlockState());
						ow.setBlockAndUpdate(base.east(3).below(), Blocks.GRASS_BLOCK.defaultBlockState());
						ow.setBlockAndUpdate(base.east(4).below(), Blocks.GRASS_BLOCK.defaultBlockState());
						anvilPos = base.east(2);
						grassPos = base.east(3);
						flowerPos = base.east(4);
						ow.setBlockAndUpdate(anvilPos, Blocks.ANVIL.defaultBlockState());
						ow.setBlockAndUpdate(grassPos, Blocks.GRASS.defaultBlockState());
						ow.setBlockAndUpdate(flowerPos, Blocks.POPPY.defaultBlockState());
						ArmorStandEntity stand = new ArmorStandEntity(ow, base.getX() + 2.5, base.getY(), base.getZ() + 2.5);
						stand.setNoGravity(true);
						stand.setCustomName(new StringTextComponent("NlsImmersiveMarker"));
						ow.addFreshEntity(stand);
						sp.setHealth(13.0F);

						// Snapshot authentic Play & Chunk packets for TCP multiplayer tests
						snapshotMultiplayerPackets(server, ow, nether);
						markersPlaced.set(true);
					}
				});
				mandatoryStep = MandatoryStep.SP_WAIT_MARKERS_SYNC;
				phaseFrames = 0;
				break;
			}
			case SP_WAIT_MARKERS_SYNC: {
				if (!markersPlaced.get() || mc.level == null || mc.level.dimension() != World.OVERWORLD
					|| mc.player == null || mc.player.getHealth() != 13.0F || PlaceholderWorld.active()) {
					return;
				}
				// Test saveWorld = OFF
				NoLoadingScreenConfig.get().saveWorld = false;
				sawSavingWorldView = false;
				mc.level.disconnect();
				mc.clearLevel(new DirtMessageScreen(new TranslationTextComponent("menu.savingLevel")));
				check(!sawSavingWorldView, "SavingWorldView must NOT activate when saveWorld=false");
				mc.setScreen(new MainMenuScreen());
				mandatoryStep = MandatoryStep.SP_AFTER_SAVE_OFF_REOPEN_STANDARD;
				phaseFrames = 0;
				break;
			}
			case SP_AFTER_SAVE_OFF_REOPEN_STANDARD: {
				if (mc.level != null || !(mc.screen instanceof MainMenuScreen)) return;
				NoLoadingScreenConfig cfg = NoLoadingScreenConfig.get();
				cfg.loadWorld = true;
				cfg.immersiveMode = false;
				cfg.saveWorld = true;
				resetLoadTrackers();
				mandatoryStep = MandatoryStep.SP_WAIT_STANDARD_REOPEN;
				mc.loadLevel(MANDATORY_WORLD);
				break;
			}
			case SP_WAIT_STANDARD_REOPEN: {
				check(!sawVanillaLoadScreen, "Vanilla loading screen leaked during standard loadWorld=true reopen");
				if (mc.level != null && mc.player != null && !PlaceholderWorld.active() && !NoLoadingScreen.isLoading()) {
					if (standardReopenMs == 0L) {
						standardReopenMs = System.currentTimeMillis() - loadStartWallMs;
					}
					check(sawPlaceholder, "PlaceholderWorld did not activate on standard reopen");
					phaseFrames++;
					if (phaseFrames >= 15) {
						// Test saveWorld = ON
						sawSavingWorldView = false;
						mc.level.disconnect();
						mc.clearLevel(new DirtMessageScreen(new TranslationTextComponent("menu.savingLevel")));
						check(sawSavingWorldView, "SavingWorldView must activate when saveWorld=true");
						mc.setScreen(new MainMenuScreen());
						mandatoryStep = MandatoryStep.SP_AFTER_SAVE_ON_REOPEN_IMMERSIVE;
						phaseFrames = 0;
					}
				}
				break;
			}
			case SP_AFTER_SAVE_ON_REOPEN_IMMERSIVE: {
				if (mc.level != null || !(mc.screen instanceof MainMenuScreen)) return;
				NoLoadingScreenConfig.get().loadWorld = true;
				NoLoadingScreenConfig.get().immersiveMode = true;
				resetLoadTrackers();
				hookedImmersiveChannel = null;
				injectedTestPacketsDuringImmersive = false;
				leakedPrematureMovePackets.set(0);
				allowedControlPacketsDuringImmersive.set(0);
				mandatoryStep = MandatoryStep.SP_WAIT_IMMERSIVE_REOPEN;
				mc.loadLevel(MANDATORY_WORLD);
				break;
			}
			case SP_WAIT_IMMERSIVE_REOPEN: {
				check(!sawVanillaLoadScreen, "Vanilla loading screen leaked during immersive reopen");
				if (mc.level != null && mc.player != null && !PlaceholderWorld.active()
					&& !ImmersiveLoading.active() && !NoLoadingScreen.isLoading() && mc.player.tickCount >= 20) {
					immersiveReopenMs = System.currentTimeMillis() - loadStartWallMs;
					check(maxImmersiveOrder == ImmersiveStage.STAGE_7_DECORATIONS_AND_ENTITIES.order(),
						"Immersive reopen missed Stage 7; seen=" + seenStages);
					immersiveReopenStages = seenStages.toString();
					check(seenStages.size() == 7, "Immersive reopen skipped stages: " + seenStages);
					verifyInWorldWaveyCapes(mc);
					check(injectedTestPacketsDuringImmersive, "Immersive outbound packet probe did not fire");
					check(leakedPrematureMovePackets.get() == 0,
						"Premature CPlayerPacket leaked over wire before Stage 7: " + leakedPrematureMovePackets.get());
					check(allowedControlPacketsDuringImmersive.get() >= 1,
						"Control CKeepAlivePacket was wrongly blocked during immersive loading");
					check(mc.level.getBlockState(anvilPos).is(Blocks.ANVIL), "Deferred Anvil missing after Stage 7");
					check(mc.level.getBlockState(grassPos).is(Blocks.GRASS), "Deferred Grass missing after Stage 7");
					check(mc.level.getBlockState(flowerPos).is(Blocks.POPPY), "Deferred Poppy missing after Stage 7");
					boolean foundStand = false;
					for (Entity e : mc.level.entitiesForRendering()) {
						if (e.getCustomName() != null && "NlsImmersiveMarker".equals(e.getCustomName().getString())) {
							foundStand = true;
							break;
						}
					}
					check(foundStand, "Deferred NlsImmersiveMarker entity missing after Stage 7");

					NoLoadingScreenConfig.get().immersiveMode = false;
					mc.level.disconnect();
					mc.clearLevel(new DirtMessageScreen(new TranslationTextComponent("menu.savingLevel")));
					mc.setScreen(new MainMenuScreen());
					mandatoryStep = MandatoryStep.MP_START_SERVER_AND_JOIN_OFF;
					phaseFrames = 0;
				}
				break;
			}

			// ----------------- MULTIPLAYER REAL TCP SCENARIOS -----------------
			case MP_START_SERVER_AND_JOIN_OFF: {
				if (mc.level != null || mc.getSingleplayerServer() != null || !(mc.screen instanceof MainMenuScreen)) return;
				startEmbeddedMpServer();
				NoLoadingScreenConfig cfg = NoLoadingScreenConfig.get();
				cfg.enabled = true;
				cfg.joinServer = false;
				cfg.loadNewWorld = false;
				mpStallInLogin = false;
				mpActiveClientChannel = null;
				resetLoadTrackers();
				mc.setScreen(new ConnectingScreen(new MainMenuScreen(), mc, "127.0.0.1", mpPort));
				mandatoryStep = MandatoryStep.MP_JOIN_OFF_STALL_CHECK;
				phaseFrames = 0;
				break;
			}
			case MP_JOIN_OFF_STALL_CHECK: {
				check(!PlaceholderWorld.active(), "PlaceholderWorld must NOT activate when joinServer=false");
				if (mpActiveClientChannel == null) return;
				if (phaseFrames == 0) {
					sendMpPacket(mpOverworldJoinPkt);
					sendMpPacket(mpTagsPkt);
				}
				phaseFrames++;
				if (phaseFrames < 8) return;
				check(sawVanillaLoadScreen || mc.screen instanceof ConnectingScreen || mc.screen instanceof DownloadTerrainScreen,
					"Vanilla ConnectingScreen/DownloadTerrainScreen must remain visible when joinServer=false");
				sendMpWorldData(mpOverworldChunks);
				mandatoryStep = MandatoryStep.MP_JOIN_OFF_WAIT_IN_WORLD;
				phaseFrames = 0;
				break;
			}
			case MP_JOIN_OFF_WAIT_IN_WORLD: {
				if (mc.level != null && mc.player != null && !(mc.screen instanceof DownloadTerrainScreen)
					&& !(mc.screen instanceof ConnectingScreen)) {
					check(!mc.isLocalServer() && mc.getSingleplayerServer() == null, "Must be remote TCP multiplayer");
					phaseFrames++;
					if (phaseFrames >= 8) {
						mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_OFF_RESPAWN;
						phaseFrames = 0;
					}
				}
				break;
			}
			case MP_LOAD_NEW_WORLD_OFF_RESPAWN: {
				NoLoadingScreenConfig.get().loadNewWorld = false;
				resetLoadTrackers();
				sendMpPacket(mpNetherRespawnPkt);
				mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_OFF_STALL_CHECK;
				phaseFrames = 0;
				break;
			}
			case MP_LOAD_NEW_WORLD_OFF_STALL_CHECK: {
				check(!PlaceholderWorld.active(), "PlaceholderWorld must NOT activate when loadNewWorld=false");
				phaseFrames++;
				if (phaseFrames < 8) return;
				check(mc.screen instanceof DownloadTerrainScreen || sawVanillaLoadScreen,
					"Expected vanilla DownloadTerrainScreen when loadNewWorld=false");
				sendMpWorldData(mpNetherChunks);
				mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_OFF_WAIT_NETHER;
				phaseFrames = 0;
				break;
			}
			case MP_LOAD_NEW_WORLD_OFF_WAIT_NETHER: {
				if (mc.level != null && mc.level.dimension() == World.NETHER && mc.screen == null) {
					phaseFrames++;
					if (phaseFrames >= 8) {
						mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_ON_SUBSERVER;
						phaseFrames = 0;
					}
				}
				break;
			}
			case MP_LOAD_NEW_WORLD_ON_SUBSERVER: {
				NoLoadingScreenConfig.get().loadNewWorld = true;
				resetLoadTrackers();
				// Second SJoinGamePacket during active PLAY simulates BungeeCord/Velocity subserver switch!
				sendMpPacket(mpSubserverJoinPkt);
				sendMpPacket(mpTagsPkt);
				mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_ON_SUBSERVER_STALL;
				phaseFrames = 0;
				break;
			}
			case MP_LOAD_NEW_WORLD_ON_SUBSERVER_STALL: {
				phaseFrames++;
				if (phaseFrames < 8) return;
				check(!(mc.screen instanceof DownloadTerrainScreen),
					"DownloadTerrainScreen must be suppressed during subserver switch when loadNewWorld=true");
				check(PlaceholderWorld.active() || NoLoadingScreen.scenario() == LoadingScenario.MULTIPLAYER_LOAD_NEW_WORLD,
					"Expected retained world / MULTIPLAYER_LOAD_NEW_WORLD during subserver transfer");
				sendMpWorldData(mpOverworldChunks);
				mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_ON_SUBSERVER_WAIT;
				phaseFrames = 0;
				break;
			}
			case MP_LOAD_NEW_WORLD_ON_SUBSERVER_WAIT: {
				if (mc.level != null && mc.level.dimension() == World.OVERWORLD
					&& !PlaceholderWorld.active() && mc.screen == null) {
					phaseFrames++;
					if (phaseFrames >= 8) {
						mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_ON_DIM_AND_KICK;
						phaseFrames = 0;
					}
				}
				break;
			}
			case MP_LOAD_NEW_WORLD_ON_DIM_AND_KICK: {
				if (phaseFrames == 0) {
					NoLoadingScreenConfig.get().loadNewWorld = true;
					resetLoadTrackers();
					sendMpPacket(mpNetherRespawnPkt);
				}
				phaseFrames++;
				if (phaseFrames < 8) return;
				check(!(mc.screen instanceof DownloadTerrainScreen),
					"DownloadTerrainScreen leaked during MP dimension switch with loadNewWorld=true");
				// Kick MID-TRANSFER while world arrival is still pending!
				sendMpPacket(new SDisconnectPacket(new StringTextComponent("Kicked mid-transfer")));
				mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_ON_KICK_ASSERT;
				phaseFrames = 0;
				break;
			}
			case MP_LOAD_NEW_WORLD_ON_KICK_ASSERT: {
				if (mc.screen instanceof DisconnectedScreen) {
					check(!PlaceholderWorld.active(), "PlaceholderWorld leaked after mid-transfer kick");
					check(mc.level == null, "ClientWorld leaked after mid-transfer kick");
					mc.setScreen(new MainMenuScreen());
					mandatoryStep = MandatoryStep.MP_JOIN_ON_START;
					phaseFrames = 0;
				}
				break;
			}
			case MP_JOIN_ON_START: {
				if (!(mc.screen instanceof MainMenuScreen)) return;
				NoLoadingScreenConfig.get().joinServer = true;
				NoLoadingScreenConfig.get().loadNewWorld = true;
				mpStallInLogin = true;
				mpActiveClientChannel = null;
				resetLoadTrackers();
				mc.setScreen(new ConnectingScreen(new MainMenuScreen(), mc, "127.0.0.1", mpPort));
				mandatoryStep = MandatoryStep.MP_JOIN_ON_LOGIN_STALL_CHECK;
				phaseFrames = 0;
				break;
			}
			case MP_JOIN_ON_LOGIN_STALL_CHECK: {
				if (mpActiveClientChannel == null) return;
				phaseFrames++;
				if (phaseFrames < 8) return;
				check(PlaceholderWorld.active(), "PlaceholderWorld must activate during initial server join when joinServer=true");
				check(mc.screen == null, "ConnectingScreen must be hidden while joinServer=true placeholder is active");
				check(NoLoadingScreen.scenario() == LoadingScenario.MULTIPLAYER_JOIN_SERVER,
					"Expected MULTIPLAYER_JOIN_SERVER scenario");
				completeMpLoginAndSendWorld();
				mandatoryStep = MandatoryStep.MP_JOIN_ON_WAIT_IN_WORLD;
				phaseFrames = 0;
				break;
			}
			case MP_JOIN_ON_WAIT_IN_WORLD: {
				check(!(mc.screen instanceof ConnectingScreen) && !(mc.screen instanceof DownloadTerrainScreen),
					"Loading screen leaked during joinServer=true initial connection");
				if (mc.level != null && mc.player != null && !PlaceholderWorld.active() && mc.screen == null) {
					phaseFrames++;
					if (phaseFrames >= 8) {
						mpFirstRemoteLevel = mc.level;
						sendMpPacket(new SDisconnectPacket(new StringTextComponent("Kicked in-world")));
						mandatoryStep = MandatoryStep.MP_IN_WORLD_KICK_ASSERT;
						phaseFrames = 0;
					}
				}
				break;
			}
			case MP_IN_WORLD_KICK_ASSERT: {
				if (mc.screen instanceof DisconnectedScreen) {
					check(!PlaceholderWorld.active() && mc.level == null, "World not cleaned up after in-world kick");
					mandatoryStep = MandatoryStep.MP_RECONNECT_START;
					phaseFrames = 0;
				}
				break;
			}
			case MP_RECONNECT_START: {
				mpStallInLogin = false;
				mpActiveClientChannel = null;
				resetLoadTrackers();
				mc.setScreen(new ConnectingScreen(new MainMenuScreen(), mc, "127.0.0.1", mpPort));
				mandatoryStep = MandatoryStep.MP_RECONNECT_WAIT_IN_WORLD;
				phaseFrames = 0;
				break;
			}
			case MP_RECONNECT_WAIT_IN_WORLD: {
				if (mpActiveClientChannel != null && phaseFrames == 0) {
					phaseFrames = 1;
					sendMpPacket(mpOverworldJoinPkt);
					sendMpPacket(mpTagsPkt);
					sendMpWorldData(mpOverworldChunks);
				}
				if (mc.level != null && mc.player != null && !PlaceholderWorld.active() && mc.screen == null) {
					check(mc.level != mpFirstRemoteLevel, "Reconnect reused stale invalidated ClientWorld!");
					mpFirstRemoteLevel = null;
					mc.level.disconnect();
					mc.clearLevel();
					mc.setScreen(new MainMenuScreen());
					mandatoryStep = MandatoryStep.MP_CANCEL_START;
					phaseFrames = 0;
				}
				break;
			}
			case MP_CANCEL_START: {
				if (mc.level != null || !(mc.screen instanceof MainMenuScreen)) return;
				NoLoadingScreenConfig.get().joinServer = true;
				mpStallInLogin = true;
				mpActiveClientChannel = null;
				resetLoadTrackers();
				mc.setScreen(new ConnectingScreen(new MainMenuScreen(), mc, "127.0.0.1", mpPort));
				mandatoryStep = MandatoryStep.MP_CANCEL_STALL_AND_ABORT;
				phaseFrames = 0;
				break;
			}
			case MP_CANCEL_STALL_AND_ABORT: {
				if (mpActiveClientChannel == null) return;
				phaseFrames++;
				if (phaseFrames < 8) return;
				check(PlaceholderWorld.active() && mc.screen == null, "Expected active joinServer placeholder before cancel");
				check(NoLoadingScreen.openLoadingPauseScreen() && mc.screen instanceof LoadingPauseScreen,
					"openLoadingPauseScreen did not mount LoadingPauseScreen during suppressed connect");
				NoLoadingScreen.cancelSuppressedConnect();
				check(!PlaceholderWorld.active() && mc.level == null && mc.screen instanceof MainMenuScreen,
					"Cancelling suppressed connect did not cleanly restore MainMenuScreen");

				stopEmbeddedMpServer();
				finished = true;
				mandatoryStep = MandatoryStep.DONE;
				String summary = "[NLS-PROD-MANDATORY-PASS] target=forge-1.16.5 java=" + System.getProperty("java.version")
					+ " naming=" + FMLLoader.getNaming()
					+ " standardReopenMs=" + standardReopenMs
					+ " immersiveReopenMs=" + immersiveReopenMs
					+ " leakedMovePkts=" + leakedPrematureMovePackets.get()
					+ " allowedControlPkts=" + allowedControlPacketsDuringImmersive.get()
					+ " stages=" + immersiveReopenStages;
				NoLoadingScreen.LOGGER.info(summary);
				System.out.println(summary);
				mc.stop();
				break;
			}
			default:
				break;
		}
	}

	private static void switchLanguageSync(final Minecraft mc, final String code) {
		LanguageManager lm = mc.getLanguageManager();
		Language lang = lm.getLanguage(code);
		check(lang != null, "Language missing: " + code);
		lm.setSelected(lang);
		lm.onResourceManagerReload(mc.getResourceManager());
	}

	private static void verifyOptionsScreenLayout(
		final Minecraft mc, final NoLoadingScreenOptionsScreen screen, final String expectedTitle
	) {
		check(expectedTitle.equals(screen.getTitle().getString()),
			"Options title mismatch: expected '" + expectedTitle + "', got '" + screen.getTitle().getString() + "'");
		OptionsRowList list = screen.optionList();
		check(list != null && list.children().size() == 7, "Expected 7 rows in OptionsRowList");
		int[] expectedChildCounts = new int[]{1, 2, 1, 2, 2, 1, 2};
		int expectedLeftX = screen.width / 2 - 155;
		int expectedRightX = expectedLeftX + 160;
		for (int i = 0; i < 7; i++) {
			OptionsRowList.Row row = list.children().get(i);
			List<? extends IGuiEventListener> kids = row.children();
			check(kids.size() == expectedChildCounts[i],
				"Row " + i + " expected " + expectedChildCounts[i] + " widgets, got " + kids.size());
			if (kids.size() == 2) {
				Widget left = (Widget) kids.get(0);
				Widget right = (Widget) kids.get(1);
				check(left.x == expectedLeftX && right.x == expectedRightX,
					"Two-column symmetry mismatch on row " + i + ": left=" + left.x + " right=" + right.x);
				String lt = left.getMessage().getString();
				String rt = right.getMessage().getString();
				check(!lt.matches("^\\d+\\..*") && !rt.matches("^\\d+\\..*"), "Option label must not show numbering");
			}
		}
		List<IReorderingProcessor> lines = NoLoadingScreenOptionsScreen.splitMultilineTooltip(
			mc.font, new TranslationTextComponent("noloadingscreen.option.immersiveMode.tooltip")
		);
		check(lines.size() >= 2, "Expected >=2 wrapped lines for immersiveMode tooltip, got " + lines.size());
	}

	private static void verifyScenarioPrecedenceAndMigration() throws Exception {
		NoLoadingScreenConfig c = new NoLoadingScreenConfig();
		c.loadWorld = true;
		c.immersiveMode = true;
		c.loadNewDimension = true;
		c.saveWorld = true;
		c.joinServer = true;
		c.loadNewWorld = true;
		c.loadingOverlay = true;
		c.enabled = false;
		check(!c.singleplayerLoadWorld() && !c.singleplayerImmersive()
			&& !c.singleplayerDimension() && !c.singleplayerSave()
			&& !c.multiplayerJoin() && !c.multiplayerTransfer(),
			"Master switch enabled=false must override all 6 scenarios");
		c.enabled = true;
		c.loadWorld = false;
		check(!c.singleplayerLoadWorld() && !c.singleplayerImmersive(),
			"loadWorld=false must disable singleplayerImmersive()");

		Path tmp = Files.createTempFile("nls-1165-mig-", ".json");
		try {
			String legacy = "{\"enabled\":true,\"loadingOverlay\":true,\"retainWorldOnKick\":true,\"multiplayerWaitSeconds\":30}";
			Files.write(tmp, legacy.getBytes(StandardCharsets.UTF_8));
			NoLoadingScreenConfig mig = NoLoadingScreenConfig.loadFrom(tmp);
			check(mig.enabled && mig.loadingOverlay && mig.loadWorld && !mig.immersiveMode
				&& mig.loadNewDimension && mig.saveWorld && !mig.joinServer && mig.loadNewWorld,
				"Legacy migration failed");
			mig.saveTo(tmp);
			String out = new String(Files.readAllBytes(tmp), StandardCharsets.UTF_8);
			check(!out.contains("retainWorldOnKick") && !out.contains("multiplayerWaitSeconds"),
				"Obsolete fields not stripped");
		} finally {
			Files.deleteIfExists(tmp);
		}
	}

	private static void snapshotMultiplayerPackets(
		final IntegratedServer server, final ServerWorld ow, final ServerWorld nether
	) {
		DynamicRegistries.Impl regs = (DynamicRegistries.Impl) server.registryAccess();
		Set<RegistryKey<World>> levels = new HashSet<RegistryKey<World>>(
			Arrays.asList(World.OVERWORLD, World.NETHER, World.END)
		);
		DimensionType owDim = ow.dimensionType();
		DimensionType netherDim = nether.dimensionType();
		mpOverworldJoinPkt = new SJoinGamePacket(
			101, GameType.CREATIVE, GameType.CREATIVE, 101L, false,
			levels, regs, owDim, World.OVERWORLD, 20, 4, false, true, false, false
		);
		mpSubserverJoinPkt = new SJoinGamePacket(
			202, GameType.CREATIVE, GameType.CREATIVE, 202L, false,
			levels, regs, owDim, World.OVERWORLD, 20, 4, false, true, false, false
		);
		mpNetherRespawnPkt = new SRespawnPacket(
			netherDim, World.NETHER, 101L, GameType.CREATIVE, GameType.CREATIVE, false, false, false
		);
		mpTagsPkt = new STagsListPacket(server.getTags());
		mpCenterPkt = new SUpdateChunkPositionPacket(0, 0);
		mpPosPkt = new SPlayerPositionLookPacket(
			8.5, 80.0, 8.5, 0.0F, 0.0F, Collections.<SPlayerPositionLookPacket.Flags>emptySet(), 1
		);
		mpOverworldChunks.clear();
		mpNetherChunks.clear();
		for (int cx = -1; cx <= 1; cx++) {
			for (int cz = -1; cz <= 1; cz++) {
				Chunk owChunk = ow.getChunk(cx, cz);
				mpOverworldChunks.add(new SChunkDataPacket(owChunk, 65535));
				Chunk neChunk = nether.getChunk(cx, cz);
				mpNetherChunks.add(new SChunkDataPacket(neChunk, 65535));
			}
		}
	}

	private static void startEmbeddedMpServer() throws Exception {
		mpBossGroup = new NioEventLoopGroup(1);
		mpWorkerGroup = new NioEventLoopGroup(2);
		ServerBootstrap sb = new ServerBootstrap()
			.group(mpBossGroup, mpWorkerGroup)
			.channel(NioServerSocketChannel.class)
			.childHandler(new ChannelInitializer<SocketChannel>() {
				@Override
				protected void initChannel(final SocketChannel ch) {
					ch.attr(NetworkManager.ATTRIBUTE_PROTOCOL).set(ProtocolType.HANDSHAKING);
					ch.pipeline()
						.addLast("splitter", new NettyVarint21FrameDecoder())
						.addLast("decoder", new NettyPacketDecoder(PacketDirection.SERVERBOUND))
						.addLast("prepender", new NettyVarint21FrameEncoder())
						.addLast("encoder", new NettyPacketEncoder(PacketDirection.CLIENTBOUND))
						.addLast("handler", new SimpleChannelInboundHandler<IPacket<?>>() {
							@Override
							protected void channelRead0(final ChannelHandlerContext ctx, final IPacket<?> pkt) {
								if (pkt instanceof CHandshakePacket) {
									ctx.channel().attr(NetworkManager.ATTRIBUTE_PROTOCOL).set(ProtocolType.LOGIN);
								} else if (pkt instanceof CLoginStartPacket) {
									mpActiveClientChannel = ctx.channel();
									if (!mpStallInLogin) {
										finishLoginOnChannel(ctx.channel());
									}
								}
							}
						});
				}
			});
		mpBindChannel = sb.bind("127.0.0.1", 0).sync().channel();
		mpPort = ((InetSocketAddress) mpBindChannel.localAddress()).getPort();
		NoLoadingScreen.LOGGER.info("[NLS-PROD-MP] Embedded TCP server listening on 127.0.0.1:{}", Integer.valueOf(mpPort));
	}

	private static void finishLoginOnChannel(final Channel ch) {
		ch.eventLoop().execute(new Runnable() {
			@Override
			public void run() {
				GameProfile profile = new GameProfile(
					UUID.nameUUIDFromBytes("NlsMpTest".getBytes(StandardCharsets.UTF_8)), "NlsMpTest"
				);
				ch.writeAndFlush(new SLoginSuccessPacket(profile)).addListener(new ChannelFutureListener() {
					@Override
					public void operationComplete(final ChannelFuture future) {
						ch.attr(NetworkManager.ATTRIBUTE_PROTOCOL).set(ProtocolType.PLAY);
					}
				});
			}
		});
	}

	private static void completeMpLoginAndSendWorld() {
		final Channel ch = mpActiveClientChannel;
		check(ch != null, "No active MP channel");
		ch.eventLoop().execute(new Runnable() {
			@Override
			public void run() {
				GameProfile profile = new GameProfile(
					UUID.nameUUIDFromBytes("NlsMpTest".getBytes(StandardCharsets.UTF_8)), "NlsMpTest"
				);
				ch.writeAndFlush(new SLoginSuccessPacket(profile)).addListener(new ChannelFutureListener() {
					@Override
					public void operationComplete(final ChannelFuture future) {
						ch.attr(NetworkManager.ATTRIBUTE_PROTOCOL).set(ProtocolType.PLAY);
						ch.writeAndFlush(mpOverworldJoinPkt);
						ch.writeAndFlush(mpTagsPkt);
						ch.writeAndFlush(mpCenterPkt);
						for (SChunkDataPacket chunkPkt : mpOverworldChunks) {
							ch.writeAndFlush(chunkPkt);
						}
						ch.writeAndFlush(mpPosPkt);
					}
				});
			}
		});
	}

	private static void sendMpPacket(final IPacket<?> pkt) {
		final Channel ch = mpActiveClientChannel;
		check(ch != null && ch.isActive(), "MP channel inactive");
		ch.eventLoop().execute(new Runnable() {
			@Override
			public void run() {
				ch.writeAndFlush(pkt);
			}
		});
	}

	private static void sendMpWorldData(final List<SChunkDataPacket> chunks) {
		sendMpPacket(mpCenterPkt);
		for (SChunkDataPacket c : chunks) {
			sendMpPacket(c);
		}
		sendMpPacket(mpPosPkt);
	}

	private static void stopEmbeddedMpServer() {
		try {
			if (mpBindChannel != null) mpBindChannel.close().syncUninterruptibly();
		} catch (Throwable ignored) {}
		if (mpWorkerGroup != null) mpWorkerGroup.shutdownGracefully();
		if (mpBossGroup != null) mpBossGroup.shutdownGracefully();
	}

	private static void startCreateWorld(final Minecraft mc, final String name, final long seed) {
		DynamicRegistries.Impl registries = DynamicRegistries.builtin();
		WorldSettings ws = new WorldSettings(
			name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), DatapackCodec.DEFAULT
		);
		DimensionGeneratorSettings gen = DimensionGeneratorSettings.makeDefault(
			registries.registryOrThrow(Registry.DIMENSION_TYPE_REGISTRY),
			registries.registryOrThrow(Registry.BIOME_REGISTRY),
			registries.registryOrThrow(Registry.NOISE_GENERATOR_SETTINGS_REGISTRY)
		).withSeed(false, OptionalLong.of(seed));
		mc.createLevel(name, ws, registries, gen);
	}

	private static void resetLoadTrackers() {
		sawPlaceholder = false;
		sawVanillaLoadScreen = false;
		sawSavingWorldView = false;
		maxImmersiveOrder = 0;
		seenStages.clear();
		Arrays.fill(stageTimesMs, 0L);
		loadStartWallMs = System.currentTimeMillis();
	}

	private static boolean hasNlsMember(final Class<?> cls) {
		for (Method m : cls.getDeclaredMethods()) {
			if (m.getName().contains("nls$")) return true;
		}
		for (Field f : cls.getDeclaredFields()) {
			if (f.getName().contains("nls$")) return true;
		}
		return false;
	}

	private static void check(final boolean cond, final String msg) {
		if (!cond) fail(msg);
	}

	private static void fail(final String msg) {
		throw new AssertionError(msg);
	}
}
