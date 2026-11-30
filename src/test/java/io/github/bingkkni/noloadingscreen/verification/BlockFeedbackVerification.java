package io.github.bingkkni.noloadingscreen.verification;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.platform.Transparency;
import io.github.bingkkni.noloadingscreen.core.LoadingWaitLoop;
import io.github.bingkkni.noloadingscreen.core.PlaceholderBlockEffects;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.ParticleResources;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import org.joml.Matrix4f;
import sun.misc.Unsafe;

/** Real vanilla particle capture, ticking, CPU render extraction, and cleanup; audio is captured, not played. */
final class BlockFeedbackVerification {
	private static int assertions;
	private static TextureAtlasSprite sprite;

	static void prepare(final Minecraft minecraft, final ClientLevel level) throws ReflectiveOperationException {
		set(Minecraft.class, minecraft, "gameThread", Thread.currentThread());
		SpriteContents contents = allocate(SpriteContents.class);
		set(SpriteContents.class, contents, "transparency", Transparency.NONE);
		sprite = allocate(TextureAtlasSprite.class);
		set(TextureAtlasSprite.class, sprite, "contents", contents);
		set(TextureAtlasSprite.class, sprite, "atlasLocation", TextureAtlas.LOCATION_BLOCKS);
		set(TextureAtlasSprite.class, sprite, "u1", 1.0F);
		set(TextureAtlasSprite.class, sprite, "v1", 1.0F);
		BlockStateModel model = new BlockStateModel() {
			@Override public void collectParts(RandomSource random, List<BlockStateModelPart> parts) {}
			@Override public Material.Baked particleMaterial() { return new Material.Baked(sprite, false); }
			@Override public int materialFlags() { return 0; }
		};
		ModelManager models = allocate(ModelManager.class);
		set(ModelManager.class, models, "blockStateModelSet", new BlockStateModelSet(Map.of(), model));
		set(Minecraft.class, minecraft, "modelManager", models);
		BlockColors colors = new BlockColors();
		set(Minecraft.class, minecraft, "blockColors", colors);
		set(ClientLevel.class, level, "minecraft", minecraft);
		set(Minecraft.class, minecraft, "particleEngine", new ParticleEngine(level, allocate(ParticleResources.class)));
		CapturingSoundManager audio = allocate(CapturingSoundManager.class);
		audio.played = new ArrayList<>();
		audio.active = new HashSet<>();
		set(Minecraft.class, minecraft, "soundManager", audio);
	}

	static void run(final Minecraft minecraft, final LocalPlayer player, final LoadingVisualVerification.EmptyLevel level)
		throws ReflectiveOperationException {
		CapturingSoundManager audio = (CapturingSoundManager) minecraft.getSoundManager();
		ParticleEngine engine = minecraft.particleEngine;
		engine.clearParticles();
		BlockPos pos = new BlockPos(3, 80, 3);
		check(PlaceholderWorld.bind(), "Local effects use the owned disposable binding");
		try {
			verifyAnimationAndExtraction(minecraft, level, pos, audio);
			verifyCleanup(minecraft, level, pos);
			seedLocalParticle(level, engine, pos);
			check(!debris().isEmpty(), "Seed effects for subsequent login/uninstall teardown regression");
		} finally {
			PlaceholderWorld.unbind();
		}
		System.out.println("BlockFeedbackVerification: " + assertions + " assertions passed (local particle capture, independent clock, frozen old particles, extraction and cleanup).");
	}

	private static void seedLocalParticle(final ClientLevel level, final ParticleEngine engine, final BlockPos pos)
		throws ReflectiveOperationException {
		Method prepare = PlaceholderBlockEffects.class.getDeclaredMethod("prepare", ClientLevel.class);
		prepare.setAccessible(true);
		check((boolean) prepare.invoke(null, level), "prepare binds active placeholder level and particle engine");
		set(PlaceholderBlockEffects.class, null, "collecting", true);
		try {
			TerrainParticle local = new TerrainParticle(level, 3.5, 80.5, 3.5, 0, 0.2, 0, Blocks.STONE.defaultBlockState(), pos);
			local.setLifetime(4);
			engine.add(local);
		} finally {
			set(PlaceholderBlockEffects.class, null, "collecting", false);
		}
	}

