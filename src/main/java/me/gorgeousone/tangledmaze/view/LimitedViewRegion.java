package me.gorgeousone.tangledmaze.view;

import org.bukkit.Material;

import java.util.Base64;
import java.util.BitSet;
import java.util.UUID;

/** The protected columns and their shared vertical bounds. */
final class LimitedViewRegion {
	final UUID world;
	final int minX, minY, minZ;
	final int maxX, maxY, maxZ;
	final int minPlayerY, maxPlayerY;
	final int radius;
	final Material maskBlock;
	final DiscoveryLayout discovery;
	private final BitSet footprint;

	LimitedViewRegion(UUID world, int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
	                  int minPlayerY, int maxPlayerY, int radius, BitSet footprint, Material maskBlock) {
		this(world, minX, minY, minZ, maxX, maxY, maxZ, minPlayerY, maxPlayerY, radius, footprint, maskBlock, null);
	}

	LimitedViewRegion(UUID world, int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
	                  int minPlayerY, int maxPlayerY, int radius, BitSet footprint, Material maskBlock,
	                  DiscoveryLayout discovery) {
		if (minX > maxX || minY > maxY || minZ > maxZ || minPlayerY > maxPlayerY || radius < 1 || radius > DiscoveryLayout.MODE || (radius == DiscoveryLayout.MODE) != (discovery != null)) {
			throw new IllegalArgumentException("Invalid limited-view region");
		}
		if (footprint != null && (footprint.isEmpty() || footprint.length() >
				((long) maxX - minX + 1) * ((long) maxZ - minZ + 1))) {
			throw new IllegalArgumentException("Invalid limited-view footprint");
		}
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

	boolean contains(int x, int y, int z) {
		return y >= minY && y <= maxY && containsColumn(x, z);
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
			return y >= region.minY && y <= region.maxY && containsColumn(x, z);
		}

		boolean containsColumn(int x, int z) {
			return region.containsColumn(x, z) && (visible == null || !visible.get(region.index(x, z)))
					&& (region.discovery == null || !region.discovery.isExteriorWall(region, x, z));
		}

		boolean hasHiddenColumns(int chunkX, int chunkZ) {
			if ((visible == null || visible.isEmpty()) && region.discovery == null) {
				return true;
			}
			int startX = chunkX << 4;
			int startZ = chunkZ << 4;
			for (int x = Math.max(startX, region.minX); x <= Math.min(startX + 15, region.maxX); x++) {
				for (int z = Math.max(startZ, region.minZ); z <= Math.min(startZ + 15, region.maxZ); z++) {
					if (containsColumn(x, z)) {
						return true;
					}
				}
			}
			return false;
		}
	}
}
