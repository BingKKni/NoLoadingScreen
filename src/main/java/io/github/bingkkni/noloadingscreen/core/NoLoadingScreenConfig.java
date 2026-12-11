package io.github.bingkkni.noloadingscreen.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.annotations.SerializedName;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class NoLoadingScreenConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path PATH = LoaderServices.configDirectory().resolve("noloadingscreen.json");

	private static NoLoadingScreenConfig instance;
	private static NoLoadingScreenConfig transition;
	private static NoLoadingScreenConfig saving;

	/** Master switch; when false the mod restores vanilla behavior. */
	public boolean enabled = true;

	/** Remove the loading screen when entering an existing singleplayer world. */
	@SerializedName(value = "loadWorld", alternate = {"enterWorld"})
	public boolean loadWorld = true;
	public boolean createWorld = true;

	/** Preload nearby singleplayer chunks before the integrated server finishes booting. */
	@SerializedName(value = "preloadMode", alternate = {"immersiveMode"})
	public boolean preloadMode = true;

	/** Remove the loading screen when entering a new singleplayer dimension. */
	public boolean loadNewDimension = true;

	/** Keep the current singleplayer world visible until saving completes. */
	public boolean saveWorld = true;

	/** Remove the loading screen when initially joining a multiplayer server. */
	public boolean joinServer = false;

	/** Keep the current world visible across multiplayer dimension or backend server switches. */
	public boolean loadNewWorld = true;

	public boolean overlayEnterWorld = true;
	public boolean overlayCreateWorld = true;
	public boolean overlayLoadNewDimension;
	public boolean overlaySaveWorld;
	public boolean overlayJoinServer = true;
	public boolean overlayLoadNewWorld;

	public boolean singleplayerLoadWorld() {
		return this.enabled && this.loadWorld;
	}

	public boolean singleplayerCreateWorld() {
		return this.enabled && this.createWorld;
	}

	public boolean singleplayerAnyWorldLoad() {
		return this.enabled && (this.loadWorld || this.createWorld);
	}

	public boolean singleplayerPreload() {
		return singleplayerLoadWorld() && this.preloadMode;
	}

	public boolean singleplayerCreatePreload() {
		return singleplayerCreateWorld() && this.preloadMode;
	}

	public boolean singleplayerDimension() {
		return this.enabled && this.loadNewDimension;
	}

	public boolean singleplayerSave() {
		return this.enabled && this.saveWorld;
	}

	public boolean multiplayerJoin() {
		return this.enabled && this.joinServer;
	}

	public boolean multiplayerTransfer() {
		return this.enabled && this.loadNewWorld;
	}

	public static NoLoadingScreenConfig get() {
		if (instance == null) {
			instance = load();
		}
		return instance;
	}

	/** Runtime policy is read-only; settings screens and persistence always use {@link #get()}. */
	public static NoLoadingScreenConfig effective() {
		return transition != null ? transition : saving != null ? saving : get();
	}

	public static boolean transitionActive() {
		return transition != null;
	}

	/** Capture even disabled entries so enabling a setting cannot start work halfway through. */
	public static void beginTransition() {
		transition = get().snapshot();
	}

	public static void continueTransition() {
		if (transition == null) beginTransition();
	}

	public static void endTransition() {
		transition = null;
	}

	/** Saving has its own boundary and must not replace an unfinished loading policy. */
	public static NoLoadingScreenConfig beginSaving() {
		saving = get().snapshot();
		return saving;
	}

	public static NoLoadingScreenConfig savingPolicy() {
		return saving != null ? saving : get();
	}

	public static void endSaving() {
		saving = null;
	}

	public void normalize() {
		if (!this.loadWorld && !this.createWorld) {
			this.preloadMode = false;
		}
	}

	public void setLoadWorld(final boolean value) {
		this.loadWorld = value;
		normalize();
	}

	public void setPreloadMode(final boolean value) {
		this.preloadMode = (this.loadWorld || this.createWorld) && value;
	}

	private NoLoadingScreenConfig snapshot() {
		NoLoadingScreenConfig copy = new NoLoadingScreenConfig();
		copy.enabled = this.enabled;
		copy.loadWorld = this.loadWorld;
		copy.createWorld = this.createWorld;
		copy.overlayEnterWorld = this.overlayEnterWorld;
		copy.overlayCreateWorld = this.overlayCreateWorld;
		copy.overlayLoadNewDimension = this.overlayLoadNewDimension;
		copy.overlaySaveWorld = this.overlaySaveWorld;
		copy.overlayJoinServer = this.overlayJoinServer;
		copy.overlayLoadNewWorld = this.overlayLoadNewWorld;
		copy.preloadMode = this.preloadMode;
		copy.loadNewDimension = this.loadNewDimension;
		copy.saveWorld = this.saveWorld;
		copy.joinServer = this.joinServer;
		copy.loadNewWorld = this.loadNewWorld;
		return copy;
	}

	public boolean showsOverlay(final LoadingScenario scenario) {
		if (!accelerates(scenario)) return false;
		switch (scenario) {
			case SINGLEPLAYER_LOAD_WORLD: return overlayEnterWorld;
			case SINGLEPLAYER_CREATE_WORLD: return overlayCreateWorld;
			case SINGLEPLAYER_NEW_DIMENSION: return overlayLoadNewDimension;
			case SINGLEPLAYER_SAVE_WORLD: return overlaySaveWorld;
			case MULTIPLAYER_JOIN_SERVER: return overlayJoinServer;
			case MULTIPLAYER_LOAD_NEW_WORLD: return overlayLoadNewWorld;
			default: return false;
		}
	}

	public boolean accelerates(final LoadingScenario scenario) {
		switch (scenario) {
			case SINGLEPLAYER_LOAD_WORLD: return singleplayerLoadWorld();
			case SINGLEPLAYER_CREATE_WORLD: return singleplayerCreateWorld();
			case SINGLEPLAYER_NEW_DIMENSION: return singleplayerDimension();
			case SINGLEPLAYER_SAVE_WORLD: return singleplayerSave();
			case MULTIPLAYER_JOIN_SERVER: return multiplayerJoin();
			case MULTIPLAYER_LOAD_NEW_WORLD: return multiplayerTransfer();
			default: return false;
		}
	}

	private static NoLoadingScreenConfig load() {
		return loadFrom(PATH);
	}

	public static NoLoadingScreenConfig loadFrom(final Path path) {
		if (Files.exists(path)) {
			try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				JsonElement document = new JsonParser().parse(reader);
				if (document.isJsonObject()) {
					JsonObject json = document.getAsJsonObject();
					NoLoadingScreenConfig loaded = GSON.fromJson(json, NoLoadingScreenConfig.class);
					if (!json.has("createWorld") && !loaded.loadWorld) loaded.createWorld = false;
					JsonElement legacyOverlay = json.get("loadingOverlay");
					if (legacyOverlay != null && legacyOverlay.isJsonPrimitive() && legacyOverlay.getAsBoolean()
						&& !json.has("overlayEnterWorld") && !json.has("overlayCreateWorld")
						&& !json.has("overlayLoadNewDimension") && !json.has("overlaySaveWorld")
						&& !json.has("overlayJoinServer") && !json.has("overlayLoadNewWorld")) {
						loaded.overlayLoadNewDimension = true;
						loaded.overlaySaveWorld = true;
						loaded.overlayLoadNewWorld = true;
					}
					loaded.normalize();
					return loaded;
				}
			} catch (IOException | RuntimeException e) {
				NoLoadingScreen.LOGGER.warn("Could not read {}, falling back to defaults", path, e);
			}
		}

		NoLoadingScreenConfig fresh = new NoLoadingScreenConfig();
		fresh.saveTo(path);
		return fresh;
	}

	public void save() {
		saveTo(PATH);
	}

	public void saveTo(final Path path) {
		normalize();
		try {
			Path parent = path.getParent();
			if (parent != null) Files.createDirectories(parent);
			try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
				GSON.toJson(this, writer);
			}
		} catch (IOException e) {
			NoLoadingScreen.LOGGER.error("Could not write {}", path, e);
		}
	}
}
