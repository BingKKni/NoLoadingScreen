"""Compile native-Java probes and remap them using the preceding Forge build outputs."""
import os
import shutil
import subprocess
import zipfile
from pathlib import Path

WORKSPACE = Path(__file__).resolve().parents[4]
SCRATCH = WORKSPACE / "build" / "forge-acceptance" / "production"
SCRATCH.mkdir(parents=True, exist_ok=True)
GRADLE_CACHE = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches"
RENAMER_JAR = next((GRADLE_CACHE / "modules-2/files-2.1/net.minecraftforge/renamer/2.3.0").glob("*/renamer-2.3.0-all.jar"))

MODERN_TEMPLATE = r'''package io.github.bingkkni.noloadingscreen.probe;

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
import io.github.bingkkni.noloadingscreen.core.platform.ClientReadiness;
import io.github.bingkkni.noloadingscreen.core.platform.SceneRenderer;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericDirtMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.resources.language.LanguageManager;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.PacketDecoder;
import net.minecraft.network.PacketEncoder;
import net.minecraft.network.Varint21FrameDecoder;
import net.minecraft.network.Varint21LengthFieldPrepender;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.network.protocol.game.ClientboundSetDefaultSpawnPositionPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.game.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.network.protocol.login.ClientboundGameProfilePacket;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagNetworkSerialization;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.client.gui.ModListScreen;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;
__EXTRA_IMPORTS__

@Mod("nls_prod_probe")
public final class __CLASS_NAME__ {
	private static final String TARGET_ID = "__TARGET_ID__";
	private static final String MODE = System.getProperty("nls.probe.mode", "compat");
	private static final String EXPECTED_MODS = System.getProperty("nls.probe.expectedMods", "");

	public __CLASS_NAME__() {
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
		if (SavingWorldView.saving() || SavingWorldView.visible() || SavingWorldView.pending()) sawSavingWorldView = true;
		if (mc.screen instanceof LevelLoadingScreen || mc.screen instanceof ReceivingLevelScreen) {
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
	// COMPAT MODE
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
	private static final String COMPAT_WORLD = "nls_prod_compat_world";

	private static void stepCompat(final Minecraft mc) throws Exception {
		switch (compatStep) {
			case BOOT -> {
				if (mc.getOverlay() != null) {
					if (phaseFrames++ % 60 == 0) {
						NoLoadingScreen.LOGGER.info("[NLS-PROBE-BOOT] waiting on overlay={} screen={}",
							mc.getOverlay().getClass().getName(), mc.screen);
					}
					return;
				}
				if (!(mc.screen instanceof TitleScreen)) {
					if (mc.screen != null && phaseFrames++ % 15 == 0) {
						NoLoadingScreen.LOGGER.info("[NLS-PROBE-BOOT] non-TitleScreen screen={} title='{}'",
							mc.screen.getClass().getName(), mc.screen.getTitle().getString());
						if (mc.screen.getClass().getName().contains("LoadingErrorScreen")) {
							if (!LoadingModList.get().getErrors().isEmpty()) {
								fail("Forge opened LoadingErrorScreen with errors: " + LoadingModList.get().getErrors());
							}
							NoLoadingScreen.LOGGER.info("[NLS-PROBE-BOOT] Dismissing warning-only LoadingErrorScreen (0 errors, warnings={})",
								net.minecraftforge.fml.ModLoader.get().getWarnings());
							mc.setScreen(new TitleScreen());
							phaseFrames = 0;
						}
					}
					return;
				}
				phaseFrames++;
				if (phaseFrames < 5) return;
				verifyProductionSrgAndJava17();
				verifyExpectedModsAndCompatHooks();
				check(SettingsCommand.execute("/nls") && mc.screen instanceof NoLoadingScreenOptionsScreen,
					"/nls failed to open NoLoadingScreenOptionsScreen");
				compatStep = CompatStep.OPTIONS_CHECK;
				phaseFrames = 0;
			}
			case OPTIONS_CHECK -> {
				check(mc.screen instanceof NoLoadingScreenOptionsScreen, "Expected NoLoadingScreenOptionsScreen");
				phaseFrames++;
				if (phaseFrames < 5) return;
				verifyOptionsRows(mc, (NoLoadingScreenOptionsScreen) mc.screen, null);
				((NoLoadingScreenOptionsScreen) mc.screen).onClose();

				NoLoadingScreenConfig cfg = NoLoadingScreenConfig.get();
				cfg.enabled = true;
				cfg.loadingOverlay = true;
				cfg.loadWorld = true;
				cfg.immersiveMode = true;
				cfg.loadNewDimension = true;
				cfg.saveWorld = true;
				cfg.save();

				resetLoadTrackers();
				startCreateWorld(mc, COMPAT_WORLD, 1701277L);
				compatStep = CompatStep.WAIT_IMMERSIVE_WORLD;
				phaseFrames = 0;
			}
			case WAIT_IMMERSIVE_WORLD -> {
				check(!sawVanillaLoadScreen, "Vanilla loading screen leaked during immersive world create");
				if (mc.level != null && mc.player != null && !PlaceholderWorld.active()
					&& !ImmersiveLoading.active() && ClientReadiness.loaded(mc.player)) {
					check(sawPlaceholder, "PlaceholderWorld did not activate during world create");
					check(maxImmersiveOrder == ImmersiveStage.STAGE_7_DECORATIONS_AND_ENTITIES.order(),
						"Did not reach Stage 7; seen=" + seenStages);
					check(seenStages.size() == 7, "Immersive create skipped stages: " + seenStages);
					compatStep = CompatStep.IN_WORLD_VERIFY;
					phaseFrames = 0;
				}
			}
			case IN_WORLD_VERIFY -> {
				phaseFrames++;
				if (phaseFrames < 25) return;
				int rendered = SceneRenderer.countRenderedSections(mc);
				check(rendered > 0, "Expected rendered chunks > 0 in modded SRG world, got " + rendered);
				verifyInWorldWaveyCapes(mc);
				long totalImmersiveMs = System.currentTimeMillis() - loadStartWallMs;
				NoLoadingScreen.LOGGER.info(
					"[NLS-PROD-COMPAT] In-world verified ({}): renderedSections={} immersiveTotalMs={} seenStages={}",
					TARGET_ID, Integer.valueOf(rendered), Long.valueOf(totalImmersiveMs), seenStages
				);
				sawSavingWorldView = false;
				compatStep = CompatStep.WAIT_SAVE_BACK;
				phaseFrames = 0;
				mc.level.disconnect();
				mc.clearLevel(new GenericDirtMessageScreen(translatable("menu.savingLevel")));
				mc.setScreen(new TitleScreen());
			}
			case WAIT_SAVE_BACK -> {
				if (mc.level == null && mc.screen instanceof TitleScreen) {
					check(sawSavingWorldView, "SavingWorldView did not activate during save");
					finished = true;
					compatStep = CompatStep.DONE;
					String msg = "[NLS-PROD-COMPAT-PASS] target=" + TARGET_ID
						+ " java=" + System.getProperty("java.version")
						+ " naming=" + FMLLoader.getNaming()
						+ " stages=" + seenStages
						+ " stage7Ms=" + stageTimesMs[7]
						+ " savingView=" + sawSavingWorldView;
					NoLoadingScreen.LOGGER.info(msg);
					System.out.println(msg);
					mc.stop();
				}
			}
			default -> {}
		}
	}

	private static void verifyProductionSrgAndJava17() {
		check(Runtime.version().feature() == 17,
			"Must run on genuine Java 17, got " + System.getProperty("java.version"));
		check(FMLLoader.isProduction(), "FMLLoader.isProduction() must be true");
		check("srg".equals(FMLLoader.getNaming()), "FMLLoader.getNaming() must be srg, got " + FMLLoader.getNaming());
		check(LoadingModList.get() != null && LoadingModList.get().getErrors().isEmpty(),
			"LoadingModList has errors: " + (LoadingModList.get() == null ? "null" : LoadingModList.get().getErrors()));
		check(hasNlsMember(Minecraft.class), "SRG Mixin failed to transform Minecraft.class");
	}

	private static void verifyExpectedModsAndCompatHooks() throws Exception {
		Set<String> expected = new HashSet<>();
		if (EXPECTED_MODS != null && !EXPECTED_MODS.isBlank()) {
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
			check(plugin.shouldApplyMixin("net.minecraft.client.renderer.entity.EntityRenderDispatcher",
				"io.github.bingkkni.noloadingscreen.compat.mixin.RetainedEntityVisibilityMixin"),
				"CompatibilityMixinPlugin did not activate RetainedEntityVisibilityMixin");
			check(plugin.shouldApplyMixin("net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher",
				"io.github.bingkkni.noloadingscreen.compat.mixin.RetainedBlockEntityVisibilityMixin"),
				"CompatibilityMixinPlugin did not activate RetainedBlockEntityVisibilityMixin");
			check(hasNlsMember(EntityRenderDispatcher.class),
				"RetainedEntityVisibilityMixin did not transform EntityRenderDispatcher in SRG");
			check(hasNlsMember(BlockEntityRenderDispatcher.class),
				"RetainedBlockEntityVisibilityMixin did not transform BlockEntityRenderDispatcher in SRG");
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
			"WaveyCapes CapeHolder#getSimulation/setSimulation MethodHandle failed to bind on SRG LocalPlayer");
		NoLoadingScreen.LOGGER.info("[NLS-PROD-COMPAT] Bound WaveyCapes CapeHolder: {}",
			((Class<?>) holderField.get(null)).getName());
	}

	// =========================================================================
	// MANDATORY SCENARIO MODE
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
	private static final String MANDATORY_WORLD = "nls_mandatory_world";
	private static BlockPos anvilPos;
	private static BlockPos grassPos;
	private static BlockPos flowerPos;
	private static final AtomicBoolean markersPlaced = new AtomicBoolean();
	private static long standardReopenMs;
	private static long immersiveReopenMs;
	private static String immersiveReopenStages;

	private static Channel hookedImmersiveChannel;
	private static boolean injectedTestPacketsDuringImmersive;
	private static final AtomicInteger leakedPrematureMovePackets = new AtomicInteger();
	private static final AtomicInteger allowedControlPacketsDuringImmersive = new AtomicInteger();

	private static EventLoopGroup mpBossGroup;
	private static EventLoopGroup mpWorkerGroup;
	private static Channel mpBindChannel;
	private static int mpPort;
	private static volatile Channel mpActiveClientChannel;
	private static volatile boolean mpStallInLogin;
	private static ClientboundLoginPacket mpOverworldJoinPkt;
	private static ClientboundLoginPacket mpSubserverJoinPkt;
	private static ClientboundRespawnPacket mpNetherRespawnPkt;
	private static ClientboundUpdateTagsPacket mpTagsPkt;
	private static ClientboundSetChunkCacheCenterPacket mpCenterPkt;
	private static ClientboundPlayerPositionPacket mpPosPkt;
	private static final List<ClientboundLevelChunkWithLightPacket> mpOverworldChunks = new ArrayList<>();
	private static final List<ClientboundLevelChunkWithLightPacket> mpNetherChunks = new ArrayList<>();
	private static ClientLevel mpFirstRemoteLevel;

	private static void hookImmersiveOutboundGate(final Minecraft mc) {
		if (mc.getConnection() == null) return;
		Connection conn = mc.getConnection().getConnection();
		if (conn == null || conn.channel() == null) return;
		Channel ch = conn.channel();
		if (ch != hookedImmersiveChannel) {
			hookedImmersiveChannel = ch;
			if (ch.pipeline().get("nls_probe_out") == null) {
				ch.pipeline().addFirst("nls_probe_out", new ChannelOutboundHandlerAdapter() {
					@Override
					public void write(final ChannelHandlerContext ctx, final Object msg, final ChannelPromise promise) throws Exception {
						if (ImmersiveLoading.active()) {
							if (msg instanceof ServerboundMovePlayerPacket.Pos
								|| msg instanceof ServerboundMovePlayerPacket.Rot
								|| msg instanceof ServerboundMovePlayerPacket.StatusOnly) {
								leakedPrematureMovePackets.incrementAndGet();
							} else if (msg instanceof ServerboundKeepAlivePacket) {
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
			mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(mc.player.getX(), mc.player.getY(), mc.player.getZ(), false));
			mc.getConnection().send(new ServerboundKeepAlivePacket(17012L));
		}
	}

	private static void stepMandatory(final Minecraft mc) throws Exception {
		switch (mandatoryStep) {
			case BOOT_MODLIST_CONFIG -> {
				if (mc.getOverlay() != null || !(mc.screen instanceof TitleScreen)) return;
				phaseFrames++;
				if (phaseFrames < 5) return;
				verifyProductionSrgAndJava17();
				verifyExpectedModsAndCompatHooks();
				verifyScenarioPrecedenceAndMigration();
				switchLanguageSync(mc, "zh_cn");
				mc.setScreen(new ModListScreen(mc.screen));
				mandatoryStep = MandatoryStep.VERIFY_MODLIST_RENDER;
				phaseFrames = 0;
			}
			case VERIFY_MODLIST_RENDER -> {
				check(mc.screen instanceof ModListScreen, "Expected ModListScreen");
				phaseFrames++;
				if (phaseFrames < 4) return;
				Optional<? extends ModContainer> container = ModList.get().getModContainerById(NoLoadingScreen.MOD_ID);
				check(container.isPresent(), "ModList missing noloadingscreen ModContainer");
				Optional<BiFunction<Minecraft, Screen, Screen>> factory = resolveConfigFactory(container.get());
				check(factory.isPresent(), "Forge Mods list Config button factory missing for noloadingscreen");
				Screen configScreen = factory.get().apply(mc, new TitleScreen());
				check(configScreen instanceof NoLoadingScreenOptionsScreen,
					"Config button factory did not return NoLoadingScreenOptionsScreen");
				mc.setScreen(configScreen);
				mandatoryStep = MandatoryStep.VERIFY_CONFIG_FROM_MODLIST_ZH;
				phaseFrames = 0;
			}
			case VERIFY_CONFIG_FROM_MODLIST_ZH -> {
				check(mc.screen instanceof NoLoadingScreenOptionsScreen, "Expected ZH NoLoadingScreenOptionsScreen");
				phaseFrames++;
				if (phaseFrames < 4) return;
				verifyOptionsRows(mc, (NoLoadingScreenOptionsScreen) mc.screen, "NoLoadingScreen 设置");
				((NoLoadingScreenOptionsScreen) mc.screen).onClose();
				switchLanguageSync(mc, "en_us");
				mc.setScreen(new NoLoadingScreenOptionsScreen(new TitleScreen()));
				mandatoryStep = MandatoryStep.VERIFY_OPTIONS_EN;
				phaseFrames = 0;
			}
			case VERIFY_OPTIONS_EN -> {
				check(mc.screen instanceof NoLoadingScreenOptionsScreen, "Expected EN NoLoadingScreenOptionsScreen");
				phaseFrames++;
				if (phaseFrames < 4) return;
				verifyOptionsRows(mc, (NoLoadingScreenOptionsScreen) mc.screen, "NoLoadingScreen Settings");
				((NoLoadingScreenOptionsScreen) mc.screen).onClose();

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
			}
			case SP_CREATE_LOADWORLD_OFF -> {
				check(!PlaceholderWorld.active(), "PlaceholderWorld must NOT activate when loadWorld=false");
				check(!ImmersiveLoading.active(), "ImmersiveLoading must NOT activate when loadWorld=false");
				if (mc.level != null && mc.player != null && ClientReadiness.loaded(mc.player)) {
					check(sawVanillaLoadScreen, "Expected vanilla LevelLoadingScreen when loadWorld=false");
					check(maxImmersiveOrder == 0, "Immersive stages must remain 0 when loadWorld=false");
					mandatoryStep = MandatoryStep.SP_IN_WORLD_DIM_ON_TO_NETHER;
					phaseFrames = 0;
				}
			}
			case SP_IN_WORLD_DIM_ON_TO_NETHER -> {
				phaseFrames++;
				if (phaseFrames < 15) return;
				NoLoadingScreenConfig.get().loadNewDimension = true;
				resetLoadTrackers();
				IntegratedServer server = mc.getSingleplayerServer();
				UUID uuid = mc.player.getUUID();
				server.execute(() -> {
					ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
					ServerLevel nether = server.getLevel(Level.NETHER);
					sp.teleportTo(nether, 8.5, 70.0, 8.5, 0.0F, 0.0F);
				});
				mandatoryStep = MandatoryStep.SP_WAIT_NETHER_DIM_ON;
				phaseFrames = 0;
			}
			case SP_WAIT_NETHER_DIM_ON -> {
				check(!(mc.screen instanceof ReceivingLevelScreen),
					"ReceivingLevelScreen leaked when loadNewDimension=true");
				if (mc.level != null && mc.level.dimension() == Level.NETHER && !PlaceholderWorld.active()) {
					phaseFrames++;
					if (phaseFrames >= 10) {
						mandatoryStep = MandatoryStep.SP_DIM_OFF_TO_END;
						phaseFrames = 0;
					}
				}
			}
			case SP_DIM_OFF_TO_END -> {
				NoLoadingScreenConfig.get().loadNewDimension = false;
				resetLoadTrackers();
				IntegratedServer server = mc.getSingleplayerServer();
				UUID uuid = mc.player.getUUID();
				server.execute(() -> {
					ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
					ServerLevel theEnd = server.getLevel(Level.END);
					sp.teleportTo(theEnd, 8.5, 70.0, 8.5, 0.0F, 0.0F);
				});
				mandatoryStep = MandatoryStep.SP_WAIT_END_DIM_OFF;
				phaseFrames = 0;
			}
			case SP_WAIT_END_DIM_OFF -> {
				check(!PlaceholderWorld.active(), "PlaceholderWorld must NOT activate when loadNewDimension=false");
				if (mc.level != null && mc.level.dimension() == Level.END && mc.screen == null) {
					phaseFrames++;
					if (phaseFrames >= 10) {
						NoLoadingScreenConfig.get().loadNewDimension = true;
						mandatoryStep = MandatoryStep.SP_BACK_TO_OVERWORLD_AND_MARKERS;
						phaseFrames = 0;
					}
				}
			}
			case SP_BACK_TO_OVERWORLD_AND_MARKERS -> {
				markersPlaced.set(false);
				IntegratedServer server = mc.getSingleplayerServer();
				UUID uuid = mc.player.getUUID();
				server.execute(() -> {
					ServerPlayer sp = server.getPlayerList().getPlayer(uuid);
					ServerLevel ow = server.getLevel(Level.OVERWORLD);
					ServerLevel nether = server.getLevel(Level.NETHER);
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
					ArmorStand stand = new ArmorStand(ow, base.getX() + 2.5, base.getY(), base.getZ() + 2.5);
					stand.setNoGravity(true);
					stand.setCustomName(literal("NlsImmersiveMarker"));
					ow.addFreshEntity(stand);
					sp.setHealth(13.0F);

					snapshotMultiplayerPackets(server, ow, nether);
					markersPlaced.set(true);
				});
				mandatoryStep = MandatoryStep.SP_WAIT_MARKERS_SYNC;
				phaseFrames = 0;
			}
			case SP_WAIT_MARKERS_SYNC -> {
				if (!markersPlaced.get() || mc.level == null || mc.level.dimension() != Level.OVERWORLD
					|| mc.player == null || mc.player.getHealth() != 13.0F || PlaceholderWorld.active()) {
					return;
				}
				NoLoadingScreenConfig.get().saveWorld = false;
				sawSavingWorldView = false;
				mc.level.disconnect();
				mc.clearLevel(new GenericDirtMessageScreen(translatable("menu.savingLevel")));
				check(!sawSavingWorldView, "SavingWorldView must NOT activate when saveWorld=false");
				mc.setScreen(new TitleScreen());
				mandatoryStep = MandatoryStep.SP_AFTER_SAVE_OFF_REOPEN_STANDARD;
				phaseFrames = 0;
			}
			case SP_AFTER_SAVE_OFF_REOPEN_STANDARD -> {
				if (mc.level != null || !(mc.screen instanceof TitleScreen)) return;
				NoLoadingScreenConfig cfg = NoLoadingScreenConfig.get();
				cfg.loadWorld = true;
				cfg.immersiveMode = false;
				cfg.saveWorld = true;
				resetLoadTrackers();
				mandatoryStep = MandatoryStep.SP_WAIT_STANDARD_REOPEN;
				reopenWorld(mc, MANDATORY_WORLD);
			}
			case SP_WAIT_STANDARD_REOPEN -> {
				check(!sawVanillaLoadScreen, "Vanilla loading screen leaked during standard loadWorld=true reopen");
				if (mc.level != null && mc.player != null && !PlaceholderWorld.active() && ClientReadiness.loaded(mc.player)) {
					if (standardReopenMs == 0L) {
						standardReopenMs = System.currentTimeMillis() - loadStartWallMs;
					}
					check(sawPlaceholder, "PlaceholderWorld did not activate on standard reopen");
					phaseFrames++;
					if (phaseFrames >= 15) {
						sawSavingWorldView = false;
						mc.level.disconnect();
						mc.clearLevel(new GenericDirtMessageScreen(translatable("menu.savingLevel")));
						check(sawSavingWorldView, "SavingWorldView must activate when saveWorld=true");
						mc.setScreen(new TitleScreen());
						mandatoryStep = MandatoryStep.SP_AFTER_SAVE_ON_REOPEN_IMMERSIVE;
						phaseFrames = 0;
					}
				}
			}
			case SP_AFTER_SAVE_ON_REOPEN_IMMERSIVE -> {
				if (mc.level != null || !(mc.screen instanceof TitleScreen)) return;
				NoLoadingScreenConfig.get().loadWorld = true;
				NoLoadingScreenConfig.get().immersiveMode = true;
				resetLoadTrackers();
				hookedImmersiveChannel = null;
				injectedTestPacketsDuringImmersive = false;
				leakedPrematureMovePackets.set(0);
				allowedControlPacketsDuringImmersive.set(0);
				mandatoryStep = MandatoryStep.SP_WAIT_IMMERSIVE_REOPEN;
				reopenWorld(mc, MANDATORY_WORLD);
			}
			case SP_WAIT_IMMERSIVE_REOPEN -> {
				check(!sawVanillaLoadScreen, "Vanilla loading screen leaked during immersive reopen");
				if (mc.level != null && mc.player != null && !PlaceholderWorld.active()
					&& !ImmersiveLoading.active() && ClientReadiness.loaded(mc.player) && mc.player.tickCount >= 20) {
					immersiveReopenMs = System.currentTimeMillis() - loadStartWallMs;
					check(maxImmersiveOrder == ImmersiveStage.STAGE_7_DECORATIONS_AND_ENTITIES.order(),
						"Immersive reopen missed Stage 7; seen=" + seenStages);
					immersiveReopenStages = seenStages.toString();
					check(seenStages.size() == 7, "Immersive reopen skipped stages: " + seenStages);
					verifyInWorldWaveyCapes(mc);
					check(injectedTestPacketsDuringImmersive, "Immersive outbound packet probe did not fire");
					check(leakedPrematureMovePackets.get() == 0,
						"Premature ServerboundMovePlayerPacket leaked over wire before Stage 7: " + leakedPrematureMovePackets.get());
					check(allowedControlPacketsDuringImmersive.get() >= 1,
						"Control ServerboundKeepAlivePacket was wrongly blocked during immersive loading");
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
					mc.clearLevel(new GenericDirtMessageScreen(translatable("menu.savingLevel")));
					mc.setScreen(new TitleScreen());
					mandatoryStep = MandatoryStep.MP_START_SERVER_AND_JOIN_OFF;
					phaseFrames = 0;
				}
			}

			// ----------------- MULTIPLAYER REAL TCP SCENARIOS -----------------
			case MP_START_SERVER_AND_JOIN_OFF -> {
				if (mc.level != null || mc.getSingleplayerServer() != null || !(mc.screen instanceof TitleScreen)) return;
				startEmbeddedMpServer();
				NoLoadingScreenConfig cfg = NoLoadingScreenConfig.get();
				cfg.enabled = true;
				cfg.joinServer = false;
				cfg.loadNewWorld = false;
				mpStallInLogin = false;
				mpActiveClientChannel = null;
				resetLoadTrackers();
				connectToMpServer(mc);
				mandatoryStep = MandatoryStep.MP_JOIN_OFF_STALL_CHECK;
				phaseFrames = 0;
			}
			case MP_JOIN_OFF_STALL_CHECK -> {
				check(!PlaceholderWorld.active(), "PlaceholderWorld must NOT activate when joinServer=false");
				if (mpActiveClientChannel == null) return;
				if (phaseFrames == 0) {
					sendMpPacket(mpOverworldJoinPkt);
					sendMpPacket(mpTagsPkt);
				}
				phaseFrames++;
				if (phaseFrames < 8) return;
				check(sawVanillaLoadScreen || mc.screen instanceof ConnectScreen || mc.screen instanceof ReceivingLevelScreen,
					"Vanilla ConnectScreen/ReceivingLevelScreen must remain visible when joinServer=false");
				sendMpWorldData(mpOverworldChunks);
				mandatoryStep = MandatoryStep.MP_JOIN_OFF_WAIT_IN_WORLD;
				phaseFrames = 0;
			}
			case MP_JOIN_OFF_WAIT_IN_WORLD -> {
				if (mc.level != null && mc.player != null && !(mc.screen instanceof ReceivingLevelScreen)
					&& !(mc.screen instanceof ConnectScreen)) {
					check(!mc.isLocalServer() && mc.getSingleplayerServer() == null, "Must be remote TCP multiplayer");
					phaseFrames++;
					if (phaseFrames >= 8) {
						mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_OFF_RESPAWN;
						phaseFrames = 0;
					}
				}
			}
			case MP_LOAD_NEW_WORLD_OFF_RESPAWN -> {
				NoLoadingScreenConfig.get().loadNewWorld = false;
				resetLoadTrackers();
				sendMpPacket(mpNetherRespawnPkt);
				mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_OFF_STALL_CHECK;
				phaseFrames = 0;
			}
			case MP_LOAD_NEW_WORLD_OFF_STALL_CHECK -> {
				check(!PlaceholderWorld.active(), "PlaceholderWorld must NOT activate when loadNewWorld=false");
				phaseFrames++;
				if (phaseFrames < 8) return;
				check(mc.screen instanceof ReceivingLevelScreen || sawVanillaLoadScreen,
					"Expected vanilla ReceivingLevelScreen when loadNewWorld=false");
				sendMpWorldData(mpNetherChunks);
				mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_OFF_WAIT_NETHER;
				phaseFrames = 0;
			}
			case MP_LOAD_NEW_WORLD_OFF_WAIT_NETHER -> {
				if (mc.level != null && mc.level.dimension() == Level.NETHER && mc.screen == null) {
					phaseFrames++;
					if (phaseFrames >= 8) {
						mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_ON_SUBSERVER;
						phaseFrames = 0;
					}
				}
			}
			case MP_LOAD_NEW_WORLD_ON_SUBSERVER -> {
				NoLoadingScreenConfig.get().loadNewWorld = true;
				resetLoadTrackers();
				sendMpPacket(mpSubserverJoinPkt);
				sendMpPacket(mpTagsPkt);
				mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_ON_SUBSERVER_STALL;
				phaseFrames = 0;
			}
			case MP_LOAD_NEW_WORLD_ON_SUBSERVER_STALL -> {
				phaseFrames++;
				if (phaseFrames < 8) return;
				check(!(mc.screen instanceof ReceivingLevelScreen),
					"ReceivingLevelScreen must be suppressed during subserver switch when loadNewWorld=true");
				check(PlaceholderWorld.active() || NoLoadingScreen.scenario() == LoadingScenario.MULTIPLAYER_LOAD_NEW_WORLD,
					"Expected retained world / MULTIPLAYER_LOAD_NEW_WORLD during subserver transfer");
				sendMpWorldData(mpOverworldChunks);
				mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_ON_SUBSERVER_WAIT;
				phaseFrames = 0;
			}
			case MP_LOAD_NEW_WORLD_ON_SUBSERVER_WAIT -> {
				if (mc.level != null && mc.level.dimension() == Level.OVERWORLD
					&& !PlaceholderWorld.active() && mc.screen == null) {
					phaseFrames++;
					if (phaseFrames >= 8) {
						mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_ON_DIM_AND_KICK;
						phaseFrames = 0;
					}
				}
			}
			case MP_LOAD_NEW_WORLD_ON_DIM_AND_KICK -> {
				if (phaseFrames == 0) {
					NoLoadingScreenConfig.get().loadNewWorld = true;
					resetLoadTrackers();
					sendMpPacket(mpNetherRespawnPkt);
				}
				phaseFrames++;
				if (phaseFrames < 8) return;
				check(!(mc.screen instanceof ReceivingLevelScreen),
					"ReceivingLevelScreen leaked during MP dimension switch with loadNewWorld=true");
				sendMpPacket(new ClientboundDisconnectPacket(literal("Kicked mid-transfer")));
				mandatoryStep = MandatoryStep.MP_LOAD_NEW_WORLD_ON_KICK_ASSERT;
				phaseFrames = 0;
			}
			case MP_LOAD_NEW_WORLD_ON_KICK_ASSERT -> {
				if (mc.screen instanceof DisconnectedScreen) {
					check(!PlaceholderWorld.active(), "PlaceholderWorld leaked after mid-transfer kick");
					check(mc.level == null, "ClientLevel leaked after mid-transfer kick");
					mc.setScreen(new TitleScreen());
					mandatoryStep = MandatoryStep.MP_JOIN_ON_START;
					phaseFrames = 0;
				}
			}
			case MP_JOIN_ON_START -> {
				if (!(mc.screen instanceof TitleScreen)) return;
				NoLoadingScreenConfig.get().joinServer = true;
				NoLoadingScreenConfig.get().loadNewWorld = true;
				mpStallInLogin = true;
				mpActiveClientChannel = null;
				resetLoadTrackers();
				connectToMpServer(mc);
				mandatoryStep = MandatoryStep.MP_JOIN_ON_LOGIN_STALL_CHECK;
				phaseFrames = 0;
			}
			case MP_JOIN_ON_LOGIN_STALL_CHECK -> {
				if (mpActiveClientChannel == null) return;
				phaseFrames++;
				if (phaseFrames < 8) return;
				check(PlaceholderWorld.active(), "PlaceholderWorld must activate during initial server join when joinServer=true");
				check(mc.screen == null, "ConnectScreen must be hidden while joinServer=true placeholder is active");
				check(NoLoadingScreen.scenario() == LoadingScenario.MULTIPLAYER_JOIN_SERVER,
					"Expected MULTIPLAYER_JOIN_SERVER scenario");
				completeMpLoginAndSendWorld();
				mandatoryStep = MandatoryStep.MP_JOIN_ON_WAIT_IN_WORLD;
				phaseFrames = 0;
			}
			case MP_JOIN_ON_WAIT_IN_WORLD -> {
				check(!(mc.screen instanceof ConnectScreen) && !(mc.screen instanceof ReceivingLevelScreen),
					"Loading screen leaked during joinServer=true initial connection");
				if (mc.level != null && mc.player != null && !PlaceholderWorld.active() && mc.screen == null) {
					phaseFrames++;
					if (phaseFrames >= 8) {
						mpFirstRemoteLevel = mc.level;
						sendMpPacket(new ClientboundDisconnectPacket(literal("Kicked in-world")));
						mandatoryStep = MandatoryStep.MP_IN_WORLD_KICK_ASSERT;
						phaseFrames = 0;
					}
				}
			}
			case MP_IN_WORLD_KICK_ASSERT -> {
				if (mc.screen instanceof DisconnectedScreen) {
					check(!PlaceholderWorld.active() && mc.level == null, "World not cleaned up after in-world kick");
					mandatoryStep = MandatoryStep.MP_RECONNECT_START;
					phaseFrames = 0;
				}
			}
			case MP_RECONNECT_START -> {
				mpStallInLogin = false;
				mpActiveClientChannel = null;
				resetLoadTrackers();
				connectToMpServer(mc);
				mandatoryStep = MandatoryStep.MP_RECONNECT_WAIT_IN_WORLD;
				phaseFrames = 0;
			}
			case MP_RECONNECT_WAIT_IN_WORLD -> {
				if (mpActiveClientChannel != null && phaseFrames == 0) {
					phaseFrames = 1;
					sendMpPacket(mpOverworldJoinPkt);
					sendMpPacket(mpTagsPkt);
					sendMpWorldData(mpOverworldChunks);
				}
				if (mc.level != null && mc.player != null && !PlaceholderWorld.active() && mc.screen == null) {
					check(mc.level != mpFirstRemoteLevel, "Reconnect reused stale invalidated ClientLevel!");
					mpFirstRemoteLevel = null;
					mc.level.disconnect();
					mc.clearLevel();
					mc.setScreen(new TitleScreen());
					mandatoryStep = MandatoryStep.MP_CANCEL_START;
					phaseFrames = 0;
				}
			}
			case MP_CANCEL_START -> {
				if (mc.level != null || !(mc.screen instanceof TitleScreen)) return;
				NoLoadingScreenConfig.get().joinServer = true;
				mpStallInLogin = true;
				mpActiveClientChannel = null;
				resetLoadTrackers();
				connectToMpServer(mc);
				mandatoryStep = MandatoryStep.MP_CANCEL_STALL_AND_ABORT;
				phaseFrames = 0;
			}
			case MP_CANCEL_STALL_AND_ABORT -> {
				if (mpActiveClientChannel == null) return;
				phaseFrames++;
				if (phaseFrames < 8) return;
				check(PlaceholderWorld.active() && mc.screen == null, "Expected active joinServer placeholder before cancel");
				check(NoLoadingScreen.openLoadingPauseScreen() && mc.screen instanceof LoadingPauseScreen,
					"openLoadingPauseScreen did not mount LoadingPauseScreen during suppressed connect");
				Method cancelMethod = NoLoadingScreen.class.getDeclaredMethod("cancelSuppressedConnect");
				cancelMethod.setAccessible(true);
				cancelMethod.invoke(null);
				check(!PlaceholderWorld.active() && mc.level == null && mc.screen instanceof TitleScreen,
					"Cancelling suppressed connect did not cleanly restore TitleScreen");

				stopEmbeddedMpServer();
				finished = true;
				mandatoryStep = MandatoryStep.DONE;
				String summary = "[NLS-PROD-MANDATORY-PASS] target=" + TARGET_ID
					+ " java=" + System.getProperty("java.version")
					+ " naming=" + FMLLoader.getNaming()
					+ " standardReopenMs=" + standardReopenMs
					+ " immersiveReopenMs=" + immersiveReopenMs
					+ " leakedMovePkts=" + leakedPrematureMovePackets.get()
					+ " allowedControlPkts=" + allowedControlPacketsDuringImmersive.get()
					+ " stages=" + immersiveReopenStages;
				NoLoadingScreen.LOGGER.info(summary);
				System.out.println(summary);
				mc.stop();
			}
			default -> {}
		}
	}

	private static void verifyOptionsRows(
		final Minecraft mc, final NoLoadingScreenOptionsScreen screen, final String expectedTitle
	) throws Exception {
		if (expectedTitle != null) {
			check(expectedTitle.equals(screen.getTitle().getString()),
				"Options title mismatch: expected '" + expectedTitle + "', got '" + screen.getTitle().getString() + "'");
		}
		Field listField = NoLoadingScreenOptionsScreen.class.getDeclaredField("list");
		listField.setAccessible(true);
		ContainerObjectSelectionList<?> list = (ContainerObjectSelectionList<?>) listField.get(screen);
		check(list != null && list.children().size() == 7, "Expected 7 rows in CategoryOptionsList");
		int[] expectedChildCounts = new int[]{0, 2, 0, 2, 2, 0, 2};
		int expectedLeftX = screen.width / 2 - 155;
		int expectedRightX = expectedLeftX + 160;
		for (int i = 0; i < 7; i++) {
			ContainerObjectSelectionList.Entry<?> row = list.children().get(i);
			List<? extends GuiEventListener> kids = row.children();
			check(kids.size() == expectedChildCounts[i],
				"Row " + i + " expected " + expectedChildCounts[i] + " widgets, got " + kids.size());
			if (kids.size() == 2) {
				AbstractWidget left = (AbstractWidget) kids.get(0);
				AbstractWidget right = (AbstractWidget) kids.get(1);
				int lx = __WIDGET_X_LEFT__;
				int rx = __WIDGET_X_RIGHT__;
				check(lx == expectedLeftX && rx == expectedRightX,
					"Two-column symmetry mismatch on row " + i + ": left=" + lx + " right=" + rx);
				String lt = left.getMessage().getString();
				String rt = right.getMessage().getString();
				check(!lt.matches("^\\d+\\..*") && !rt.matches("^\\d+\\..*"), "Option label must not show numbering");
			}
		}
		List<FormattedCharSequence> lines = mc.font.split(translatable("noloadingscreen.option.immersiveMode.tooltip"), 170);
		String rawTooltip = translatable("noloadingscreen.option.immersiveMode.tooltip").getString();
		check(rawTooltip.split("\n", -1).length == 2 && lines.size() >= 2,
			"Expected real 2-line immersiveMode tooltip");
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

		Path tmp = Files.createTempFile("nls-mig-", ".json");
		try {
			Files.writeString(tmp,
				"{\"enabled\":true,\"loadingOverlay\":true,\"retainWorldOnKick\":true,\"multiplayerWaitSeconds\":30}",
				StandardCharsets.UTF_8);
			NoLoadingScreenConfig mig = NoLoadingScreenConfig.loadFrom(tmp);
			check(mig.enabled && mig.loadingOverlay && mig.loadWorld && !mig.immersiveMode
				&& mig.loadNewDimension && mig.saveWorld && !mig.joinServer && mig.loadNewWorld,
				"Legacy migration failed");
			mig.saveTo(tmp);
			String out = Files.readString(tmp, StandardCharsets.UTF_8);
			check(!out.contains("retainWorldOnKick") && !out.contains("multiplayerWaitSeconds"),
				"Obsolete fields not stripped");
		} finally {
			Files.deleteIfExists(tmp);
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
					ch.attr(Connection.ATTRIBUTE_PROTOCOL).set(ConnectionProtocol.HANDSHAKING);
					ch.pipeline()
						.addLast("splitter", new Varint21FrameDecoder())
						.addLast("decoder", new PacketDecoder(PacketFlow.SERVERBOUND))
						.addLast("prepender", new Varint21LengthFieldPrepender())
						.addLast("encoder", new PacketEncoder(PacketFlow.CLIENTBOUND))
						.addLast("handler", new SimpleChannelInboundHandler<Packet<?>>() {
							@Override
							protected void channelRead0(final ChannelHandlerContext ctx, final Packet<?> pkt) {
								if (pkt instanceof ClientIntentionPacket) {
									ctx.channel().attr(Connection.ATTRIBUTE_PROTOCOL).set(ConnectionProtocol.LOGIN);
								} else if (pkt instanceof ServerboundHelloPacket) {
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
		ch.eventLoop().execute(() -> {
			GameProfile profile = new GameProfile(
				UUID.nameUUIDFromBytes("NlsMpTest".getBytes(StandardCharsets.UTF_8)), "NlsMpTest"
			);
			ch.writeAndFlush(new ClientboundGameProfilePacket(profile)).addListener((ChannelFutureListener) future ->
				ch.attr(Connection.ATTRIBUTE_PROTOCOL).set(ConnectionProtocol.PLAY)
			);
		});
	}

	private static void completeMpLoginAndSendWorld() {
		Channel ch = mpActiveClientChannel;
		check(ch != null, "No active MP channel");
		ch.eventLoop().execute(() -> {
			GameProfile profile = new GameProfile(
				UUID.nameUUIDFromBytes("NlsMpTest".getBytes(StandardCharsets.UTF_8)), "NlsMpTest"
			);
			ch.writeAndFlush(new ClientboundGameProfilePacket(profile)).addListener((ChannelFutureListener) future -> {
				ch.attr(Connection.ATTRIBUTE_PROTOCOL).set(ConnectionProtocol.PLAY);
				ch.writeAndFlush(mpOverworldJoinPkt);
				ch.writeAndFlush(mpTagsPkt);
				ch.writeAndFlush(mpCenterPkt);
				for (ClientboundLevelChunkWithLightPacket chunkPkt : mpOverworldChunks) {
					ch.writeAndFlush(chunkPkt);
				}
				ch.writeAndFlush(mpPosPkt);
			});
		});
	}

	private static void sendMpPacket(final Packet<?> pkt) {
		Channel ch = mpActiveClientChannel;
		check(ch != null && ch.isActive(), "MP channel inactive");
		ch.eventLoop().execute(() -> ch.writeAndFlush(pkt));
	}

	private static void sendMpWorldData(final List<ClientboundLevelChunkWithLightPacket> chunks) {
		sendMpPacket(mpCenterPkt);
		sendMpPacket(new ClientboundSetDefaultSpawnPositionPacket(new BlockPos(8, 80, 8), 0.0F));
		for (ClientboundLevelChunkWithLightPacket c : chunks) {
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

__VERSION_SPECIFIC_HELPERS__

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
'''

