package io.github.bingkkni.noloadingscreen.smoke;

import io.github.bingkkni.noloadingscreen.core.ImmersiveLoading;
import io.github.bingkkni.noloadingscreen.core.ImmersiveStage;
import io.github.bingkkni.noloadingscreen.core.NoLoadingScreen;
import io.netty.buffer.Unpooled;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddExperienceOrbPacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.phys.Vec3;

/** Exercises queued packets through vanilla handlers and the real client light engine. */
public final class ImmersivePacketGpuVerification {
	private static final int ORB_ID = 2_000_000_000;
	private static final int LIGHT_VALUE = 11;
	private static final List<String> orbEvents = new ArrayList<>();
	private static ClientboundLevelChunkWithLightPacket nearSnapshot;
	private static ClientboundLevelChunkWithLightPacket farSnapshot;
	private static int lightSectionY;
	private static boolean queued;
	private static boolean injecting;
	private static final int[] expectedLight = {-1, -1};
	private static final int[] supersedingUpdates = new int[2];

	private ImmersivePacketGpuVerification() {}

	static void prepare(final ServerLevel level, final BlockPos spawn) {
		int x = spawn.getX() >> 4;
		int z = spawn.getZ() >> 4;
		var light = level.getChunkSource().getLightEngine();
		nearSnapshot = new ClientboundLevelChunkWithLightPacket(level.getChunk(x, z), light, null, null);
		farSnapshot = new ClientboundLevelChunkWithLightPacket(level.getChunk(x + 1, z), light, null, null);
		lightSectionY = level.getMinSection() + 1;
		for (var snapshot : List.of(nearSnapshot, farSnapshot)) {
			var section = SectionPos.of(snapshot.getX(), lightSectionY, snapshot.getZ());
			var data = light.getLayerListener(LightLayer.BLOCK).getDataLayerData(section);
			if (data != null && data.get(8, 8, 8) == LIGHT_VALUE) {
				throw new AssertionError("Light fixture must differ from the original snapshot");
			}
		}
	}

	static void observe(final Minecraft client, final ImmersiveStage stage) {
		if (queued || stage != ImmersiveStage.STAGE_4_BIOME_SKY_COLOR) return;
		queued = true;
		injecting = true;
		try {
			for (var snapshot : List.of(nearSnapshot, farSnapshot)) {
				dispatch(snapshot, client.getConnection());
				dispatch(lightDelta(client, snapshot.getX(), snapshot.getZ()), client.getConnection());
			}
		} finally {
			injecting = false;
		}
		if (expectedLight[0] != LIGHT_VALUE || expectedLight[1] != LIGHT_VALUE) {
			throw new AssertionError("Packet input observer did not capture both Stage 4 light deltas");
		}
		ClientGamePacketListener listener = (ClientGamePacketListener) Proxy.newProxyInstance(
			ClientGamePacketListener.class.getClassLoader(), new Class<?>[] {ClientGamePacketListener.class},
			(proxy, method, args) -> {
				try {
					Object result = method.invoke(client.getConnection(), args);
					if (args != null && args.length == 1) {
						Object packet = args[0];
						var entity = client.level.getEntity(ORB_ID);
						if (packet instanceof ClientboundAddExperienceOrbPacket) {
							if (!(entity instanceof ExperienceOrb)) throw new AssertionError("Orb spawn was not applied");
							orbEvents.add("spawn");
						} else if (packet instanceof ClientboundSetEntityMotionPacket motion) {
							if (entity == null || !entity.getDeltaMovement().equals(new Vec3(motion.getXa(), motion.getYa(), motion.getZa()))) {
								throw new AssertionError("Orb motion did not follow its spawn");
							}
							orbEvents.add("motion");
						} else if (packet instanceof ClientboundRemoveEntitiesPacket) {
							if (entity != null) throw new AssertionError("Orb removal did not follow its motion");
							orbEvents.add("remove");
						}
					}
					return result;
				} catch (InvocationTargetException failure) {
					throw failure.getCause();
				}
			});
		dispatch(orbSpawn(client), listener);
		dispatch(new ClientboundSetEntityMotionPacket(ORB_ID, new Vec3(0.25, 0.5, 0.75)), listener);
		dispatch(new ClientboundRemoveEntitiesPacket(ORB_ID), listener);
		if (client.level.getEntity(ORB_ID) != null || !orbEvents.isEmpty()) {
			throw new AssertionError("Orb packets executed before Stage 7");
		}
	}

