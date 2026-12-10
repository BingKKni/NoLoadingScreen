package io.github.bingkkni.noloadingscreen.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.BooleanSupplier;

/** Read-only Anvil (.mca/.mcc) chunk prefetching and spiral coordinate packing (Java 8 compatible). */
public final class AnvilRegionReader {
	private static final int SECTOR_BYTES = 4096;
	private static final int CHUNK_HEADER_BYTES = 5;
	private static final int EXTERNAL_STREAM_FLAG = 0x80;

	public static final class RawChunk {
		public final int compressionId;
		public final byte[] compressedBytes;

		public RawChunk(final int compressionId, final byte[] compressedBytes) {
			this.compressionId = compressionId;
			this.compressedBytes = compressedBytes;
		}
	}

	public static final class RegionBatch {
		public final int regionX;
		public final int regionZ;
		public final int[] spiralIndices;

		RegionBatch(final int regionX, final int regionZ, final int[] spiralIndices) {
			this.regionX = regionX;
			this.regionZ = regionZ;
			this.spiralIndices = spiralIndices;
		}
	}

	private AnvilRegionReader() {}

	public static long packKey(final int x, final int z) {
		return ((long) x & 0xFFFFFFFFL) | (((long) z & 0xFFFFFFFFL) << 32);
	}

	public static int unpackX(final long packed) {
		return (int) packed;
	}

	public static int unpackZ(final long packed) {
		return (int) (packed >>> 32);
	}

	/** Generates chunk keys outward in a square spiral starting at the center chunk. */
	public static long[] spiralChunks(final int centerX, final int centerZ, final int radius) {
		int side = 2 * radius + 1;
		long[] ordered = new long[side * side];
		int idx = 0;
		ordered[idx++] = packKey(centerX, centerZ);
		for (int r = 1; r <= radius; r++) {
			for (int dx = -r; dx <= r; dx++) {
				ordered[idx++] = packKey(centerX + dx, centerZ - r);
			}
			for (int dz = -r + 1; dz <= r; dz++) {
				ordered[idx++] = packKey(centerX + r, centerZ + dz);
			}
			for (int dx = r - 1; dx >= -r; dx--) {
				ordered[idx++] = packKey(centerX + dx, centerZ + r);
			}
			for (int dz = r - 1; dz >= -r + 1; dz--) {
				ordered[idx++] = packKey(centerX - r, centerZ + dz);
			}
		}
		return ordered;
	}

	/** Groups spiral indices by region file while preserving first-seen region order (spawn region first). */
	public static List<RegionBatch> groupByRegion(final long[] spiralKeys) {
		Map<Long, List<Integer>> grouped = new LinkedHashMap<Long, List<Integer>>();
		for (int i = 0; i < spiralKeys.length; i++) {
			long key = spiralKeys[i];
			long regionKey = packKey(unpackX(key) >> 5, unpackZ(key) >> 5);
			List<Integer> list = grouped.get(Long.valueOf(regionKey));
			if (list == null) {
				list = new ArrayList<Integer>();
				grouped.put(Long.valueOf(regionKey), list);
			}
			list.add(Integer.valueOf(i));
		}
		List<RegionBatch> batches = new ArrayList<RegionBatch>(grouped.size());
		for (Map.Entry<Long, List<Integer>> entry : grouped.entrySet()) {
			long regionKey = entry.getKey().longValue();
			List<Integer> list = entry.getValue();
			int[] indices = new int[list.size()];
			for (int i = 0; i < list.size(); i++) {
				indices[i] = list.get(i).intValue();
			}
			batches.add(new RegionBatch(unpackX(regionKey), unpackZ(regionKey), indices));
		}
		return batches;
	}

	/**
	 * Reads compressed chunk payloads strictly read-only, closing the FileChannel immediately
	 * on exit, and publishes each chunk into {@code out} as soon as it is read.
	 */
	public static void readRegionBatch(
		final Path regionDir,
		final RegionBatch batch,
		final long[] spiralKeys,
		final AtomicReferenceArray<RawChunk> out,
		final BooleanSupplier cancelled,
		final Object signal
	) {
		if (batch.spiralIndices.length == 0 || cancelled.getAsBoolean()) return;

		Path regionFile = regionDir.resolve("r." + batch.regionX + "." + batch.regionZ + ".mca");
		if (!Files.isRegularFile(regionFile)) return;

		try (FileChannel channel = FileChannel.open(regionFile, StandardOpenOption.READ)) {
			long fileSize = channel.size();
			if (fileSize < SECTOR_BYTES) return;

			ByteBuffer header = ByteBuffer.allocate(SECTOR_BYTES);
			if (!readFully(channel, header, 0L)) return;
			header.flip();

			ByteBuffer chunkHeader = ByteBuffer.allocate(CHUNK_HEADER_BYTES);
			for (int i = 0; i < batch.spiralIndices.length; i++) {
				if (cancelled.getAsBoolean()) break;
				int spiralIdx = batch.spiralIndices[i];
				if (out.get(spiralIdx) != null) continue;

				long key = spiralKeys[spiralIdx];
				int chunkX = unpackX(key);
				int chunkZ = unpackZ(key);
				int localX = chunkX & 31;
				int localZ = chunkZ & 31;
				int entry = header.getInt((localX + localZ * 32) * 4);
				if (entry == 0) continue;

				int sectorOffset = entry >>> 8;
				int sectorCount = entry & 0xFF;
				if (sectorOffset < 2 || sectorCount <= 0) continue;

				long byteOffset = (long) sectorOffset * SECTOR_BYTES;
				if (byteOffset + CHUNK_HEADER_BYTES > fileSize) continue;

				chunkHeader.clear();
				if (!readFully(channel, chunkHeader, byteOffset)) continue;
				chunkHeader.flip();

				int length = chunkHeader.getInt();
				byte versionByte = chunkHeader.get();
				boolean external = (versionByte & EXTERNAL_STREAM_FLAG) != 0;
				int compressionId = versionByte & ~EXTERNAL_STREAM_FLAG;

				RawChunk parsed = null;
				if (external) {
					Path extFile = regionDir.resolve("c." + chunkX + "." + chunkZ + ".mcc");
					if (Files.isRegularFile(extFile)) {
						byte[] extBytes = Files.readAllBytes(extFile);
						if (extBytes.length > 0) {
							parsed = new RawChunk(compressionId, extBytes);
						}
					}
				} else {
					int payloadLen = length - 1;
					long maxLen = Math.min(
						(long) sectorCount * SECTOR_BYTES - CHUNK_HEADER_BYTES,
						fileSize - (byteOffset + CHUNK_HEADER_BYTES)
					);
					if (payloadLen > 0 && payloadLen <= maxLen) {
						ByteBuffer payload = ByteBuffer.allocate(payloadLen);
						if (readFully(channel, payload, byteOffset + CHUNK_HEADER_BYTES)) {
							parsed = new RawChunk(compressionId, payload.array());
						}
					}
				}

				if (parsed != null && !cancelled.getAsBoolean()) {
					out.set(spiralIdx, parsed);
					if (signal != null) {
						synchronized (signal) {
							signal.notifyAll();
						}
					}
				}
			}
		} catch (IOException e) {
			NoLoadingScreen.LOGGER.debug("[preload] failed to read region r.{}.{}.mca", batch.regionX, batch.regionZ, e);
		}
	}

	private static boolean readFully(final FileChannel channel, final ByteBuffer buffer, final long position) throws IOException {
		long offset = position;
		while (buffer.hasRemaining()) {
			int read = channel.read(buffer, offset);
			if (read < 0) return false;
			offset += read;
		}
		return true;
	}
}