HELPERS_1182 = r'''
	private static Component literal(final String s) {
		return new net.minecraft.network.chat.TextComponent(s);
	}

	private static Component translatable(final String k) {
		return new net.minecraft.network.chat.TranslatableComponent(k);
	}

	private static Optional<BiFunction<Minecraft, Screen, Screen>> resolveConfigFactory(final ModContainer container) {
		return net.minecraftforge.client.ConfigGuiHandler.getGuiFactoryFor(container.getModInfo());
	}

	private static void switchLanguageSync(final Minecraft mc, final String code) {
		LanguageManager lm = mc.getLanguageManager();
		net.minecraft.client.resources.language.LanguageInfo en = lm.getLanguage("en_us");
		if (en == null) {
			en = new net.minecraft.client.resources.language.LanguageInfo("en_us", "US", "English", false);
		}
		List<net.minecraft.client.resources.language.LanguageInfo> stack = new ArrayList<>();
		stack.add(en);
		if (!"en_us".equals(code)) {
			net.minecraft.client.resources.language.LanguageInfo target = lm.getLanguage(code);
			if (target == null) {
				target = new net.minecraft.client.resources.language.LanguageInfo(code, "CN", code, false);
			}
			stack.add(target);
		}
		net.minecraft.locale.Language.inject(
			net.minecraft.client.resources.language.ClientLanguage.loadFrom(mc.getResourceManager(), stack)
		);
	}

	private static void startCreateWorld(final Minecraft mc, final String folder, final long seed) {
		RegistryAccess.Frozen regs = RegistryAccess.BUILTIN.get();
		LevelSettings ls = new LevelSettings(
			folder, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
			new GameRules(), net.minecraft.world.level.DataPackConfig.DEFAULT
		);
		net.minecraft.world.level.levelgen.WorldGenSettings gen =
			net.minecraft.client.gui.screens.worldselection.WorldPreset.NORMAL.create(regs, seed, false, false);
		mc.createLevel(folder, ls, regs, gen);
	}

	private static void reopenWorld(final Minecraft mc, final String folder) {
		mc.loadLevel(folder);
	}

	private static void connectToMpServer(final Minecraft mc) {
		ServerData sd = new ServerData("NlsMp", "127.0.0.1:" + mpPort, false);
		ConnectScreen.startConnecting(new TitleScreen(), mc, new ServerAddress("127.0.0.1", mpPort), sd);
	}

	private static void snapshotMultiplayerPackets(
		final IntegratedServer server, final ServerLevel ow, final ServerLevel nether
	) {
		RegistryAccess.Frozen regs = server.registryAccess();
		Set<ResourceKey<Level>> levels = new HashSet<>(Arrays.asList(Level.OVERWORLD, Level.NETHER, Level.END));
		mpOverworldJoinPkt = new ClientboundLoginPacket(
			101, false, GameType.CREATIVE, GameType.CREATIVE, levels, regs,
			ow.dimensionTypeRegistration(), Level.OVERWORLD, 101L, 20, 4, 4, false, true, false, false
		);
		mpSubserverJoinPkt = new ClientboundLoginPacket(
			202, false, GameType.CREATIVE, GameType.CREATIVE, levels, regs,
			ow.dimensionTypeRegistration(), Level.OVERWORLD, 202L, 20, 4, 4, false, true, false, false
		);
		mpNetherRespawnPkt = new ClientboundRespawnPacket(
			nether.dimensionTypeRegistration(), Level.NETHER, 101L,
			GameType.CREATIVE, GameType.CREATIVE, false, false, false
		);
		mpTagsPkt = new ClientboundUpdateTagsPacket(TagNetworkSerialization.serializeTagsToNetwork(regs));
		mpCenterPkt = new ClientboundSetChunkCacheCenterPacket(0, 0);
		mpPosPkt = new ClientboundPlayerPositionPacket(
			8.5, 80.0, 8.5, 0.0F, 0.0F, Collections.emptySet(), 1, false
		);
		mpOverworldChunks.clear();
		mpNetherChunks.clear();
		for (int cx = -1; cx <= 1; cx++) {
			for (int cz = -1; cz <= 1; cz++) {
				LevelChunk owc = ow.getChunk(cx, cz);
				mpOverworldChunks.add(new ClientboundLevelChunkWithLightPacket(owc, ow.getLightEngine(), null, null, true));
				LevelChunk nec = nether.getChunk(cx, cz);
				mpNetherChunks.add(new ClientboundLevelChunkWithLightPacket(nec, nether.getLightEngine(), null, null, true));
			}
		}
	}
'''

