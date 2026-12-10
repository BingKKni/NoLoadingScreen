package io.github.bingkkni.noloadingscreen.verification;

import io.github.bingkkni.noloadingscreen.core.ImmersiveChunkQueue;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Packet-independent regression fixtures, also executed on the Java 8 minimum runtime. */
public final class ImmersiveChunkQueueTest {
	private static int assertions;

	public static void main(final String[] args) {
		serverUpdatesAfterSnapshots();
		replacementsAndUnload();
		partialSections();
		admissionAndSpawnChanges();
		farFirstAndEmptyWorlds();
		chunkWideUpdates();
		System.out.println("ImmersiveChunkQueueTest: " + assertions + " assertions passed");
	}

	private static ImmersiveChunkQueue<String, Integer> queue() {
		return new ImmersiveChunkQueue<String, Integer>(section -> section);
	}

	private static void serverUpdatesAfterSnapshots() {
		ImmersiveChunkQueue<String, Integer> queue = queue();
		ImmersiveChunkQueue.Chunk<String, Integer> chunk = queue.snapshot(1, "anvil", ImmersiveChunkQueue.ALL_SECTIONS, true);
		check(queue.deferUpdate(1, 4, "air"), "Post-snapshot update is deferred on the shell");
		chunk.admitted = true;
		chunk.nearTerrain = true;
		chunk.pending.clear();
		chunk.decorations.add(4);
		check(queue.deferUpdate(1, 4, "flower"), "Stage 6 updates remain deferred after terrain admission");
		List<String> replay = new ArrayList<String>();
		queue.flushUpdates(state -> state.admitted && !state.nearTerrain, replay::add);
		check(replay.isEmpty(), "No update introduces decoration before stage 7");
		replay.add("restore anvil");
		queue.flushUpdates(state -> state.admitted, replay::add);
		check(replay.equals(Arrays.asList("restore anvil", "air", "flower")), "Snapshot restoration precedes ordered authoritative updates");
		queue.flushUpdates(state -> true, replay::add);
		check(replay.size() == 3, "Updates are consumed once");
	}

	private static void replacementsAndUnload() {
		ImmersiveChunkQueue<String, Integer> queue = queue();
		ImmersiveChunkQueue.Chunk<String, Integer> a = queue.snapshot(1, "A", ImmersiveChunkQueue.ALL_SECTIONS, true);
		a.decorations.add(3);
		queue.deferUpdate(1, 3, "U1");
		ImmersiveChunkQueue.Chunk<String, Integer> b = queue.snapshot(1, "B", ImmersiveChunkQueue.ALL_SECTIONS, true);
		queue.deferUpdate(1, 3, "U2");
		check(b.pending.size() == 1 && b.pending.get(0).packet.equals("B"), "New full snapshot supersedes old payload");
		check(b.decorations.isEmpty(), "Replacement invalidates old decoration snapshot");
		queue.snapshot(2, "other", ImmersiveChunkQueue.ALL_SECTIONS, true);
		queue.deferUpdate(2, 1, "other update");
		queue.deferUpdate(1, 2, "U3");
		List<String> replay = new ArrayList<String>();
		queue.flushUpdates(state -> true, replay::add);
		check(replay.equals(Arrays.asList("U2", "other update", "U3")), "Surviving updates keep cross-chunk receive order");
		b.admitted = true;
		b.nearTerrain = true;
		b.decorations.add(5);
		queue.deferUpdate(1, 5, "stale update");
		queue.snapshot(1, "stage6 replacement", ImmersiveChunkQueue.ALL_SECTIONS, true);
		check(b.decorations.isEmpty(), "Stage 6 replacement invalidates already stripped decorations");
		queue.unload(1);
		check(queue.get(1) == null, "Unload removes all retained chunk state");
		ImmersiveChunkQueue.Chunk<String, Integer> reload = queue.snapshot(1, "reload", ImmersiveChunkQueue.ALL_SECTIONS, true);
		check(reload != b && !reload.admitted && reload.decorations.isEmpty(), "Reload starts a fresh admission generation");
		replay.clear();
		queue.flushUpdates(state -> true, replay::add);
		check(replay.isEmpty(), "No replaced or unloaded update survives reload");
		queue.deferUpdate(1, 1, "discard");
		queue.unload(1);
		queue.flushUpdates(state -> true, replay::add);
		check(replay.isEmpty(), "Unload without reload cannot replay into a missing chunk");
	}

	private static void partialSections() {
		ImmersiveChunkQueue<String, Integer> queue = queue();
		ImmersiveChunkQueue.Chunk<String, Integer> chunk = queue.snapshot(1, "full", ImmersiveChunkQueue.ALL_SECTIONS, true);
		chunk.decorations.addAll(Arrays.asList(2, 7));
		queue.deferUpdate(1, 2, "obsolete section 2");
		queue.deferUpdate(1, 7, "keep section 7");
		queue.snapshot(1, "partial 2", section -> section == 2, false);
		queue.deferUpdate(1, 2, "new section 2");
		check(chunk.pending.size() == 2, "Partial payload preserves earlier unaffected terrain");
		check(chunk.decorations.equals(Arrays.asList(7)), "Partial replacement preserves unaffected decorations");
		List<String> replay = new ArrayList<String>();
		queue.flushUpdates(state -> true, replay::add);
		check(replay.equals(Arrays.asList("keep section 7", "new section 2")), "Partial replacement invalidates only covered section updates");
		chunk.decorations.add(2);
		queue.clearDecorations(chunk, section -> section == 2);
		check(chunk.decorations.equals(Arrays.asList(7)), "Replaying a partial snapshot replaces its decoration scope");
		queue.snapshot(1, "full replacement", ImmersiveChunkQueue.ALL_SECTIONS, true);
		check(chunk.pending.size() == 1 && chunk.decorations.isEmpty(), "Full replacement supersedes all prior partial payloads");
	}

