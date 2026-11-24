package me.gorgeousone.tangledmaze.view;

import me.gorgeousone.tangledmaze.clip.Clip;
import org.bukkit.Material;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** The protected columns and their vertical bounds. */
final class LimitedViewRegion {
	final UUID world;
	final int minX, minY, minZ;
	final int maxX, maxY, maxZ;
	final int minPlayerY, maxPlayerY;
	final int radius;
	final Material maskBlock;
	final DiscoveryLayout discovery;
	private final BitSet footprint;
	private final BitSet exteriorWalls;
	// Captured and decoded profiles are immutable after publication.
	final int[] columnMinY;

	LimitedViewRegion(UUID world, int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
	                  int minPlayerY, int maxPlayerY, int radius, BitSet footprint, Material maskBlock) {
		this(world, minX, minY, minZ, maxX, maxY, maxZ, minPlayerY, maxPlayerY, radius, footprint, maskBlock, null);
	}

	LimitedViewRegion(UUID world, int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
	                  int minPlayerY, int maxPlayerY, int radius, BitSet footprint, Material maskBlock,
	                  DiscoveryLayout discovery) {
		this(world, minX, minY, minZ, maxX, maxY, maxZ, minPlayerY, maxPlayerY, radius, footprint, maskBlock, discovery, null);
	}

	LimitedViewRegion(UUID world, int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
	                  int minPlayerY, int maxPlayerY, int radius, BitSet footprint, Material maskBlock,
	                  DiscoveryLayout discovery, int[] columnMinY) {
		if (minX > maxX || minY > maxY || minZ > maxZ || minPlayerY > maxPlayerY || radius < 1 || radius > DiscoveryLayout.MODE || (radius == DiscoveryLayout.MODE) != (discovery != null)) {
			throw new IllegalArgumentException("Invalid limited-view region");
		}
		if (footprint != null && (footprint.isEmpty() || footprint.length() >
				((long) maxX - minX + 1) * ((long) maxZ - minZ + 1))) {
			throw new IllegalArgumentException("Invalid limited-view footprint");
		}
		if (columnMinY != null && columnMinY.length != ((long) maxX - minX + 1) * ((long) maxZ - minZ + 1)) {
			throw new IllegalArgumentException("Invalid limited-view floor profile");
		}
		this.columnMinY = columnMinY;
		this.footprint = footprint == null ? null : (BitSet) footprint.clone();
		this.world = world;
		this.minX = minX;
		this.minY = minY;
		this.minZ = minZ;
		this.maxX = maxX;
		this.maxY = maxY;
		this.maxZ = maxZ;
		this.minPlayerY = minPlayerY;
		this.maxPlayerY = maxPlayerY;
		this.radius = radius;
		this.maskBlock = maskBlock;
		this.discovery = discovery;
		this.exteriorWalls = discovery == null ? new BitSet() : discovery.exteriorWalls(this);
	}

	String key() {
		return world + "_" + minX + "_" + minZ + "_" + maxX + "_" + maxZ;
	}

	BitSet copyFootprint() {
		return footprint == null ? null : (BitSet) footprint.clone();
	}

	String encodeFootprint() {
		return footprint == null ? null : Base64.getEncoder().encodeToString(footprint.toByteArray());
	}

	static BitSet decodeFootprint(String encoded) {
		return encoded == null ? null : BitSet.valueOf(Base64.getDecoder().decode(encoded));
	}

	boolean hasFloorProfile() {
		return columnMinY != null;
	}

	LimitedViewRegion withFloorProfile(int[] floors) {
		return new LimitedViewRegion(world, minX, minY, minZ, maxX, maxY, maxZ, minPlayerY, maxPlayerY,
				radius, footprint, maskBlock, discovery, floors);
	}

	static int[] captureFloorProfile(Clip maze, int minX, int minZ, int maxX, int maxZ) {
		int width = maxX - minX + 1;
		int[] floors = new int[Math.multiplyExact(width, maxZ - minZ + 1)];
		Arrays.fill(floors, Integer.MAX_VALUE);
		maze.getFill().forEach((point, y) -> floors[(point.getZ() - minZ) * width + point.getX() - minX] = y + 1);
		return floors;
	}

