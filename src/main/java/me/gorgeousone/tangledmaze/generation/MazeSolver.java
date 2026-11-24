package me.gorgeousone.tangledmaze.generation;

import me.gorgeousone.tangledmaze.generation.paving.ExitSegment;
import me.gorgeousone.tangledmaze.generation.paving.PathType;
import me.gorgeousone.tangledmaze.util.Direction;
import me.gorgeousone.tangledmaze.util.Vec2;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public abstract class MazeSolver {

	/**
	 * Returns grid cells forming a path between all exits of a maze.
	 */
	public static Set<GridCell> findSolvingPath(GridMap gridMap) {
		Set<GridCell> solutionPath = new HashSet<>();
		List<ExitSegment> exits = gridMap.getExits();

		if (exits.size() < 2) {
			return solutionPath;
		}
		List<GridCell> goals = exits.stream()
				.map(e -> gridMap.getCell(gridMap.getGridPos(e.getEnd())))
				.collect(Collectors.toList());

		GridCell start = goals.remove(0);
		solutionPath = iterativeSearch(gridMap, start, new HashSet<>(goals));
		solutionPath.addAll(goals);

		addExitSegments(solutionPath, exits);
		return solutionPath;
	}

	public static Set<GridCell> findGridSolutions(GridMap map, int count) {
		if (count == 1) {
			return findSolvingPath(map);
		}
		Set<GridCell> solution = new HashSet<>();
		GridAlternatives.routes(map).walk(count, solution::addAll);
		addExitSegments(solution, map.getExits());
		return solution;
	}

	private static void addExitSegments(Set<GridCell> solutionPath, List<ExitSegment> exits) {
		// Exit segments may extend beyond their junctions.
		int i = 0;
		for (ExitSegment exit : exits) {
			--i;
			//create any negative grid pos to prevent hash clash
			solutionPath.add(new GridCell(exit.getMin(), exit.getMax().clone().sub(exit.getMin()), new Vec2(-1, i)));
		}
	}
	
	/** Returns the full-width routes between all exits. */
	public static Set<Vec2> findColumnSolution(MazeMap map) {
		return findColumnSolution(map.getColumnPaths());
	}

	static Set<Vec2> findColumnSolution(ColumnPaths paths) {
		Set<Vec2> solution = new HashSet<>();
		if (paths == null || paths.exits.size() < 2) {
			return solution;
		}

		drawColumnSolution(paths, paths.exits.values(), findRouteFloor(paths), solution);
		return solution;
	}

	public static Set<Vec2> findColumnSolutions(MazeMap map, int count) {
		if (count == 1) {
			return findColumnSolution(map);
		}
		ColumnPaths paths = map.getColumnPaths();
		Set<Vec2> solution = new HashSet<>();
		ColumnPaths.Opening[] openings = paths.exits.values().toArray(new ColumnPaths.Opening[0]);
		columnRoutes(paths).walk(count, route -> {
			Set<Vec2> floor = new HashSet<>();
			for (ColumnPaths.Opening opening : openings) {
				opening.approach.forEach(anchor -> paths.forEachColumn(anchor, floor::add));
			}
			ColumnPaths.Section previous = null;
			for (ColumnPaths.Section section : route) {
				floor.addAll(section.columns);
				if (previous != null) {
					floor.addAll(section.connections.get(previous));
				}
				previous = section;
			}
			drawColumnSolution(paths, Arrays.asList(openings), floor, solution);
		});
		return solution;
	}

	static SolutionRoutes<ColumnPaths.Section> columnRoutes(ColumnPaths paths) {
		if (paths.exits.size() != 2) {
			throw new InvalidLayoutException("Mark exactly two openings to generate multiple solutions.");
		}
		Iterator<ColumnPaths.Opening> openings = paths.exits.values().iterator();
		ColumnPaths.Section start = openings.next().section;
		SolutionRoutes<ColumnPaths.Section> routes = new SolutionRoutes<>(start, openings.next().section);
		Set<ColumnPaths.Section> visited = new HashSet<>();
		Deque<ColumnPaths.Section> pending = new ArrayDeque<>();
		pending.add(start);
		visited.add(start);
		while (!pending.isEmpty()) {
			ColumnPaths.Section section = pending.removeFirst();
			for (ColumnPaths.Section neighbor : section.connections.keySet()) {
				routes.connect(section, neighbor);
				if (visited.add(neighbor)) {
					pending.addLast(neighbor);
				}
			}
		}
		return routes;
	}

	private static void drawColumnSolution(ColumnPaths paths, Collection<ColumnPaths.Opening> openings,
	                                       Set<Vec2> floor, Set<Vec2> solution) {
		Vec2 start = openings.iterator().next().anchor;
		Set<Vec2> goals = openings.stream().map(opening -> opening.anchor)
				.collect(Collectors.toSet());
		Map<Vec2, Vec2> parents = new HashMap<>();
		Deque<Vec2> pending = new ArrayDeque<>();
		Set<Vec2> blocked = new HashSet<>();
		parents.put(start, null);
		pending.add(start);
		// Move the entire passage footprint one block at a time. Only its leading edge needs checking.
		while (!pending.isEmpty() && !goals.isEmpty()) {
			Vec2 anchor = pending.remove();
			goals.remove(anchor);
			for (Direction dir : Direction.CARDINALS) {
				Vec2 delta = dir.getVec2();
				Vec2 next = anchor.clone().add(delta);
				if (parents.containsKey(next) || blocked.contains(next)) {
					continue;
				}
				if (leadingEdgeFits(next, delta, paths.width, floor)) {
					parents.put(next, anchor);
					pending.add(next);
				} else {
					blocked.add(next);
				}
			}
		}

		Set<Vec2> traced = new HashSet<>();
		for (ColumnPaths.Opening opening : openings) {
			if (!parents.containsKey(opening.anchor)) {
				continue;
			}
			solution.addAll(opening.rimColumns);
			for (Vec2 step = opening.anchor; step != null && traced.add(step); step = parents.get(step)) {
				paths.forEachColumn(step, solution::add);
			}
		}
	}

	private static boolean leadingEdgeFits(Vec2 anchor, Vec2 delta, int width, Set<Vec2> floor) {
		int x = anchor.getX() + Math.max(0, delta.getX()) * (width - 1);
		int z = anchor.getZ() + Math.max(0, delta.getZ()) * (width - 1);
		for (int i = 0; i < width; i++) {
			if (!floor.contains(new Vec2(x + Math.abs(delta.getZ()) * i, z + Math.abs(delta.getX()) * i))) {
				return false;
			}
		}
		return true;
	}

	private static Set<Vec2> findRouteFloor(ColumnPaths paths) {
		Set<Vec2> floor = new HashSet<>();
		Set<ColumnPaths.Section> remaining = paths.exits.values().stream().map(opening -> opening.section)
				.collect(Collectors.toSet());
		ColumnPaths.Section start = paths.exits.values().iterator().next().section;
		Map<ColumnPaths.Section, ColumnPaths.Section> parents = new HashMap<>();
		Deque<ColumnPaths.Section> pending = new ArrayDeque<>();
		parents.put(start, null);
		pending.add(start);
		while (!pending.isEmpty() && !remaining.isEmpty()) {
			ColumnPaths.Section section = pending.remove();
			remaining.remove(section);
			for (ColumnPaths.Section next : section.connections.keySet()) {
				if (!parents.containsKey(next)) {
					parents.put(next, section);
					pending.add(next);
				}
			}
		}

		Set<ColumnPaths.Section> solved = new HashSet<>();
		for (ColumnPaths.Opening opening : paths.exits.values()) {
			if (remaining.contains(opening.section)) {
				continue;
			}
			opening.approach.forEach(anchor -> paths.forEachColumn(anchor, floor::add));
			ColumnPaths.Section section = opening.section;
			while (section != null && solved.add(section)) {
				floor.addAll(section.columns);
				ColumnPaths.Section parent = parents.get(section);
				if (parent != null) {
					floor.addAll(section.connections.get(parent));
				}
				section = parent;
			}
		}
		return floor;
	}

	private static Set<GridCell> iterativeSearch(
			GridMap gridMap,
			GridCell start,
			Set<GridCell> goals) {
		Set<GridCell> visited = new HashSet<>();
		Deque<GridCell> unvisited = new ArrayDeque<>();
		Map<GridCell, GridCell> parents = new HashMap<>();
		Map<GridCell, Direction> visitDir = new HashMap<>();
		
		visited.add(start);
		parents.put(start, null);
		
		for (Direction dir : Direction.CARDINALS) {
			GridCell neighbor = gridMap.getCell(start, dir);
			if (gridMap.getPathType(neighbor) == PathType.PAVED) {
				unvisited.add(neighbor);
				parents.put(neighbor, start);
				visitDir.put(neighbor, dir);
			}
		}
		//yeah, explore the entire fucking maze while generating same thing as a path tree
		//idk i think i'm stupid for doing it this way
		while (!unvisited.isEmpty()) {
			GridCell currentCell = unvisited.pop();
			Direction lastDir = visitDir.get(currentCell);
			Direction[] dirs = new Direction[] {lastDir, lastDir.getLeft(), lastDir.getRight()};
			
			for (Direction dir : dirs) {
				GridCell neighbor = gridMap.getCell(currentCell, dir);
				PathType pathType = gridMap.getPathType(neighbor);
				
				if (visited.contains(neighbor) || pathType != PathType.PAVED && pathType != PathType.EXIT) {
					continue;
				}
				unvisited.add(neighbor);
				visited.add(neighbor);
				parents.put(neighbor, currentCell);
				visitDir.put(neighbor, dir);
			}
		}
		Set<GridCell> solutionPath = new HashSet<>();
		
		for (GridCell goal : goals) {
			GridCell currentCell = goal;
			
			while (currentCell != null && !solutionPath.contains(currentCell)) {
				solutionPath.add(currentCell);
				currentCell = parents.get(currentCell);
			}
		}
		return solutionPath;
	}
}
