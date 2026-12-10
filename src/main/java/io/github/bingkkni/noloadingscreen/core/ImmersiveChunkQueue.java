package io.github.bingkkni.noloadingscreen.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/** Pending chunk generations and their ordered updates; independent of packet formats and Java 8 compatible. */
public final class ImmersiveChunkQueue<P, D> {
	public static final IntPredicate ALL_SECTIONS = section -> true;

	public static final class Snapshot<P> {
		public final P packet;
		public final IntPredicate sections;

		Snapshot(final P packet, final IntPredicate sections) {
			this.packet = packet;
			this.sections = sections;
		}
	}

	public static final class Chunk<P, D> {
		public final long key;
		public boolean admitted;
		public boolean biomesReady;
		public boolean nearTerrain;
		public final List<Snapshot<P>> pending = new ArrayList<Snapshot<P>>();
		public final List<D> decorations = new ArrayList<D>();

		Chunk(final long key) {
			this.key = key;
		}

		public boolean canAdmit(final int stage, final boolean positionKnown, final boolean near) {
			// A later teleport reclassifies pending shells, never discards already prepared terrain.
			return admitted || (positionKnown && stage >= (near ? 6 : 5));
		}
	}

	private static final class Update<P, D> {
		final Chunk<P, D> chunk;
		final Integer section;
		final P packet;

		Update(final Chunk<P, D> chunk, final Integer section, final P packet) {
			this.chunk = chunk;
			this.section = section;
			this.packet = packet;
		}
	}

	private final Map<Long, Chunk<P, D>> chunks = new LinkedHashMap<Long, Chunk<P, D>>();
	private final List<Update<P, D>> updates = new ArrayList<Update<P, D>>();
	private final ToIntFunction<D> decorationSection;

	public ImmersiveChunkQueue(final ToIntFunction<D> decorationSection) {
		this.decorationSection = decorationSection;
	}

	public Chunk<P, D> get(final long key) {
		return chunks.get(key);
	}

	public List<Chunk<P, D>> chunks() {
		return new ArrayList<Chunk<P, D>>(chunks.values());
	}

	public Chunk<P, D> snapshot(final long key, final P packet, final IntPredicate sections, final boolean full) {
		Chunk<P, D> chunk = chunks.get(key);
		if (chunk == null) {
			chunk = new Chunk<P, D>(key);
			chunks.put(key, chunk);
		}
		final Chunk<P, D> current = chunk;
		if (full) chunk.pending.clear();
		// A new authoritative snapshot supersedes only updates in its replacement scope.
		updates.removeIf(update -> update.chunk == current && (update.section == null ? full : sections.test(update.section)));
		clearDecorations(chunk, sections);
		chunk.pending.add(new Snapshot<P>(packet, sections));
		return chunk;
	}

	public void clearDecorations(final Chunk<P, D> chunk, final IntPredicate sections) {
		chunk.decorations.removeIf(block -> sections.test(decorationSection.applyAsInt(block)));
	}

	/** Chunk-wide data follows admission and is superseded only by a full snapshot. */
	public boolean deferChunkUpdate(final long key, final P packet) {
		return deferUpdate(key, null, packet);
	}

	public boolean deferUpdate(final long key, final int section, final P packet) {
		return deferUpdate(key, Integer.valueOf(section), packet);
	}

	private boolean deferUpdate(final long key, final Integer section, final P packet) {
		Chunk<P, D> chunk = chunks.get(key);
		if (chunk == null || (chunk.admitted && !chunk.nearTerrain)) return false;
		updates.add(new Update<P, D>(chunk, section, packet));
		return true;
	}

	public void unload(final long key) {
		Chunk<P, D> chunk = chunks.remove(key);
		updates.removeIf(update -> update.chunk == chunk);
	}

	public void flushUpdates(final Predicate<Chunk<P, D>> ready, final Consumer<P> replay) {
		List<P> packets = new ArrayList<P>();
		updates.removeIf(update -> {
			if (!ready.test(update.chunk)) return false;
			packets.add(update.packet);
			return true;
		});
		for (P packet : packets) replay.accept(packet);
	}

	/** Empty terrain completes only after the unique first far ring has actually arrived. */
	public boolean farTerrainReady(final int spawnX, final int spawnZ, final int nearRadius,
		final int renderedSections, final boolean rendererIdle) {
		if (renderedSections > 0) {
			for (Chunk<P, D> chunk : chunks.values()) {
				int x = (int) chunk.key;
				int z = (int) (chunk.key >>> 32);
				if (chunk.admitted && Math.max(Math.abs(x - spawnX), Math.abs(z - spawnZ)) > nearRadius) return true;
			}
		}
		if (!rendererIdle) return false;
		int radius = nearRadius + 1;
		for (int z = -radius; z <= radius; z++) {
			for (int x = -radius; x <= radius; x++) {
				if (Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
				long key = ((long) (spawnX + x) & 0xFFFFFFFFL) | ((long) (spawnZ + z) << 32);
				Chunk<P, D> chunk = chunks.get(key);
				if (chunk == null || !chunk.admitted) return false;
			}
		}
		return true;
	}

	public void clear() {
		chunks.clear();
		updates.clear();
	}
}
