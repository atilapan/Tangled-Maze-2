package me.gorgeousone.tangledmaze.view;

import java.util.BitSet;
import java.util.UUID;

/** A resumable set of newly discovered blocks for one recipient. */
final class DiscoveryRefresh {
	final UUID player;
	final LimitedViewRegion region;
	private BitSet columns;
	private BitSet remaining;
	private int column = -1;
	private int x, y, z;

	DiscoveryRefresh(UUID player, LimitedViewRegion region, BitSet columns, int chunkX, int chunkZ) {
		this.player = player;
		this.region = region;
		this.remaining = columns;
		this.columns = new BitSet();
		int startX = chunkX << 4;
		int startZ = chunkZ << 4;
		for (int z = Math.max(startZ, region.minZ); z <= Math.min(startZ + 15, region.maxZ); z++) {
			for (int x = Math.max(startX, region.minX); x <= Math.min(startX + 15, region.maxX); x++) {
				int index = region.discovery.index(x, z);
				if (columns.get(index)) {
					this.columns.set(index);
				}
			}
		}
		columns.andNot(this.columns);
		nextColumn();
	}

	boolean hasMore() {
		return column >= 0;
	}

	int x() {
		return x;
	}

	int y() {
		return y;
	}

	int z() {
		return z;
	}

	void advance() {
		if (y < region.maxY) {
			y++;
		} else {
			nextColumn();
		}
	}

	void nextColumn() {
		while ((column = nextIndex()) >= 0) {
			x = region.discovery.x(column);
			z = region.discovery.z(column);
			if (region.containsColumn(x, z) && !region.isExteriorWall(x, z)) {
				y = region.lowestMaskedY(x, z);
				if (y <= region.maxY) {
					return;
				}
			}
		}
	}

	private int nextIndex() {
		int next = columns.nextSetBit(column + 1);
		if (next < 0 && remaining != null) {
			columns = remaining;
			remaining = null;
			return columns.nextSetBit(0);
		}
		return next;
	}
}
