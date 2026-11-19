package me.gorgeousone.tangledmaze.view;

import me.gorgeousone.tangledmaze.generation.GridCell;
import me.gorgeousone.tangledmaze.generation.GridMap;
import me.gorgeousone.tangledmaze.generation.MazeMap;
import me.gorgeousone.tangledmaze.generation.paving.Room;
import me.gorgeousone.tangledmaze.util.Direction;
import me.gorgeousone.tangledmaze.util.Vec2;

import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The sector that owns each passage column and its directly connected sectors. */
final class SectorTopology {
	private final int[] owners;
	private final List<List<Integer>> columns;
	private final List<Set<Integer>> neighbors;

	SectorTopology(int width, int depth, int[] owners) {
		this.owners = owners;
		columns = new ArrayList<>();
		neighbors = new ArrayList<>();
		for (int cell = 0; cell < owners.length; cell++) {
			int sector = owners[cell];
			if (sector < 0) {
				continue;
			}
			if (sector >= owners.length) {
				throw new IllegalArgumentException("Invalid discovery sector.");
			}
			while (columns.size() <= sector) {
				columns.add(new ArrayList<>());
				neighbors.add(new LinkedHashSet<>());
			}
			columns.get(sector).add(cell);
		}
		for (int cell = 0; cell < owners.length; cell++) {
			if (cell % width + 1 < width) {
				connect(cell, cell + 1);
			}
			if (cell / width + 1 < depth) {
				connect(cell, cell + width);
			}
		}
	}

	static SectorTopology capture(MazeMap map, int[] floor) {
		GridMap grid = map.getPathMap();
		if (!map.hasColumnLayout() && grid == null) {
			return null;
		}
		Vec2 min = map.getMin();
		Vec2 max = map.getMax();
		int width = max.getX() - min.getX();
		int depth = max.getZ() - min.getZ();
		List<Collection<Vec2>> seeds = map.hasColumnLayout() ? map.getThetaSectors() : gridSectors(grid);
		int[] owners = new int[floor.length];
		Arrays.fill(owners, -1);
		ArrayDeque<Integer> border = new ArrayDeque<>();
		int count = 0;
		for (Collection<Vec2> group : seeds) {
			int before = border.size();
			for (Vec2 loc : group) {
				if (!map.contains(loc)) {
					continue;
				}
				int index = (loc.getZ() - min.getZ()) * width + loc.getX() - min.getX();
				if (floor[index] != DiscoveryLayout.SOLID && owners[index] < 0) {
					owners[index] = count;
					border.addLast(index);
				}
			}
			if (before != border.size()) {
				count++;
			}
		}
		fillPassages(width, depth, floor, owners, border);
		for (int index = 0; index < floor.length; index++) {
			if (floor[index] != DiscoveryLayout.SOLID && owners[index] < 0) {
				owners[index] = count++;
				border.addLast(index);
				fillPassages(width, depth, floor, owners, border);
			}
		}
		return new SectorTopology(width, depth, owners);
	}

	private static List<Collection<Vec2>> gridSectors(GridMap grid) {
		List<Collection<Vec2>> seeds = new ArrayList<>();
		Set<Vec2> rooms = new LinkedHashSet<>();
		for (Room room : grid.getRooms()) {
			List<Vec2> columns = new ArrayList<>();
			for (Vec2 cell : room.getPathCells()) {
				rooms.add(cell);
				addColumns(columns, grid.getCell(cell));
			}
			seeds.add(columns);
		}
		for (int x = 0; x < grid.getWidth(); x += 2) {
			for (int z = 0; z < grid.getHeight(); z += 2) {
				if (!rooms.contains(new Vec2(x, z))) {
					List<Vec2> columns = new ArrayList<>();
					addColumns(columns, grid.getCell(x, z));
					seeds.add(columns);
				}
			}
		}
		return seeds;
	}

	private static void addColumns(Collection<Vec2> columns, GridCell cell) {
		Vec2 min = cell.getMin();
		Vec2 max = cell.getMax();
		for (int z = min.getZ(); z < max.getZ(); z++) {
			for (int x = min.getX(); x < max.getX(); x++) {
				columns.add(new Vec2(x, z));
			}
		}
	}

	private static void fillPassages(int width, int depth, int[] floor, int[] owners, ArrayDeque<Integer> border) {
		while (!border.isEmpty()) {
			int cell = border.removeFirst();
			int x = cell % width;
			int z = cell / width;
			for (Direction direction : Direction.CARDINALS) {
				int nextX = x + direction.getX();
				int nextZ = z + direction.getZ();
				if (nextX < 0 || nextX >= width || nextZ < 0 || nextZ >= depth) {
					continue;
				}
				int next = nextZ * width + nextX;
				if (floor[next] != DiscoveryLayout.SOLID && owners[next] < 0) {
					owners[next] = owners[cell];
					border.addLast(next);
				}
			}
		}
	}

	private void connect(int a, int b) {
		int first = owners[a];
		int second = owners[b];
		if (first >= 0 && second >= 0 && first != second) {
			neighbors.get(first).add(second);
			neighbors.get(second).add(first);
		}
	}

	int owner(int column) {
		return column < 0 ? -1 : owners[column];
	}

	BitSet revealFrom(int column, boolean includeNeighbors) {
		BitSet result = new BitSet();
		int sector = owner(column);
		if (sector < 0) {
			return result;
		}
		BitSet revealedSectors = new BitSet(columns.size());
		revealedSectors.set(sector);
		if (includeNeighbors) {
			for (int neighbor : neighbors.get(sector)) {
				revealedSectors.set(neighbor);
				neighbors.get(neighbor).forEach(revealedSectors::set);
			}
		}
		for (int current = revealedSectors.nextSetBit(0); current >= 0; current = revealedSectors.nextSetBit(current + 1)) {
			columns.get(current).forEach(result::set);
		}
		return result;
	}


	void write(DataOutputStream output) throws IOException {
		for (int owner : owners) {
			output.writeInt(owner);
		}
	}
}