HELPERS_1192 = r'''
	private static Component literal(final String s) {
		return Component.literal(s);
	}

	private static Component translatable(final String k) {
		return Component.translatable(k);
	}

	private static Optional<BiFunction<Minecraft, Screen, Screen>> resolveConfigFactory(final ModContainer container) {
		return net.minecraftforge.client.ConfigScreenHandler.getScreenFactoryFor(container.getModInfo());
	}

	private static void switchLanguageSync(final Minecraft mc, final String code) {
		LanguageManager lm = mc.getLanguageManager();
		net.minecraft.client.resources.language.LanguageInfo en = lm.getLanguage("en_us");
		if (en == null) {
			en = new net.minecraft.client.resources.language.LanguageInfo("en_us", "US", "English", false);
		}
		List<net.minecraft.client.resources.language.LanguageInfo> stack = new ArrayList<>();
		stack.add(en);
		if (!"en_us".equals(code)) {
			net.minecraft.client.resources.language.LanguageInfo target = lm.getLanguage(code);
			if (target == null) {
				target = new net.minecraft.client.resources.language.LanguageInfo(code, "CN", code, false);
			}
			stack.add(target);
		}
		net.minecraft.locale.Language.inject(
			net.minecraft.client.resources.language.ClientLanguage.loadFrom(mc.getResourceManager(), stack)
		);
	}

	private static void startCreateWorld(final Minecraft mc, final String folder, final long seed) {
		RegistryAccess.Frozen regs = RegistryAccess.BUILTIN.get();
		LevelSettings ls = new LevelSettings(
			folder, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
			new GameRules(), net.minecraft.world.level.DataPackConfig.DEFAULT
		);
		net.minecraft.world.level.levelgen.WorldGenSettings gen =
			net.minecraft.world.level.levelgen.presets.WorldPresets.createNormalWorldFromPreset(regs, seed, false, false);
		mc.createWorldOpenFlows().createFreshLevel(folder, ls, regs, gen);
	}

	private static void reopenWorld(final Minecraft mc, final String folder) {
		mc.createWorldOpenFlows().loadLevel(new TitleScreen(), folder);
	}

	private static void connectToMpServer(final Minecraft mc) {
		ServerData sd = new ServerData("NlsMp", "127.0.0.1:" + mpPort, false);
		ConnectScreen.startConnecting(new TitleScreen(), mc, new ServerAddress("127.0.0.1", mpPort), sd);
	}

	private static void snapshotMultiplayerPackets(
		final IntegratedServer server, final ServerLevel ow, final ServerLevel nether
	) {
		RegistryAccess.Frozen regs = server.registryAccess();
		Set<ResourceKey<Level>> levels = new HashSet<>(Arrays.asList(Level.OVERWORLD, Level.NETHER, Level.END));
		mpOverworldJoinPkt = new ClientboundLoginPacket(
			101, false, GameType.CREATIVE, GameType.CREATIVE, levels, regs,
			ow.dimensionTypeId(), Level.OVERWORLD, 101L, 20, 4, 4, false, true, false, false, Optional.empty()
		);
		mpSubserverJoinPkt = new ClientboundLoginPacket(
			202, false, GameType.CREATIVE, GameType.CREATIVE, levels, regs,
			ow.dimensionTypeId(), Level.OVERWORLD, 202L, 20, 4, 4, false, true, false, false, Optional.empty()
		);
		mpNetherRespawnPkt = new ClientboundRespawnPacket(
			nether.dimensionTypeId(), Level.NETHER, 101L,
			GameType.CREATIVE, GameType.CREATIVE, false, false, false, Optional.empty()
		);
		mpTagsPkt = new ClientboundUpdateTagsPacket(TagNetworkSerialization.serializeTagsToNetwork(regs));
		mpCenterPkt = new ClientboundSetChunkCacheCenterPacket(0, 0);
		mpPosPkt = new ClientboundPlayerPositionPacket(
			8.5, 80.0, 8.5, 0.0F, 0.0F, Collections.emptySet(), 1, false
		);
		mpOverworldChunks.clear();
		mpNetherChunks.clear();
		for (int cx = -1; cx <= 1; cx++) {
			for (int cz = -1; cz <= 1; cz++) {
				LevelChunk owc = ow.getChunk(cx, cz);
				mpOverworldChunks.add(new ClientboundLevelChunkWithLightPacket(owc, ow.getLightEngine(), null, null, true));
				LevelChunk nec = nether.getChunk(cx, cz);
				mpNetherChunks.add(new ClientboundLevelChunkWithLightPacket(nec, nether.getLightEngine(), null, null, true));
			}
		}
	}
'''