	private static void verifyAnimationAndExtraction(
		final Minecraft minecraft, final LoadingVisualVerification.EmptyLevel level, final BlockPos pos, final CapturingSoundManager audio
	) throws ReflectiveOperationException {
		ParticleEngine engine = minecraft.particleEngine;
		engine.clearParticles();
		TerrainParticle ambient = new TerrainParticle(level, 0, 80, 0, 0, 0, 0, Blocks.STONE.defaultBlockState(), pos);
		engine.add(ambient);
		check(pending(engine).contains(ambient), "Unscoped particle additions still enter vanilla's queue");
		engine.tick();

		seedLocalParticle(level, engine, pos);
		check(debris().size() == 1 && pending(engine).isEmpty(), "Scoped local particle routes to local debris, not frozen global pending queue");
		Particle local = debris().peek();

		int audioTicks = audio.ticks;
		set(net.minecraft.client.gui.Gui.class, minecraft.gui, "screen", allocate(net.minecraft.client.gui.screens.ChatScreen.class));
		try {
			PlaceholderWorld.tick();
		} finally {
			set(net.minecraft.client.gui.Gui.class, minecraft.gui, "screen", null);
		}
		check((int) get(Particle.class, local, "age") == 1 && (int) get(Particle.class, ambient, "age") == 0,
			"Local 20 Hz tick advances new effects even in menus, not the outgoing particle engine");
		check(audio.ticks == audioTicks, "Normal transfer loop does not double-tick audio");
		check(!get(Particle.class, local, "y").equals(get(Particle.class, local, "yo")), "Local particle actually moves instead of freezing at its origin");

		LoadingWaitLoop.begin();
		ParticlesRenderState rendered = new ParticlesRenderState();
		try {
			PlaceholderWorld.tick();
			check(audio.ticks == audioTicks + 1 && (int) get(Particle.class, local, "age") == 2,
				"Synchronous saving maintains audio channels and local particles without Minecraft.tick");
			DeltaTracker.Timer clock = (DeltaTracker.Timer) LoadingWaitLoop.renderTime(DeltaTracker.ZERO);
			clock.advanceGameTime((long) get(DeltaTracker.Timer.class, clock, "lastMs") + 75);
			PlaceholderWorld.prepareRender(DeltaTracker.ZERO);
			check(PlaceholderWorld.localPartialTick(1) == .5F, "Local particles receive the independent save clock, not the frozen-world alpha");
			Frustum frustum = new Frustum(new Matrix4f(), new Matrix4f()) {
				@Override public boolean pointInFrustum(double x, double y, double z) { return true; }
			};
			level.chunksMissing = true;
			Camera camera = minecraft.gameRenderer.mainCamera();
			Method extract = Arrays.stream(LevelExtractor.class.getDeclaredMethods())
				.filter(m -> m.getName().contains("nls$extractLocalDebris") && m.getParameterCount() == 6
					&& m.getParameterTypes()[5] == Operation.class).findFirst().orElseThrow();
			extract.setAccessible(true);
			List<Object> forwarded = new ArrayList<>();
			Operation<Void> original = args -> {
				forwarded.addAll(Arrays.asList(args));
				((ParticleEngine) args[0]).extract((ParticlesRenderState) args[1], (Frustum) args[2], (Camera) args[3], (float) args[4]);
				return null;
			};
			extract.invoke(allocate(LevelExtractor.class), engine, rendered, frustum, camera, 1.0F, original);
			check(forwarded.equals(List.of(engine, rendered, frustum, camera, 1.0F)), "Vanilla particle extraction keeps its exact receiver and arguments");
			check(rendered.particles.size() == 2 && audio.camera == camera, "Actual extraction appends local effects and updates the save-time audio listener");
			QuadParticleRenderState quads = (QuadParticleRenderState) rendered.particles.getLast();
			Map<?, ?> layers = (Map<?, ?>) get(QuadParticleRenderState.class, quads, "particles");
			Object storage = layers.values().iterator().next();
			float[] values = (float[]) get(storage.getClass(), storage, "floatValues");
			float expectedX = (float) (Mth.lerp(.5, (double) get(Particle.class, local, "xo"), (double) get(Particle.class, local, "x")) - camera.position().x);
			check(Math.abs(values[0] - expectedX) < .0001F && (int) get(QuadParticleRenderState.class, quads, "particleCount") == 1,
				"Real extracted vertices interpolate local particles at live alpha");
			check((int) get(Particle.class, local, "age") == 2, "Rendering never advances particle simulation");
			rendered.reset();
			check(quads.isEmpty(), "Normal frame reset clears the appended render state");
		} finally {
			rendered.reset();
			level.chunksMissing = false;
			LoadingWaitLoop.end();
		}
		for (int i = 0; i < 4; i++) PlaceholderWorld.tick();
		check(group().isEmpty() && !local.isAlive() && ambient.isAlive() && (int) get(Particle.class, ambient, "age") == 0,
			"Local particles age out and are removed while pre-existing particles remain frozen");
	}