	/** Tracks receive order, never replay order: a later authoritative snapshot may replace a fixture delta. */
	public static void recordIncoming(final Packet<?> packet) {
		Minecraft client = Minecraft.getInstance();
		if (!queued || client.level == null || !client.isSameThread()) return;
		int x;
		int z;
		ClientboundLightUpdatePacketData light;
		if (packet instanceof ClientboundLevelChunkWithLightPacket full) {
			x = full.getX();
			z = full.getZ();
			light = full.getLightData();
		} else if (packet instanceof ClientboundLightUpdatePacket delta) {
			x = delta.getX();
			z = delta.getZ();
			light = delta.getLightData();
		} else if (packet instanceof ClientboundForgetLevelChunkPacket unload) {
			int index = trackedChunk(unload.pos().x, unload.pos().z);
			if (index >= 0) expectedLight[index] = -1;
			return;
		} else {
			return;
		}
		int index = trackedChunk(x, z);
		if (index < 0) return;
		int bit = lightSectionY - client.level.getLightEngine().getMinLightSection();
		if (light.getBlockYMask().get(bit)) {
			int payload = light.getBlockYMask().get(0, bit).cardinality();
			expectedLight[index] = new DataLayer(light.getBlockUpdates().get(payload)).get(8, 8, 8);
		} else if (light.getEmptyBlockYMask().get(bit)) {
			expectedLight[index] = 0;
		} else {
			return;
		}
		if (!injecting) supersedingUpdates[index]++;
	}

	private static int trackedChunk(final int x, final int z) {
		if (nearSnapshot.getX() == x && nearSnapshot.getZ() == z) return 0;
		if (farSnapshot.getX() == x && farSnapshot.getZ() == z) return 1;
		return -1;
	}

	static void verifyFinal(final Minecraft client) {
		if (!queued) throw new AssertionError("Packet fixture never reached Stage 4");
		for (var snapshot : List.of(nearSnapshot, farSnapshot)) {
			int expected = expectedLight[trackedChunk(snapshot.getX(), snapshot.getZ())];
			if (expected < 0) throw new AssertionError("Tracked light section was unloaded without a replacement");
			var section = SectionPos.of(snapshot.getX(), lightSectionY, snapshot.getZ());
			var data = client.level.getChunkSource().getLightEngine().getLayerListener(LightLayer.BLOCK).getDataLayerData(section);
			if (data == null || data.get(8, 8, 8) != expected) {
				throw new AssertionError("Light data does not match the latest received update at " + section
					+ ": expected " + expected + ", got " + (data == null ? "missing" : data.get(8, 8, 8)));
			}
		}
		if (!orbEvents.equals(List.of("spawn", "motion", "remove"))) {
			throw new AssertionError("Orb packets lost FIFO order: " + orbEvents);
		}
		NoLoadingScreen.LOGGER.info("ImmersivePacketGpuVerification PASSED: latest light={} supersedingUpdates={} orbEvents={}",
			Arrays.toString(expectedLight), Arrays.toString(supersedingUpdates), orbEvents);
	}

	private static <P extends Packet<ClientGamePacketListener>> void dispatch(final P packet, final ClientGamePacketListener listener) {
		if (!ImmersiveLoading.interceptClientboundPacket(packet, listener)) packet.handle(listener);
	}

	private static ClientboundLightUpdatePacket lightDelta(final Minecraft client, final int x, final int z) {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			buffer.writeVarInt(x);
			buffer.writeVarInt(z);
			BitSet sections = new BitSet();
			sections.set(lightSectionY - client.level.getChunkSource().getLightEngine().getMinLightSection());
			buffer.writeBitSet(new BitSet());
			buffer.writeBitSet(sections);
			buffer.writeBitSet(new BitSet());
			buffer.writeBitSet(new BitSet());
			buffer.writeVarInt(0);
			buffer.writeVarInt(1);
			byte[] data = new byte[2048];
			Arrays.fill(data, (byte) (LIGHT_VALUE | (LIGHT_VALUE << 4)));
			buffer.writeByteArray(data);
			return ClientboundLightUpdatePacket.STREAM_CODEC.decode(buffer);
		} finally {
			buffer.release();
		}
	}

	private static ClientboundAddExperienceOrbPacket orbSpawn(final Minecraft client) {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			buffer.writeVarInt(ORB_ID);
			buffer.writeDouble(client.player.getX());
			buffer.writeDouble(client.player.getY());
			buffer.writeDouble(client.player.getZ());
			buffer.writeShort(1);
			return ClientboundAddExperienceOrbPacket.STREAM_CODEC.decode(buffer);
		} finally {
			buffer.release();
		}
	}
}