HELPERS_1201 = r'''
	private static Component literal(final String s) {
		return Component.literal(s);
	}

	private static Component translatable(final String k) {
		return Component.translatable(k);
	}

	private static Optional<BiFunction<Minecraft, Screen, Screen>> resolveConfigFactory(final ModContainer container) {
		return net.minecraftforge.client.ConfigScreenHandler.getScreenFactoryFor(container.getModInfo());
	}

	private static void switchLanguageSync(final Minecraft mc, final String code) {
		LanguageManager lm = mc.getLanguageManager();
		lm.setSelected(code);
		lm.onResourceManagerReload(mc.getResourceManager());
	}

	private static void startCreateWorld(final Minecraft mc, final String folder, final long seed) {
		LevelSettings ls = new LevelSettings(
			folder, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
			new GameRules(), net.minecraft.world.level.WorldDataConfiguration.DEFAULT
		);
		mc.createWorldOpenFlows().createFreshLevel(
			folder,
			ls,
			new net.minecraft.world.level.levelgen.WorldOptions(seed, false, false),
			net.minecraft.world.level.levelgen.presets.WorldPresets::createNormalWorldDimensions
		);
	}

	private static void reopenWorld(final Minecraft mc, final String folder) {
		mc.createWorldOpenFlows().loadLevel(new TitleScreen(), folder);
	}

	private static void connectToMpServer(final Minecraft mc) {
		ServerData sd = new ServerData("NlsMp", "127.0.0.1:" + mpPort, false);
		ConnectScreen.startConnecting(new TitleScreen(), mc, new ServerAddress("127.0.0.1", mpPort), sd, false);
	}

	private static void snapshotMultiplayerPackets(
		final IntegratedServer server, final ServerLevel ow, final ServerLevel nether
	) {
		RegistryAccess.Frozen regs = server.registryAccess();
		Set<ResourceKey<Level>> levels = new HashSet<>(Arrays.asList(Level.OVERWORLD, Level.NETHER, Level.END));
		mpOverworldJoinPkt = new ClientboundLoginPacket(
			101, false, GameType.CREATIVE, GameType.CREATIVE, levels, regs,
			ow.dimensionTypeId(), Level.OVERWORLD, 101L, 20, 4, 4, false, true, false, false, Optional.empty(), 0
		);
		mpSubserverJoinPkt = new ClientboundLoginPacket(
			202, false, GameType.CREATIVE, GameType.CREATIVE, levels, regs,
			ow.dimensionTypeId(), Level.OVERWORLD, 202L, 20, 4, 4, false, true, false, false, Optional.empty(), 0
		);
		mpNetherRespawnPkt = new ClientboundRespawnPacket(
			nether.dimensionTypeId(), Level.NETHER, 101L,
			GameType.CREATIVE, GameType.CREATIVE, false, false, (byte) 0, Optional.empty(), 0
		);
		mpTagsPkt = new ClientboundUpdateTagsPacket(TagNetworkSerialization.serializeTagsToNetwork(server.registries()));
		mpCenterPkt = new ClientboundSetChunkCacheCenterPacket(0, 0);
		mpPosPkt = new ClientboundPlayerPositionPacket(
			8.5, 80.0, 8.5, 0.0F, 0.0F, Collections.emptySet(), 1
		);
		mpOverworldChunks.clear();
		mpNetherChunks.clear();
		for (int cx = -1; cx <= 1; cx++) {
			for (int cz = -1; cz <= 1; cz++) {
				LevelChunk owc = ow.getChunk(cx, cz);
				mpOverworldChunks.add(new ClientboundLevelChunkWithLightPacket(owc, ow.getLightEngine(), null, null));
				LevelChunk nec = nether.getChunk(cx, cz);
				mpNetherChunks.add(new ClientboundLevelChunkWithLightPacket(nec, nether.getLightEngine(), null, null));
			}
		}
	}
'''