	String encodeFloorProfile() throws IOException {
		if (columnMinY == null) {
			return null;
		}
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream data = new DataOutputStream(new GZIPOutputStream(bytes))) {
			for (int height : columnMinY) {
				data.writeInt(height);
			}
		}
		return Base64.getEncoder().encodeToString(bytes.toByteArray());
	}

	static int[] decodeFloorProfile(String encoded, int width, int depth) throws IOException {
		if (encoded == null) {
			return null;
		}
		int[] floors = new int[Math.multiplyExact(width, depth)];
		byte[] bytes = Base64.getDecoder().decode(encoded);
		try (DataInputStream data = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes)))) {
			for (int index = 0; index < floors.length; index++) {
				floors[index] = data.readInt();
			}
			if (data.read() != -1) {
				throw new IOException("Unexpected limited-view floor data");
			}
		}
		return floors;
	}

	int lowestMaskedY(int x, int z) {
		if (columnMinY != null) {
			return Math.max(minY, columnMinY[index(x, z)]);
		}
		return discovery == null ? minY : Math.max(minY, discovery.lowestMaskedY(x, z));
	}

	boolean contains(int x, int y, int z) {
		return y >= minY && y <= maxY && containsColumn(x, z) && y >= lowestMaskedY(x, z);
	}

	boolean containsColumn(int x, int z) {
		return x >= minX && x <= maxX && z >= minZ && z <= maxZ
				&& (footprint == null || footprint.get(index(x, z)));
	}

	boolean intersects(int chunkX, int chunkZ) {
		int lowX = Math.max(minX, chunkX << 4);
		int lowZ = Math.max(minZ, chunkZ << 4);
		int highX = Math.min(maxX, (chunkX << 4) + 15);
		int highZ = Math.min(maxZ, (chunkZ << 4) + 15);
		if (lowX > highX || lowZ > highZ) {
			return false;
		}
		if (footprint == null) {
			return true;
		}
		for (int z = lowZ; z <= highZ; z++) {
			int next = footprint.nextSetBit(index(lowX, z));
			if (next >= 0 && next <= index(highX, z)) {
				return true;
			}
		}
		return false;
	}

	boolean isExteriorWall(int x, int z) {
		return exteriorWalls.get(index(x, z));
	}

	private int index(int x, int z) {
		return (z - minZ) * (maxX - minX + 1) + x - minX;
	}

	boolean reveals(LimitedViewPosition viewer, int chunkX, int chunkZ) {
		if (viewer == null || !world.equals(viewer.world)) {
			return false;
		}
		return viewer.bypass || (discovery == null && !viewer.spectator && viewer.y >= minPlayerY && viewer.y <= maxPlayerY
				&& Math.abs(chunkX - viewer.chunkX) <= radius && Math.abs(chunkZ - viewer.chunkZ) <= radius);
	}

	boolean overlaps(LimitedViewRegion other) {
		int lowX = Math.max(minX, other.minX);
		int lowZ = Math.max(minZ, other.minZ);
		int highX = Math.min(maxX, other.maxX);
		int highZ = Math.min(maxZ, other.maxZ);
		if (!world.equals(other.world) || minY > other.maxY || maxY < other.minY || lowX > highX || lowZ > highZ) {
			return false;
		}
		if (footprint == null && other.footprint == null) {
			return true;
		}
		for (int z = lowZ; z <= highZ; z++) {
			for (int x = lowX; x <= highX; x++) {
				if (containsColumn(x, z) && other.containsColumn(x, z)) {
					return true;
				}
			}
		}
		return false;
	}

	static final class Mask {
		final LimitedViewRegion region;
		private final BitSet visible;

		Mask(LimitedViewRegion region, BitSet visible) {
			this.region = region;
			this.visible = visible;
		}

		boolean contains(int x, int y, int z) {
			return y >= region.minY && y <= region.maxY && containsColumn(x, z) && y >= region.lowestMaskedY(x, z);
		}

		boolean containsColumn(int x, int z) {
			return region.containsColumn(x, z) && (visible == null || !visible.get(region.index(x, z)))
					&& !region.isExteriorWall(x, z);
		}

		boolean hasHiddenColumns(int chunkX, int chunkZ) {
			if ((visible == null || visible.isEmpty()) && region.discovery == null && (region.footprint != null || !region.hasFloorProfile())) {
				return true;
			}
			int startX = chunkX << 4;
			int startZ = chunkZ << 4;
			for (int x = Math.max(startX, region.minX); x <= Math.min(startX + 15, region.maxX); x++) {
				for (int z = Math.max(startZ, region.minZ); z <= Math.min(startZ + 15, region.maxZ); z++) {
					if (containsColumn(x, z) && region.lowestMaskedY(x, z) <= region.maxY) {
						return true;
					}
				}
			}
			return false;
		}
	}
}