	private static void verifyCleanup(final Minecraft minecraft, final ClientLevel level, final BlockPos pos)
		throws ReflectiveOperationException {
		seedLocalParticle(level, minecraft.particleEngine, pos);
		new ParticleEngine(level, allocate(ParticleResources.class)).clearParticles();
		check(group() != null, "Clearing an unrelated particle engine cannot delete local effects");
		minecraft.particleEngine.clearParticles();
		assertCleared();
	}

	static void seedSavingFeedback(final ClientLevel level) {
		try {
			seedLocalParticle(level, Minecraft.getInstance().particleEngine, new BlockPos(3, 80, 3));
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	static void assertCleared() throws ReflectiveOperationException {
		check(get(PlaceholderBlockEffects.class, null, "level") == null && get(PlaceholderBlockEffects.class, null, "engine") == null
			&& get(PlaceholderBlockEffects.class, null, "soundManager") == null && group() == null
			&& ((Queue<?>) get(PlaceholderBlockEffects.class, null, "sounds")).isEmpty()
			&& !(boolean) get(PlaceholderBlockEffects.class, null, "collecting"),
			"Teardown releases effects, pending sounds, capture scope and all outgoing level/engine references");
	}

	private static QuadParticleGroup group() throws ReflectiveOperationException {
		return (QuadParticleGroup) get(PlaceholderBlockEffects.class, null, "debris");
	}

	@SuppressWarnings("unchecked")
	private static Queue<Particle> debris() throws ReflectiveOperationException {
		return (Queue<Particle>) get(ParticleGroup.class, group(), "particles");
	}

	@SuppressWarnings("unchecked")
	private static Queue<Particle> pending(final ParticleEngine engine) throws ReflectiveOperationException {
		return (Queue<Particle>) get(ParticleEngine.class, engine, "particlesToAdd");
	}

	private static final class CapturingSoundManager extends SoundManager {
		List<SoundInstance> played;
		Set<SoundInstance> active;
		int ticks;
		Camera camera;
		private CapturingSoundManager() { super(null); }
		@Override public SoundEngine.PlayResult play(SoundInstance sound) { this.played.add(sound); this.active.add(sound); return SoundEngine.PlayResult.STARTED; }
		@Override public void stop(SoundInstance sound) { this.active.remove(sound); }
		@Override public boolean isActive(SoundInstance sound) { return this.active.contains(sound); }
		@Override public void tick(boolean paused) { this.ticks++; }
		@Override public void updateSource(Camera camera) { this.camera = camera; }
	}

	private static Object get(final Class<?> type, final Object target, final String name) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(target);
	}

	private static void set(final Class<?> type, final Object target, final String name, final Object value) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private static <T> T allocate(final Class<T> type) throws ReflectiveOperationException {
		Field field = Unsafe.class.getDeclaredField("theUnsafe");
		field.setAccessible(true);
		return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
	}

	private static void check(final boolean condition, final String message) {
		assertions++;
		if (!condition) throw new AssertionError(message);
	}
}