def parse_renamer_log(log_path: Path):
    map_file = None
    libs = []
    for line in log_path.read_text(encoding="utf-8").splitlines():
        s = line.strip()
        if s.startswith("Arguments:"):
            s = s[len("Arguments:"):].strip()
        if s.startswith("--map "):
            map_file = Path(s[len("--map "):].strip())
        elif s.startswith("--lib "):
            lib = Path(s[len("--lib "):].strip())
            if lib.is_file():
                libs.append(lib)
    if map_file is None or not map_file.is_file():
        raise FileNotFoundError(f"Could not find --map in {log_path}")
    return map_file, libs


def build_one(target_id: str, class_name: str, java_src_path: Path, loader_major: int, pack_format: int, is_java8: bool):
    print(f"Building SRG probe JAR for {target_id}...")
    work = SCRATCH / "build_probes" / target_id
    if work.exists():
        shutil.rmtree(work)
    classes_dir = work / "classes"
    classes_dir.mkdir(parents=True, exist_ok=True)

    log_sub = "renameDevJar" if is_java8 else "renameJar"
    renamer_log = WORKSPACE / "platforms" / target_id / "build" / "minecraftforge" / "renamer" / log_sub / "log.txt"
    map_file, libs = parse_renamer_log(renamer_log)

    if is_java8:
        nls_dev = WORKSPACE / "platforms" / target_id / "build" / "tmp" / "devJar" / "NoLoadingScreen-1.3-Forge-1.16.5-dev.jar"
        javac = str(Path(os.environ.get("NLS_JDK8", "D:/Program Files/JDK8")) / "bin/javac.exe")
        java_run = str(Path(os.environ.get("NLS_JDK17", "D:/Program Files/JDK17")) / "bin/java.exe")
    else:
        mc_ver = target_id.split("-", 1)[1]
        nls_dev = WORKSPACE / "platforms" / target_id / "build" / "libs" / f"NoLoadingScreen-1.3-Forge-{mc_ver}-dev.jar"
        javac = str(Path(os.environ.get("NLS_JDK17", "D:/Program Files/JDK17")) / "bin/javac.exe")
        java_run = str(Path(os.environ.get("NLS_JDK17", "D:/Program Files/JDK17")) / "bin/java.exe")

    compile_cp = [str(nls_dev)] + [str(p) for p in libs if p.suffix == ".jar"]
    cp_arg_file = work / "javac_cp.txt"
    cp_joined = os.pathsep.join(compile_cp).replace("\\", "/")
    if is_java8:
        cmd = [javac, "-proc:none", "-source", "1.8", "-target", "1.8", "-encoding", "UTF-8", "-cp", os.pathsep.join(compile_cp), "-d", str(classes_dir), str(java_src_path)]
    else:
        cp_arg_file.write_text(f'-cp "{cp_joined}"\n', encoding="utf-8")
        cmd = [javac, "-proc:none", "--release", "17", "-encoding", "UTF-8", f"@{cp_arg_file}", "-d", str(classes_dir), str(java_src_path)]

    res = subprocess.run(cmd, capture_output=True, text=True, encoding="gbk", errors="replace", timeout=120)
    if res.returncode != 0:
        print("JAVAC STDOUT:", res.stdout)
        print("JAVAC STDERR:", res.stderr)
        raise RuntimeError(f"javac failed for {target_id}")

    mods_toml = f'''modLoader="javafml"
loaderVersion="[{loader_major},)"
license="MIT"
[[mods]]
modId="nls_prod_probe"
version="1.0.0"
displayName="NLS Production Probe"
'''
    pack_mcmeta = f'{{"pack":{{"description":"nls_prod_probe","pack_format":{pack_format}}}}}\n'

    dev_jar = work / f"nls-prod-probe-{target_id}-dev.jar"
    with zipfile.ZipFile(dev_jar, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n\r\n")
        z.writestr("META-INF/mods.toml", mods_toml)
        z.writestr("pack.mcmeta", pack_mcmeta)
        for cls_file in classes_dir.rglob("*.class"):
            rel = cls_file.relative_to(classes_dir).as_posix()
            z.write(cls_file, rel)

    out_srg_jar = SCRATCH / f"nls-prod-probe-{target_id}.jar"
    if out_srg_jar.exists():
        out_srg_jar.unlink()

    ren_args = [
        "--input", str(dev_jar),
        "--map", str(map_file),
        "--output", str(out_srg_jar),
        "--lib", str(nls_dev),
    ]
    for lib in libs:
        ren_args.extend(["--lib", str(lib)])

    ren_cfg = work / "renamer_args.txt"
    ren_cfg.write_text("\n".join(ren_args) + "\n", encoding="utf-8")
    ren_res = subprocess.run([java_run, "-jar", str(RENAMER_JAR), "--cfg", str(ren_cfg)], capture_output=True, text=True, encoding="gbk", errors="replace", timeout=120)
    if ren_res.returncode != 0:
        # Fallback direct args if --cfg isn't supported
        ren_res = subprocess.run([java_run, "-jar", str(RENAMER_JAR)] + ren_args, capture_output=True, text=True, encoding="gbk", errors="replace", timeout=120)
        if ren_res.returncode != 0:
            print("RENAMER STDOUT:", ren_res.stdout)
            print("RENAMER STDERR:", ren_res.stderr)
            raise RuntimeError(f"renamer failed for {target_id}")

    print(f"  -> Built SRG probe: {out_srg_jar} ({out_srg_jar.stat().st_size} bytes)")


def main():
    # 1.16.5 (Java 8)
    build_one("forge-1.16.5", "Probe1165", Path(__file__).with_name("Probe1165.java"), 36, 6, True)

    # 1.18.2, 1.19.2, 1.20.1 (Java 17)
    specs = [
        ("forge-1.18.2", "Probe1182", 40, 8, "left.x", "right.x", HELPERS_1182),
        ("forge-1.19.2", "Probe1192", 43, 9, "left.x", "right.x", HELPERS_1192),
        ("forge-1.20.1", "Probe1201", 47, 15, "left.getX()", "right.getX()", HELPERS_1201),
    ]
    for tid, cname, lmajor, pfmt, lx, rx, helpers in specs:
        src_text = (
            MODERN_TEMPLATE
            .replace("__CLASS_NAME__", cname)
            .replace("__TARGET_ID__", tid)
            .replace("__WIDGET_X_LEFT__", lx)
            .replace("__WIDGET_X_RIGHT__", rx)
            .replace("__EXTRA_IMPORTS__", "")
            .replace("__VERSION_SPECIFIC_HELPERS__", helpers)
        )
        src_file = SCRATCH / f"{cname}.java"
        src_file.write_text(src_text, encoding="utf-8")
        build_one(tid, cname, src_file, lmajor, pfmt, False)


if __name__ == "__main__":
    main()
