package me.gorgeousone.tangledmaze.generation;

import me.gorgeousone.tangledmaze.generation.paving.PathType;
import me.gorgeousone.tangledmaze.util.Direction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Opens full-width connections between existing grid junctions. */
final class GridAlternatives {
	private static final int MAX_ORDERS = 8;

	private GridAlternatives() {}

	static void carve(GridMap grid, int requested, int seed, boolean preferSeparation) {
		List<GridCell> candidates = new ArrayList<>();
		for (int x = 0; x < grid.getWidth(); x++) {
			for (int z = 0; z < grid.getHeight(); z++) {
				if ((x & 1) != (z & 1) && grid.getPathType(x, z) == PathType.FREE) {
					candidates.add(grid.getCell(x, z));
				}
			}
		}
		Random random = seed == 0 ? new Random() : new Random(seed);
		for (int attempt = 0; ; attempt++) {
			SolutionRoutes<GridCell> routes = routes(grid);
			routes.begin(requested);
			Collections.shuffle(candidates, random);
			if (requested == 2 && preferSeparation) {
				routes.prioritizeSeparation(candidates, gap -> grid.getCell(gap, axis(gap)),
						gap -> grid.getCell(gap, axis(gap).getOpposite()), 2);
			}
			List<GridCell> paved = new ArrayList<>();
			tryOrder(grid, requested, routes, candidates, paved);
			if (routes.reached(requested)) {
				return;
			}
			paved.forEach(gap -> grid.setPathType(gap, PathType.FREE));
			if (paved.isEmpty() || attempt + 1 == MAX_ORDERS) {
				routes.require(requested);
			}
		}
	}

	private static void tryOrder(GridMap grid, int requested, SolutionRoutes<GridCell> routes,
	                             List<GridCell> candidates, List<GridCell> paved) {
		for (GridCell gap : candidates) {
			if (routes.reached(requested)) {
				break;
			}
			Direction axis = axis(gap);
			GridCell a = grid.getCell(gap, axis);
			GridCell b = grid.getCell(gap, axis.getOpposite());
			if (isOpen(grid, a) && isOpen(grid, b) && !isOpen(grid, grid.getCell(gap, axis.getLeft()))
					&& !isOpen(grid, grid.getCell(gap, axis.getRight()))) {
				routes.tryOpening(a, b, requested, () -> {
					grid.setPathType(gap, PathType.PAVED);
					paved.add(gap);
					return true;
				});
			}
		}
	}

	private static Direction axis(GridCell gap) {
		return (gap.getGridPos().getX() & 1) == 1 ? Direction.EAST : Direction.SOUTH;
	}

	static SolutionRoutes<GridCell> routes(GridMap grid) {
		List<GridCell> starts = grid.getPathStarts();
		if (starts.size() != 2) {
			throw new InvalidLayoutException("Both openings must reach the maze grid.");
		}
		SolutionRoutes<GridCell> routes = new SolutionRoutes<>(starts.get(0), starts.get(1));
		for (int x = 0; x < grid.getWidth(); x++) {
			for (int z = 0; z < grid.getHeight(); z++) {
				GridCell cell = grid.getCell(x, z);
				if (!isOpen(grid, cell)) {
					continue;
				}
				GridCell east = grid.getCell(x + 1, z);
				GridCell south = grid.getCell(x, z + 1);
				if (isOpen(grid, east)) {
					routes.connect(cell, east);
				}
				if (isOpen(grid, south)) {
					routes.connect(cell, south);
				}
			}
		}
		return routes;
	}

	private static boolean isOpen(GridMap grid, GridCell cell) {
		PathType type = cell == null ? null : grid.getPathType(cell);
		return type == PathType.PAVED || type == PathType.EXIT || type == PathType.ROOM;
	}
}
