package io.github.bingkkni.noloadingscreen.core;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import io.github.bingkkni.noloadingscreen.core.mixin.EntityAccessor;
import io.github.bingkkni.noloadingscreen.core.mixin.PlayerAccessor;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ItemPickupParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/** Manages local particles and sounds spawned during placeholder interaction without unfreezing the old world (1.21.1). */
public final class PlaceholderBlockEffects {
	private static final int MAX_SOUNDS = 64;
	private static final Deque<SoundInstance> sounds = new ArrayDeque<>();
	private static final Map<ParticleRenderType, List<Particle>> debrisByType = new LinkedHashMap<>();
	private static final List<ItemPickupParticle> pickups = new ArrayList<>();
	private static @Nullable ClientLevel level;
	private static @Nullable ParticleEngine engine;
	private static @Nullable SoundManager soundManager;
	private static boolean collecting;

	private PlaceholderBlockEffects() {}

	public static void updateUnderwater(final LocalPlayer player) {
		boolean previous = player.isUnderWater();
		boolean underwater = player.isEyeInFluid(FluidTags.WATER);
		((PlayerAccessor) player).nls$setUnderwater(underwater);
		if (previous != underwater && !player.isSpectator() && prepare((ClientLevel) player.level())) {
			track(new SimpleSoundInstance(
				underwater ? SoundEvents.AMBIENT_UNDERWATER_ENTER : SoundEvents.AMBIENT_UNDERWATER_EXIT,
				SoundSource.AMBIENT,
				1.0F,
				1.0F,
				SoundInstance.createUnseededRandom(),
				player.blockPosition()
			));
		}
	}

	public static void pickup(final Entity item, final LocalPlayer player) {
		if (!(item.level() instanceof ClientLevel world) || !prepare(world)) return;
		Minecraft client = Minecraft.getInstance();
		pickups.add(new ItemPickupParticle(
			client.getEntityRenderDispatcher(),
			client.renderBuffers(),
			world,
			item,
			player
		));
		track(new SimpleSoundInstance(
			SoundEvents.ITEM_PICKUP,
			SoundSource.PLAYERS,
			0.2F,
			(item.getRandom().nextFloat() - item.getRandom().nextFloat()) * 1.4F + 2.0F,
			SoundInstance.createUnseededRandom(),
			item.blockPosition()
		));
	}

	/** Captures only effects produced by the local action; the retained world's engine stays frozen. */
	public static void runLocal(final ClientLevel world, final Runnable action) {
		if (!prepare(world)) return;
		ClientDiagnostics.count("localActions");
		boolean previous = collecting;
		collecting = true;
		try {
			action.run();
		} finally {
			collecting = previous;
		}
	}

	public static void splash(final Entity subject) {
		if (!(subject.level() instanceof ClientLevel world)) return;
		runLocal(world, () -> ((EntityAccessor) subject).nls$doWaterSplashEffect());
	}

	public static boolean capture(final ParticleEngine target, final Particle particle) {
		if (!collecting || target != engine || !bound() || !(particle instanceof SingleQuadParticle)) return false;
		debrisByType.computeIfAbsent(particle.getRenderType(), k -> new ArrayList<>()).add(particle);
		ClientDiagnostics.count("particles");
		return true;
	}

	public static void tick() {
		if (!bound()) return;
		for (List<Particle> group : debrisByType.values()) {
			Iterator<Particle> it = group.iterator();
			while (it.hasNext()) {
				Particle p = it.next();
				p.tick();
				if (!p.isAlive()) it.remove();
			}
		}
		Iterator<ItemPickupParticle> pit = pickups.iterator();
		while (pit.hasNext()) {
			ItemPickupParticle p = pit.next();
			p.tick();
			if (!p.isAlive()) pit.remove();
		}
		if (LoadingWaitLoop.active() && soundManager != null) soundManager.tick(false);
		if (soundManager != null) sounds.removeIf(sound -> !soundManager.isActive(sound));
	}

	public static void render(
		final ParticleEngine target,
		final TextureManager textureManager,
		final Camera camera,
		final float partialTick
	) {
		if (target != engine || !bound()) return;
		if (LoadingWaitLoop.active() && soundManager != null) soundManager.updateSource(camera);
		if (!debrisByType.isEmpty() || !pickups.isEmpty()) ClientDiagnostics.count("particleFrames");
		float localTick = PlaceholderWorld.localPartialTick(partialTick);
		for (Map.Entry<ParticleRenderType, List<Particle>> entry : debrisByType.entrySet()) {
			List<Particle> group = entry.getValue();
			if (group.isEmpty()) continue;
			RenderSystem.setShader(GameRenderer::getParticleShader);
			BufferBuilder builder = entry.getKey().begin(Tesselator.getInstance(), textureManager);
			if (builder != null) {
				for (Particle particle : group) {
					particle.render(builder, camera, localTick);
				}
				MeshData mesh = builder.build();
				if (mesh != null) BufferUploader.drawWithShader(mesh);
			}
		}
		for (ItemPickupParticle pickup : pickups) {
			pickup.render(null, camera, localTick);
		}
	}

	public static void clearFor(final ParticleEngine target) {
		if (target == engine) clear();
	}

	public static void clear() {
		collecting = false;
		debrisByType.clear();
		pickups.clear();
		level = null;
		engine = null;
		try {
			if (soundManager != null) {
				for (SoundInstance sound : sounds) soundManager.stop(sound);
			}
		} finally {
			sounds.clear();
			soundManager = null;
		}
	}

	public static void clear(final CleanupTasks cleanup) {
		collecting = false;
		debrisByType.clear();
		pickups.clear();
		level = null;
		engine = null;
		SoundManager manager = soundManager;
		soundManager = null;
		try {
			if (manager != null) {
				for (SoundInstance sound : sounds) cleanup.run(() -> manager.stop(sound));
			}
		} finally {
			sounds.clear();
		}
	}

	private static void track(final SoundInstance sound) {
		if (soundManager == null) return;
		if (sounds.size() >= MAX_SOUNDS) soundManager.stop(sounds.removeFirst());
		sounds.addLast(sound);
		soundManager.play(sound);
	}

	private static boolean prepare(final ClientLevel world) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!minecraft.isSameThread() || minecraft.level != world || !PlaceholderWorld.owns(minecraft.player)) {
			return false;
		}
		if (level != world || engine != minecraft.particleEngine) {
			clear();
			level = world;
			engine = minecraft.particleEngine;
			soundManager = minecraft.getSoundManager();
		}
		return true;
	}

	private static boolean bound() {
		Minecraft minecraft = Minecraft.getInstance();
		return level != null
			&& minecraft.isSameThread()
			&& minecraft.level == level
			&& PlaceholderWorld.owns(minecraft.player);
	}
}