	private static void admissionAndSpawnChanges() {
		ImmersiveChunkQueue<String, Integer> queue = queue();
		ImmersiveChunkQueue.Chunk<String, Integer> chunk = queue.snapshot(1, "terrain", ImmersiveChunkQueue.ALL_SECTIONS, true);
		for (int stage = 1; stage <= 4; stage++) {
			check(!chunk.canAdmit(stage, true, false), "Far payload must remain an air shell at stage " + stage);
		}
		check(!chunk.canAdmit(5, false, false), "Pre-position payload cannot be classified or admitted");
		check(chunk.canAdmit(5, true, false), "Pre-position shell reclassifies as far at authoritative position");
		check(!chunk.canAdmit(5, true, true), "Changed spawn can reclassify a pending far shell as near");
		check(chunk.canAdmit(5, true, false), "Changed spawn or radius can release a pending near shell as far");
		check(chunk.canAdmit(6, true, true), "Near terrain admits at stage 6 without a far-ring quota");
		chunk.admitted = true;
		check(chunk.canAdmit(5, true, true), "Late teleport preserves already admitted terrain without rebuilding");
		queue.unload(1);
		check(queue.get(1) == null, "Unloaded spawn cannot satisfy admission readiness");
	}

	private static void farFirstAndEmptyWorlds() {
		for (int nearRadius = 0; nearRadius <= 2; nearRadius++) {
			ImmersiveChunkQueue<String, Integer> queue = queue();
			queue.snapshot(0, "spawn shell", ImmersiveChunkQueue.ALL_SECTIONS, true);
			check(!queue.farTerrainReady(0, 0, nearRadius, 0, true), "Spawn-only idle renderer cannot skip delayed far packets");
			check(!queue.farTerrainReady(0, 0, nearRadius, 1, true), "An unrelated rendered section cannot replace actual far admission");
			int radius = nearRadius + 1;
			for (int z = -radius; z <= radius; z++) {
				for (int x = -radius; x <= radius; x++) {
					if (Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
					check(!queue.farTerrainReady(0, 0, nearRadius, 0, true), "Incomplete empty ring still waits for missing coordinates");
					long key = ((long) x & 0xFFFFFFFFL) | ((long) z << 32);
					ImmersiveChunkQueue.Chunk<String, Integer> chunk = queue.snapshot(key, "empty far shell", ImmersiveChunkQueue.ALL_SECTIONS, true);
					check(!queue.farTerrainReady(0, 0, nearRadius, 0, true), "Received air shell alone does not prove far terrain admission");
					chunk.admitted = true;
				}
			}
			check(queue.farTerrainReady(0, 0, nearRadius, 0, true), "Complete empty first ring progresses at low view distance");
			check(!queue.farTerrainReady(0, 0, nearRadius, 0, false), "Empty terrain still waits for pending renderer work");
			check(queue.farTerrainReady(0, 0, nearRadius, 1, false), "Actual visible far work progresses without waiting for the full world");
			check(!queue.farTerrainReady(100, 100, nearRadius, 0, true), "Spawn shift invalidates the old empty-ring readiness");
		}
	}

	private static void chunkWideUpdates() {
		ImmersiveChunkQueue<String, Integer> queue = queue();
		ImmersiveChunkQueue.Chunk<String, Integer> chunk = queue.snapshot(1, "A", ImmersiveChunkQueue.ALL_SECTIONS, true);
		check(queue.deferChunkUpdate(1, "L1"), "Light delta waits behind the pending snapshot");
		queue.snapshot(1, "partial", section -> section == 4, false);
		List<String> replay = new ArrayList<String>();
		queue.flushUpdates(state -> state.admitted, replay::add);
		check(replay.isEmpty(), "Light remains deferred while the chunk is a shell");
		chunk.admitted = true;
		queue.flushUpdates(state -> state.admitted && !state.nearTerrain, replay::add);
		check(replay.equals(Arrays.asList("L1")), "Section-only replacement preserves chunk-wide light; far admission releases it");
		chunk.nearTerrain = true;
		queue.deferChunkUpdate(1, "obsolete light");
		queue.snapshot(1, "full B", ImmersiveChunkQueue.ALL_SECTIONS, true);
		queue.deferChunkUpdate(1, "L2");
		replay.clear();
		queue.flushUpdates(state -> !state.nearTerrain, replay::add);
		check(replay.isEmpty(), "Near light stays deferred through terrain admission");
		queue.flushUpdates(state -> true, replay::add);
		check(replay.equals(Arrays.asList("L2")), "Full snapshot supersedes old light; stage 7 preserves newer delta order");
		queue.deferChunkUpdate(1, "unloaded light");
		queue.unload(1);
		replay.clear();
		queue.flushUpdates(state -> true, replay::add);
		check(replay.isEmpty(), "Unload discards deferred light along with its chunk generation");
	}

	private static void check(final boolean condition, final String message) {
		assertions++;
		if (!condition) throw new AssertionError(message);
	}
}
