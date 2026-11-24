package me.gorgeousone.tangledmaze.generation;

import me.gorgeousone.tangledmaze.maze.MazeProperty;
import me.gorgeousone.tangledmaze.maze.MazeSettings;
import me.gorgeousone.tangledmaze.util.Vec2;
import me.gorgeousone.tangledmaze.util.VersionUtil;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SolutionRoutesTest {
	@Test
	void buildsAnExactRouteCountOnTheGrid() {
		boolean legacy = VersionUtil.IS_LEGACY_SERVER;
		VersionUtil.IS_LEGACY_SERVER = true;
		try {
			MazeSettings settings = new MazeSettings();
			settings.setValue(MazeProperty.SEED, 1024);
			settings.setValue(MazeProperty.WALL_WIDTH, 3);
			settings.setValue(MazeProperty.PATH_WIDTH, 3);
			settings.setValue(MazeProperty.SOLUTIONS, 5);
			MazeMap map = new MazeMap(null, new Vec2(0, 0), new Vec2(60, 60), 63);
			map.setType(map.getMin(), map.getMax(), AreaType.WALL);
			map.setType(new Vec2(1, 1), new Vec2(60, 60), AreaType.FREE);
			MazeMapFactory.createPaths(map, Arrays.asList(new Vec2(0, 29), new Vec2(60, 29)), settings, 63);

			GridMap grid = map.getPathMap();
			assertEquals(5, GridAlternatives.routes(grid).walk(6, route -> {}));
			Set<GridCell> solution = MazeSolver.findGridSolutions(grid, 5);
			assertTrue(solution.containsAll(grid.getPathStarts()));
			assertTrue(solution.size() > MazeSolver.findSolvingPath(grid).size());
		} finally {
			VersionUtil.IS_LEGACY_SERVER = legacy;
		}
	}

	@Test
	void ranksLongSeparateLegsAheadOfAnEarlyRejoin() {
		SolutionRoutes<Integer> routes = new SolutionRoutes<>(0, 8);
		for (int i = 0; i < 8; i++) {
			routes.connect(i, i + 1);
		}
		routes.connect(1, 9);
		routes.connect(9, 10);
		routes.connect(7, 11);
		routes.connect(11, 12);
		routes.begin(2);

		Integer[] shortcut = {2, 4};
		Integer[] longer = {10, 12};
		List<Integer[]> candidates = new ArrayList<>(Arrays.asList(shortcut, longer));
		routes.prioritizeSeparation(candidates, opening -> opening[0], opening -> opening[1], 1);
		assertTrue(candidates.get(0) == longer);
		routes.tryOpening(10, 12, 2, () -> true);
		routes.require(2);
	}

	@Test
	void rejectsAnUnreachableCountWithoutOpeningUnrelatedLoops() {
		SolutionRoutes<Integer> routes = new SolutionRoutes<>(0, 2);
		routes.connect(0, 1);
		routes.connect(1, 2);
		routes.connect(1, 3);
		routes.connect(3, 4);
		routes.begin(2);
		routes.tryOpening(1, 4, 2, () -> {
			throw new AssertionError("An unrelated loop should stay closed");
		});
		assertThrows(InvalidLayoutException.class, () -> routes.require(2));
		assertEquals(1, routes.walk(3, route -> {}));
	}
}
