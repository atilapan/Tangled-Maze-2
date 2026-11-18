package me.gorgeousone.tangledmaze.generation.generator;

import me.gorgeousone.tangledmaze.generation.AreaType;
import me.gorgeousone.tangledmaze.generation.BlockCollection;
import me.gorgeousone.tangledmaze.generation.MazeMap;
import me.gorgeousone.tangledmaze.maze.MazePart;
import me.gorgeousone.tangledmaze.maze.MazeProperty;
import me.gorgeousone.tangledmaze.maze.MazeSettings;
import me.gorgeousone.tangledmaze.util.Direction;
import me.gorgeousone.tangledmaze.util.Vec2;

import java.util.HashMap;
import java.util.Map;

public final class ColumnBlockGen {
	private ColumnBlockGen() {}

	public static BlockCollection generate(MazeMap map, MazeSettings settings, MazePart part, boolean hollow) {
		BlockCollection blocks = new BlockCollection();
		Vec2 min = map.getMin();
		Vec2 max = map.getMax();
		int wallHeight = map.getColumnWallHeight();
		int roofWidth = settings.getValue(MazeProperty.ROOF_WIDTH);
		boolean hollowWalls = hollow && wallHeight > 2 && settings.getValue(MazeProperty.WALL_WIDTH) > 2;
		Map<Vec2, Integer> tops = new HashMap<>();

		if (part != MazePart.FLOOR) {
			for (int x = min.getX(); x < max.getX(); x++) {
				for (int z = min.getZ(); z < max.getZ(); z++) {
					if (map.getType(x, z) != null) {
						tops.put(new Vec2(x, z), wallTop(map, x, z, wallHeight));
					}
				}
			}
		}
		for (int x = min.getX(); x < max.getX(); x++) {
			for (int z = min.getZ(); z < max.getZ(); z++) {
				AreaType type = map.getType(x, z);
				if (type == null) {
					continue;
				}
				switch (part) {
					case WALLS:
						if (type == AreaType.WALL) {
							addWall(blocks, map, tops, x, z, hollowWalls);
						}
						break;
					case FLOOR:
						FloorGen.addFloorColumn(blocks, map, x, z);
						break;
					case ROOF:
						addRoof(blocks, tops, x, z, roofWidth);
						break;
				}
			}
		}
		return blocks;
	}

	private static int wallTop(MazeMap map, int x, int z, int height) {
		int top = map.getY(x, z) + height;
		for (Direction direction : Direction.values()) {
			Vec2 neighbor = new Vec2(x + direction.getX(), z + direction.getZ());
			if (map.getType(neighbor) != null) {
				top = Math.max(top, map.getY(neighbor) + 2);
			}
		}
		return top;
	}

	private static void addWall(BlockCollection blocks, MazeMap map, Map<Vec2, Integer> tops,
	                            int x, int z, boolean hollow) {
		int floor = map.getY(x, z);
		int top = tops.get(new Vec2(x, z));
		int cavityStart = floor + 2;
		int cavityEnd = top;
		if (hollow) {
			for (Direction direction : Direction.values()) {
				Vec2 neighbor = new Vec2(x + direction.getX(), z + direction.getZ());
				if (map.getType(neighbor) != AreaType.WALL) {
					cavityEnd = cavityStart;
					break;
				}
				cavityStart = Math.max(cavityStart, map.getY(neighbor) + 2);
				cavityEnd = Math.min(cavityEnd, tops.get(neighbor));
			}
		}
		for (int y = floor + 1; y <= top; y++) {
			if (!hollow || y < cavityStart || y >= cavityEnd) {
				blocks.addBlock(x, y, z);
			}
		}
	}

	private static void addRoof(BlockCollection blocks, Map<Vec2, Integer> tops, int x, int z, int thickness) {
		int base = tops.get(new Vec2(x, z)) + 1;
		int highestNeighbor = base;
		for (Direction direction : Direction.values()) {
			Vec2 neighbor = new Vec2(x + direction.getX(), z + direction.getZ());
			highestNeighbor = Math.max(highestNeighbor, tops.getOrDefault(neighbor, base - 1) + 1);
		}
		for (int y = base; y < highestNeighbor + thickness; y++) {
			blocks.addBlock(x, y, z);
		}
	}
}
