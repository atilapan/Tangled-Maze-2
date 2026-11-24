package me.gorgeousone.tangledmaze.generation;

import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.clip.ClipActionFactory;
import me.gorgeousone.tangledmaze.generation.generator.ColumnBlockGen;
import me.gorgeousone.tangledmaze.maze.MazePart;
import me.gorgeousone.tangledmaze.maze.MazeProperty;
import me.gorgeousone.tangledmaze.maze.MazeSettings;
import me.gorgeousone.tangledmaze.maze.MazeType;
import me.gorgeousone.tangledmaze.util.Direction;
import me.gorgeousone.tangledmaze.util.Vec2;
import me.gorgeousone.tangledmaze.util.VersionUtil;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThetaLayoutTest {
	@Test
	void twoThetaSolutionsStaySeparateForLongerWithTheSameSeed() {
		MazeSettings settings = defaultSettings();
		settings.setValue(MazeProperty.SEED, 1024);
		settings.setValue(MazeProperty.PATH_WIDTH, 3);
		settings.setValue(MazeProperty.WALL_WIDTH, 3);
		settings.setValue(MazeProperty.CURLINESS, 10);
		settings.setValue(MazeProperty.SOLUTIONS, 2);
		List<Vec2> exits = Arrays.asList(new Vec2(80, 0), new Vec2(-80, 0));
		MazeMap legacy = circle(161, 0);
		ThetaLayout.generate(legacy, exits, settings, false);
		MazeMap current = circle(161, 0);
		generate(current, exits, settings);

		int previous = separateThetaSectors(legacy);
		int separated = separateThetaSectors(current);
		assertTrue(separated > previous, "Separate sectors went from " + previous + " to " + separated);
	}

	private static int separateThetaSectors(MazeMap map) {
		List<Set<ColumnPaths.Section>> routes = new ArrayList<>();
		assertEquals(2, MazeSolver.columnRoutes(map.getColumnPaths()).walk(3, route -> routes.add(new HashSet<>(route))));
		int first = routes.get(0).size();
		int second = routes.get(1).size();
		routes.get(0).retainAll(routes.get(1));
		return Math.min(first, second) - routes.get(0).size();
	}

	@Test
	void generatesAndHighlightsExactlyThreeThetaRoutes() {
		MazeSettings settings = defaultSettings();
		settings.setValue(MazeProperty.SEED, 1024);
		settings.setValue(MazeProperty.PATH_WIDTH, 3);
		settings.setValue(MazeProperty.WALL_WIDTH, 3);
		settings.setValue(MazeProperty.CURLINESS, 10);
		settings.setValue(MazeProperty.SOLUTIONS, 3);
		MazeMap map = circle(161, 0);
		generate(map, Arrays.asList(new Vec2(80, 0), new Vec2(-80, 0)), settings);

		assertEquals(3, MazeSolver.columnRoutes(map.getColumnPaths()).walk(4, route -> {}));
		Set<Vec2> single = MazeSolver.findColumnSolution(map);
		Set<Vec2> all = MazeSolver.findColumnSolutions(map, 3);
		assertTrue(all.size() > single.size());
		assertTrue(all.containsAll(single));
	}

	@Test
	void staggeredDividersBreakUpLongRadialWalls() {
		MazeSettings settings = defaultSettings();
		settings.setValue(MazeProperty.PATH_WIDTH, 5);
		settings.setValue(MazeProperty.WALL_WIDTH, 3);
		settings.setValue(MazeProperty.CURLINESS, 10);
		for (int seed : new int[] {1024, 1234}) {
			settings.setValue(MazeProperty.SEED, seed);
			MazeMap map = circle(241, 21);
			generate(map, Arrays.asList(new Vec2(120, 0), new Vec2(10, 0)), settings);
			assertTrue(map.getRadialCrossingCount() > 0);
			for (int direction = 0; direction < 720; direction++) {
				double angle = direction * Math.PI / 360;
				int length = 0;
				for (int radius = 15; radius < 117; radius++) {
					int x = (int) Math.round(radius * Math.cos(angle));
					int z = (int) Math.round(radius * Math.sin(angle));
					length = map.getType(x, z) == AreaType.WALL ? length + 1 : 0;
					assertTrue(length < 40, "Dividers should not form a wall across many rings at seed " + seed);
				}
			}
		}
	}

	@Test
	void solutionLeavesUnusedSectorTailsUnpainted() {
		ColumnPaths paths = new ColumnPaths(3, 0);
		ColumnPaths.Section sector = new ColumnPaths.Section(0);
		for (int x = 0; x < 18; x++) {
			paths.forEachColumn(new Vec2(x, 0), sector.columns::add);
		}
		Vec2 start = new Vec2(5, -3);
		Vec2 end = new Vec2(11, -3);
		for (Vec2 anchor : Arrays.asList(start, end)) {
			Set<Vec2> approach = new HashSet<>();
			for (int z = -3; z <= 0; z++) {
				approach.add(new Vec2(anchor.getX(), z));
			}
			paths.exits.put(anchor, new ColumnPaths.Opening(sector, anchor, approach, Collections.emptySet()));
		}

		Set<Vec2> solution = MazeSolver.findColumnSolution(paths);
		for (int x = 5; x <= 13; x++) {
			for (int z = 0; z < 3; z++) {
				assertTrue(solution.contains(new Vec2(x, z)));
			}
		}
		assertFalse(solution.contains(new Vec2(4, 0)));
		assertFalse(solution.contains(new Vec2(14, 0)));
	}

	@Test
	void solidCoreAndOneBlockOpeningsOnAnEvenDiameter() {
		MazeMap map = circle(40, 0);
		Vec2 east = new Vec2(19, 0);
		Vec2 west = new Vec2(-20, 0);
		MazeSettings settings = settings();
		settings.setValue(MazeProperty.PATH_WIDTH, 1);
		generate(map, Arrays.asList(east, west), settings);

		assertEquals(AreaType.WALL, map.getType(0, 0));
		assertEquals(AreaType.WALL, map.getType(-1, -1));
		assertEquals(AreaType.WALL, map.getType(0, -20));
		assertConnected(map, east);
		assertTrue(MazeSolver.findColumnSolution(map).containsAll(Arrays.asList(east, west)));
	}

	@Test
	void donutUsesOneOrMultipleHandMarkedInnerOpenings() {
		Vec2 outside = new Vec2(22, 0);
		Vec2 innerEast = new Vec2(7, 0);
		Vec2 innerWest = new Vec2(-7, 0);
		for (List<Vec2> exits : Arrays.asList(Arrays.asList(outside, innerEast),
				Arrays.asList(outside, innerEast, innerWest))) {
			MazeMap map = circle(45, 15);
			MazeSettings settings = settings();
			settings.setValue(MazeProperty.PATH_WIDTH, 1);
			generate(map, exits, settings);

			assertNull(map.getType(0, 0));
			assertEquals(exits.size() == 2 ? AreaType.WALL : AreaType.PATH, map.getType(innerWest));
			assertEquals(exits, map.getColumnExits());
			assertTrue(MazeSolver.findColumnSolution(map).containsAll(exits));
			assertConnected(map, outside);
		}
	}

	@Test
	void marksAndCarvesThroughAThickInnerRim() {
		MazeMap map = circle(26, 6);
		Vec2 inner = new Vec2(1, 0);
		Vec2 exterior = new Vec2(12, 0);
		Clip clip = new Clip(null, null);
		clip.setMazeType(MazeType.THETA);
		for (int x = -13; x <= 12; x++) {
			for (int z = -13; z <= 12; z++) {
				AreaType type = map.getType(x, z);
				if (type != null) {
					clip.add(x, z, 60);
				}
				if (type == AreaType.WALL) {
					clip.addBorder(new Vec2(x, z));
				}
			}
		}
		assertEquals(AreaType.WALL, map.getType(2, 0));
		assertTrue(ClipActionFactory.canBeExit(clip, inner));

		List<Vec2> exits = Arrays.asList(exterior, inner);
		generate(map, exits, settings());
		assertTrue(MazeSolver.findColumnSolution(map).containsAll(exits));
		assertConnected(map, exterior);
	}

	@Test
	void rejectsACutWithoutAnInnerOpening() {
		MazeMap map = circle(45, 15);
		assertThrows(InvalidLayoutException.class,
				() -> generate(map, Collections.singletonList(new Vec2(22, 0)), settings()));
	}

	@Test
	void seededRoomsAndBlockPartsWorkOnUnevenTerrain() {
		Vec2 outside = new Vec2(24, 0);
		List<Vec2> exits = Collections.singletonList(outside);
		MazeMap first = circle(49, 0);
		MazeMap second = circle(49, 0);
		MazeSettings settings = settings();
		settings.setValue(MazeProperty.ROOM_COUNT, 2);
		settings.setValue(MazeProperty.WALL_WIDTH, 3);
		settings.setValue(MazeProperty.WALL_HEIGHT, 5);
		generate(first, exits, settings);
		generate(second, exits, settings);
		boolean roomFound = false;
		for (int x = -24; x <= 24; x++) {
			for (int z = -24; z <= 24; z++) {
				Vec2 pos = new Vec2(x, z);
				assertEquals(first.getType(pos), second.getType(pos));
				roomFound |= first.getLootType(pos) == PathTypeForLoot.ROOM;
			}
		}
		assertTrue(roomFound);
		assertConnected(first, outside);
		for (MazePart part : MazePart.values()) {
			assertFalse(ColumnBlockGen.generate(first, settings, part, false).listBlocks().isEmpty());
		}
		assertTrue(ColumnBlockGen.generate(first, settings, MazePart.WALLS, true).listBlocks().size() <
				ColumnBlockGen.generate(first, settings, MazePart.WALLS, false).listBlocks().size());
	}

	@Test
	void thetaRingsAndSolutionKeepEvenAndOddWidths() {
		Vec2 east = new Vec2(28, 0);
		Vec2 west = new Vec2(-28, 0);
		Vec2 inner = new Vec2(7, 0);
		for (int width : new int[] {2, 3, 4}) {
			MazeMap map = circle(57, 15);
			MazeSettings settings = settings();
			settings.setValue(MazeProperty.PATH_WIDTH, width);
			settings.setValue(MazeProperty.WALL_WIDTH, 2);
			List<Vec2> exits = Arrays.asList(east, west, inner);
			generate(map, exits, settings);
			assertConnected(map, east);

			Set<Vec2> solution = MazeSolver.findColumnSolution(map);
			assertTrue(solution.containsAll(exits));
			for (Vec2 column : solution) {
				assertEquals(AreaType.PATH, map.getType(column));
			}
			assertWideRoute(map, null, width);
			assertWideRoute(map, solution, width);
		}
	}

	@Test
	void rejectsAnInnerOpeningThatCannotFitThePathWidth() {
		MazeMap map = circle(26, 6);
		MazeSettings settings = settings();
		settings.setValue(MazeProperty.PATH_WIDTH, 3);
		assertThrows(InvalidLayoutException.class,
				() -> generate(map, Arrays.asList(new Vec2(12, 0), new Vec2(1, 0)), settings));
	}

	@Test
	void higherCurlinessCreatesMoreShortSectorsAndAvoidsShortcuts() {
		List<Vec2> exits = Arrays.asList(new Vec2(60, 0), new Vec2(7, 0));
		MazeSettings settings = settings();
		settings.setValue(MazeProperty.PATH_WIDTH, 3);
		settings.setValue(MazeProperty.WALL_WIDTH, 3);
		int[] sectionCounts = new int[2];
		for (int i = 0; i < 2; i++) {
			settings.setValue(MazeProperty.CURLINESS, i == 0 ? 2 : 10);
			MazeMap map = circle(121, 15);
			generate(map, exits, settings);
			assertConnected(map, exits.get(0));
			Set<Vec2> solution = MazeSolver.findColumnSolution(map);
			assertTrue(solution.containsAll(exits));
			assertWideRoute(map, solution, 3);

			ColumnPaths paths = map.getColumnPaths();
			Set<ColumnPaths.Section> seen = new HashSet<>();
			Deque<ColumnPaths.Section> pending = new ArrayDeque<>();
			pending.add(paths.exits.get(exits.get(0)).section);
			Map<Vec2, List<Set<ColumnPaths.Section>>> contacts = new HashMap<>();
			while (!pending.isEmpty()) {
				ColumnPaths.Section section = pending.remove();
				if (!seen.add(section)) {
					continue;
				}
				assertSeparated(contacts, section.columns, sectionContacts(section));
				for (Map.Entry<ColumnPaths.Section, Set<Vec2>> connection : section.connections.entrySet()) {
					ColumnPaths.Section next = connection.getKey();
					if (!seen.contains(next)) {
						assertTrue(Math.abs(section.ring - next.ring) <= 1);
						assertSeparated(contacts, connection.getValue(),
								new HashSet<>(Arrays.asList(section, next)));
						pending.add(next);
					}
				}
			}
			for (ColumnPaths.Opening opening : paths.exits.values()) {
				Set<Vec2> footprint = columns(paths, opening.approach);
				footprint.addAll(opening.rimColumns);
				assertSeparated(contacts, footprint, Collections.singleton(opening.section));
			}
			sectionCounts[i] = seen.size();
		}
		assertTrue(sectionCounts[1] > sectionCounts[0], "Higher curliness must divide the rings into more, shorter arcs.");
	}

	@Test
	void arcOpeningsClearTheDividerWithoutCuttingTheCircularWalls() {
		MazeMap map = circle(121, 0);
		MazeSettings settings = settings();
		settings.setValue(MazeProperty.PATH_WIDTH, 3);
		settings.setValue(MazeProperty.WALL_WIDTH, 3);
		settings.setValue(MazeProperty.CURLINESS, 10);
		Vec2 east = new Vec2(60, 0);
		generate(map, Arrays.asList(east, new Vec2(-60, 0)), settings);

		// For this footprint, the even bands start at radius 3 and fill eight rings.
		double pitch = (60.25 - 3 + 3 - 1) / 8;
		Set<ColumnPaths.Section> visited = new HashSet<>();
		Deque<ColumnPaths.Section> pending = new ArrayDeque<>();
		pending.add(map.getColumnPaths().exits.get(east).section);
		int arcOpenings = 0;
		int ringOpenings = 0;
		while (!pending.isEmpty()) {
			ColumnPaths.Section section = pending.remove();
			if (!visited.add(section)) {
				continue;
			}
			for (Map.Entry<ColumnPaths.Section, Set<Vec2>> connection : section.connections.entrySet()) {
				ColumnPaths.Section next = connection.getKey();
				if (visited.contains(next)) {
					continue;
				}
				pending.add(next);
				double inner = 3 + pitch * Math.min(section.ring, next.ring);
				double outer = inner + pitch - 3;
				if (section.ring == next.ring) {
					arcOpenings++;
					double first = Double.POSITIVE_INFINITY;
					double last = 0;
					for (Vec2 column : connection.getValue()) {
						double radius = Math.hypot(column.getX(), column.getZ());
						assertTrue(radius >= inner && radius < outer, "An arc opening cuts into a circular wall.");
						first = Math.min(first, radius);
						last = Math.max(last, radius);
					}
					assertTrue(first - inner < 1.5 && outer - last < 1.5, "A divider leaves a tab in the opening.");
				} else {
					ringOpenings++;
					for (Vec2 column : connection.getValue()) {
						double radius = Math.hypot(column.getX(), column.getZ());
						assertTrue((radius >= outer && radius < inner + pitch) ||
								section.columns.contains(column) || next.columns.contains(column),
								"A ring opening cuts a notch into a divider.");
					}
				}
			}
		}
		assertTrue(arcOpenings > 0 && ringOpenings > 0);
	}

	@Test
	void straightRadialCorridorCanCrossSeveralRings() {
		MazeMap map = circle(161, 0);
		MazeSettings settings = settings();
		settings.setValue(MazeProperty.PATH_WIDTH, 3);
		settings.setValue(MazeProperty.WALL_WIDTH, 3);
		settings.setValue(MazeProperty.CURLINESS, 10);
		Vec2 east = new Vec2(80, 0);
		generate(map, Arrays.asList(east, new Vec2(-80, 0)), settings);

		// One radial opening and the two adjacent corridors span fewer than 14 blocks in this footprint.
		// Look for a straight three-block-wide run of at least 16 blocks in the actual raster.
		int longest = 0;
		for (int direction = 0; direction < 1440; direction++) {
			double angle = direction * Math.PI / 720;
			double x = Math.cos(angle);
			double z = Math.sin(angle);
			int steps = 0;
			for (int quarterBlock = 28; quarterBlock <= 300; quarterBlock++) {
				boolean walkable = true;
				for (int offset = -1; offset <= 1; offset++) {
					int columnX = (int) Math.round(quarterBlock * x / 4 - offset * z);
					int columnZ = (int) Math.round(quarterBlock * z / 4 + offset * x);
					walkable &= map.getType(columnX, columnZ) == AreaType.PATH;
				}
				steps = walkable ? steps + 1 : 0;
				longest = Math.max(longest, steps);
			}
		}
		assertTrue(longest > 64, "Longest full-width radial corridor was " + longest / 4.0 + " blocks.");
		assertConnected(map, east);
	}

	@Test
	void radialCrossingOffersClosedRailsOrOneSideDoor() {
		MazeSettings settings = settings();
		settings.setValue(MazeProperty.PATH_WIDTH, 3);
		settings.setValue(MazeProperty.WALL_WIDTH, 3);
		settings.setValue(MazeProperty.CURLINESS, 10);
		Vec2 east = new Vec2(80, 0);
		Vec2 west = new Vec2(-80, 0);
		for (int mode = 0; mode <= 1; mode++) {
			settings.setValue(MazeProperty.RADIAL_CROSSING, mode);
			MazeMap map = circle(161, 0);
			generate(map, Arrays.asList(east, west), settings);
			assertConnected(map, east);
			assertWideRoute(map, null, 3);
			Set<Vec2> solution = MazeSolver.findColumnSolution(map);
			assertTrue(solution.containsAll(Arrays.asList(east, west)));
			assertWideRoute(map, solution, 3);

			Set<ColumnPaths.Section> seen = new HashSet<>();
			Deque<ColumnPaths.Section> pending = new ArrayDeque<>();
			pending.add(map.getColumnPaths().exits.get(east).section);
			Map<Vec2, List<Set<ColumnPaths.Section>>> contacts = new HashMap<>();
			int crossings = 0;
			int links = 0;
			while (!pending.isEmpty()) {
				ColumnPaths.Section section = pending.remove();
				if (!seen.add(section)) {
					continue;
				}
				assertSeparated(contacts, section.columns, sectionContacts(section));
				if (section.anchors.isEmpty()) {
					crossings++;
					assertEquals(2 + mode, section.connections.size());
					assertEquals(1L, section.connections.keySet().stream().filter(landing -> landing.ring < section.ring).count());
					assertEquals(1L, section.connections.keySet().stream().filter(landing -> landing.ring > section.ring).count());
					assertEquals((long) mode, section.connections.entrySet().stream()
							.filter(link -> link.getKey().ring == section.ring && !link.getValue().isEmpty()).count());
				}
				for (Map.Entry<ColumnPaths.Section, Set<Vec2>> link : section.connections.entrySet()) {
					if (!seen.contains(link.getKey())) {
						links++;
						assertSeparated(contacts, link.getValue(), new HashSet<>(Arrays.asList(section, link.getKey())));
						pending.add(link.getKey());
					}
				}
			}
			assertEquals(seen.size() - 1, links);
			assertTrue(crossings > 0, "This footprint has space for the selected walled crossing style.");
			assertEquals(crossings, map.getRadialCrossingCount());
			assertEquals(mode, map.getRadialCrossingMode());
		}
	}

	@Test
	void thetaHasBranchingDeadEndsAtBothCurlinessExtremes() {
		MazeSettings settings = settings();
		settings.setValue(MazeProperty.PATH_WIDTH, 3);
		settings.setValue(MazeProperty.WALL_WIDTH, 3);
		for (int curliness : new int[] {2, 10}) {
			settings.setValue(MazeProperty.CURLINESS, curliness);
			MazeMap map = circle(121, 0);
			Vec2 east = new Vec2(60, 0);
			generate(map, Arrays.asList(east, new Vec2(-60, 0)), settings);
			assertConnected(map, east);
			ColumnPaths paths = map.getColumnPaths();
			Set<ColumnPaths.Section> exits = new HashSet<>();
			paths.exits.values().forEach(opening -> exits.add(opening.section));
			Set<ColumnPaths.Section> reached = new HashSet<>();
			Deque<ColumnPaths.Section> pending = new ArrayDeque<>(exits);
			int deadEnds = 0;
			int links = 0;
			while (!pending.isEmpty()) {
				ColumnPaths.Section section = pending.remove();
				if (reached.add(section)) {
					if (section.connections.size() == 1 && !exits.contains(section)) {
						deadEnds++;
					}
					links += section.connections.size();
					pending.addAll(section.connections.keySet());
				}
			}
			assertEquals(reached.size() - 1, links / 2);
			assertTrue(3 * deadEnds >= reached.size(), "Too few dead-end sectors at curliness " + curliness);
		}
	}

	@Test
	void narrowLayoutReportsThatNoCrossingWasPlaced() {
		MazeSettings settings = settings();
		settings.setValue(MazeProperty.PATH_WIDTH, 3);
		settings.setValue(MazeProperty.WALL_WIDTH, 3);
		settings.setValue(MazeProperty.RADIAL_CROSSING, 1);
		MazeMap map = circle(33, 0);
		Vec2 east = new Vec2(16, 0);
		generate(map, Arrays.asList(east, new Vec2(-16, 0)), settings);
		assertEquals(1, map.getRadialCrossingMode());
		assertEquals(0, map.getRadialCrossingCount());
		assertConnected(map, east);
	}

	@Test
	void outerRingsHaveMoreSectorsAndCrossingPriorityChangesWhichLinksAreChosen() {
		MazeSettings settings = settings();
		assertEquals(90, settings.getValue(MazeProperty.CROSSING_PRIORITY));
		settings.setValue(MazeProperty.PATH_WIDTH, 3);
		settings.setValue(MazeProperty.WALL_WIDTH, 3);
		settings.setValue(MazeProperty.CURLINESS, 8);
		Vec2 east = new Vec2(80, 0);
		int[] radialLinks = new int[2];
		for (int i = 0; i < 2; i++) {
			settings.setValue(MazeProperty.CROSSING_PRIORITY, i * 100);
			MazeMap map = circle(161, 0);
			generate(map, Arrays.asList(east, new Vec2(-80, 0)), settings);
			assertConnected(map, east);
			Set<ColumnPaths.Section> sections = collectSections(map);
			int outerRing = sections.stream().mapToInt(section -> section.ring).max().getAsInt();
			long outerSectors = sections.stream()
					.filter(section -> section.ring == outerRing && !section.anchors.isEmpty()).count();
			assertTrue(outerSectors > 10, "The outer ring must have more than ten short sectors.");
			for (ColumnPaths.Section section : sections) {
				if (!section.anchors.isEmpty()) {
					radialLinks[i] += section.connections.keySet().stream()
							.filter(next -> next.ring > section.ring && !next.anchors.isEmpty()).count();
				}
			}
			if (i == 0) {
				assertEquals(0, map.getRadialCrossingCount());
			} else {
				assertTrue(map.getRadialCrossingCount() > 0);
			}
		}
		assertTrue(radialLinks[1] > radialLinks[0], "Higher crossing priority must favor radial links.");
	}

	@Test
	void higherCurlinessAddsRadialZigzags() {
		MazeSettings settings = settings();
		settings.setValue(MazeProperty.PATH_WIDTH, 3);
		settings.setValue(MazeProperty.WALL_WIDTH, 3);
		int[] turns = new int[2];
		int[] radialPairs = new int[2];
		for (int i = 0; i < 2; i++) {
			settings.setValue(MazeProperty.CURLINESS, i == 0 ? 2 : 10);
			for (int seed : new int[] {17, 42, 1024}) {
				settings.setValue(MazeProperty.SEED, seed);
				MazeMap map = circle(161, 0);
				generate(map, Arrays.asList(new Vec2(80, 0), new Vec2(-80, 0)), settings);
				for (ColumnPaths.Section section : collectSections(map)) {
					if (section.anchors.isEmpty()) {
						continue;
					}
					int inward = 0;
					int outward = 0;
					for (ColumnPaths.Section next : section.connections.keySet()) {
						if (!next.anchors.isEmpty() && next.ring < section.ring) {
							inward++;
						}
						if (!next.anchors.isEmpty() && next.ring > section.ring) {
							outward++;
						}
					}
					int reversals = inward * (inward - 1) / 2 + outward * (outward - 1) / 2;
					turns[i] += reversals;
					radialPairs[i] += reversals + inward * outward;
				}
			}
		}
		assertTrue(turns[1] * radialPairs[0] > turns[0] * radialPairs[1],
				"Higher curliness must increase the share of radial turns that reverse direction.");
	}

	@Test
	void elitismChangesSolutionCoverageWhileKeepingTheSameSectorsAndCrossings() {
		MazeSettings settings = settings();
		assertEquals(50, settings.getValue(MazeProperty.E));
		settings.setValue(MazeProperty.PATH_WIDTH, 3);
		settings.setValue(MazeProperty.WALL_WIDTH, 3);
		settings.setValue(MazeProperty.CURLINESS, 10);
		settings.setValue(MazeProperty.RADIAL_CROSSING, 1);
		List<Vec2> exits = Arrays.asList(new Vec2(60, 0), new Vec2(7, 0), new Vec2(-60, 0));
		int shorter = 0;
		for (int seed : new int[] {17, 42, 1024}) {
			settings.setValue(MazeProperty.SEED, seed);
			MazeMap winding = circle(121, 15);
			MazeMap direct = circle(121, 15);
			settings.setValue(MazeProperty.E, 0);
			generate(winding, exits, settings);
			settings.setValue(MazeProperty.E, 100);
			generate(direct, exits, settings);

			Set<Vec2> longSolution = MazeSolver.findColumnSolution(winding);
			Set<Vec2> shortSolution = MazeSolver.findColumnSolution(direct);
			assertTrue(longSolution.containsAll(exits) && shortSolution.containsAll(exits));
			assertTrue(shortSolution.size() <= longSolution.size());
			if (shortSolution.size() < longSolution.size()) {
				shorter++;
			}
			assertEquals(collectSections(winding).size(), collectSections(direct).size());
			assertEquals(winding.getRadialCrossingCount(), direct.getRadialCrossingCount());
			assertConnected(winding, exits.get(0));
			assertConnected(direct, exits.get(0));
			assertWideRoute(direct, shortSolution, 3);
		}
		assertTrue(shorter > 0, "High E should shorten some solutions.");
	}

	@Test
	void higherRiverFactorCreatesFewerAndLongerDeadEnds() {
		MazeSettings settings = settings();
		assertEquals(90, defaultSettings().getValue(MazeProperty.R));
		settings.setValue(MazeProperty.PATH_WIDTH, 3);
		settings.setValue(MazeProperty.WALL_WIDTH, 3);
		settings.setValue(MazeProperty.CURLINESS, 8);
		List<Vec2> exits = Arrays.asList(new Vec2(80, 0), new Vec2(-80, 0));
		int[] leaves = new int[2];
		int[] lengths = new int[2];
		for (int i = 0; i < 2; i++) {
			settings.setValue(MazeProperty.R, i * 100);
			for (int seed : new int[] {17, 42, 1024}) {
				settings.setValue(MazeProperty.SEED, seed);
				MazeMap map = circle(161, 0);
				generate(map, exits, settings);
				assertConnected(map, exits.get(0));
				Set<ColumnPaths.Section> exitSections = new HashSet<>();
				map.getColumnPaths().exits.values().forEach(opening -> exitSections.add(opening.section));
				for (ColumnPaths.Section section : collectSections(map)) {
					if (section.connections.size() == 1 && !exitSections.contains(section)) {
						leaves[i]++;
						lengths[i] += deadEndLength(section, exitSections);
					}
				}
			}
		}
		assertTrue(leaves[1] < leaves[0], "Higher R should create fewer dead ends.");
		assertTrue(lengths[1] * leaves[0] > lengths[0] * leaves[1], "Higher R should lengthen dead ends.");
	}

	private static int deadEndLength(ColumnPaths.Section leaf, Set<ColumnPaths.Section> exits) {
		ColumnPaths.Section previous = leaf;
		ColumnPaths.Section next = leaf.connections.keySet().iterator().next();
		int length = 1;
		while (next.connections.size() == 2 && !exits.contains(next)) {
			for (ColumnPaths.Section candidate : next.connections.keySet()) {
				if (candidate != previous) {
					previous = next;
					next = candidate;
					length++;
					break;
				}
			}
		}
		return length;
	}

	private static Set<ColumnPaths.Section> collectSections(MazeMap map) {
		Set<ColumnPaths.Section> sections = new HashSet<>();
		Deque<ColumnPaths.Section> pending = new ArrayDeque<>();
		pending.add(map.getColumnPaths().exits.values().iterator().next().section);
		while (!pending.isEmpty()) {
			ColumnPaths.Section section = pending.remove();
			if (sections.add(section)) {
				pending.addAll(section.connections.keySet());
			}
		}
		return sections;
	}

	private static Set<ColumnPaths.Section> sectionContacts(ColumnPaths.Section section) {
		Set<ColumnPaths.Section> contacts = new HashSet<>();
		contacts.add(section);
		if (section.anchors.isEmpty()) {
			for (ColumnPaths.Section neighbor : section.connections.keySet()) {
				if (section.ring != neighbor.ring) {
					contacts.add(neighbor);
				}
			}
		}
		return contacts;
	}

	private static Set<Vec2> columns(ColumnPaths paths, Iterable<Vec2> anchors) {
		Set<Vec2> columns = new HashSet<>();
		anchors.forEach(anchor -> paths.forEachColumn(anchor, columns::add));
		return columns;
	}

	private static void assertSeparated(Map<Vec2, List<Set<ColumnPaths.Section>>> contacts,
	                                    Set<Vec2> footprint, Set<ColumnPaths.Section> connectedSections) {
		for (Vec2 column : footprint) {
			List<Vec2> neighbors = new ArrayList<>(5);
			neighbors.add(column);
			for (Direction direction : Direction.CARDINALS) {
				neighbors.add(column.clone().add(direction.getVec2()));
			}
			for (Vec2 neighbor : neighbors) {
				for (Set<ColumnPaths.Section> existing : contacts.getOrDefault(neighbor, Collections.emptyList())) {
					assertFalse(Collections.disjoint(existing, connectedSections));
				}
			}
		}
		for (Vec2 column : footprint) {
			contacts.computeIfAbsent(column, ignored -> new ArrayList<>()).add(connectedSections);
		}
	}

	private static void assertWideRoute(MazeMap map, Set<Vec2> solution, int width) {
		// Derive the walkable positions for a width-by-width footprint directly from the rendered blocks.
		Set<Vec2> walkable = new HashSet<>();
		Vec2 min = map.getMin();
		Vec2 max = map.getMax();
		for (int x = min.getX(); x <= max.getX() - width; x++) {
			for (int z = min.getZ(); z <= max.getZ() - width; z++) {
				boolean fits = true;
				for (int dx = 0; dx < width && fits; dx++) {
					for (int dz = 0; dz < width && fits; dz++) {
						Vec2 column = new Vec2(x + dx, z + dz);
						fits = map.getType(column) == AreaType.PATH && (solution == null || solution.contains(column));
					}
				}
				if (fits) {
					walkable.add(new Vec2(x, z));
				}
			}
		}

		ColumnPaths paths = map.getColumnPaths();
		Set<Vec2> reached = new HashSet<>();
		Deque<Vec2> pending = new ArrayDeque<>();
		Vec2 start = paths.exits.values().iterator().next().anchor;
		assertTrue(walkable.contains(start));
		reached.add(start);
		pending.add(start);
		while (!pending.isEmpty()) {
			Vec2 anchor = pending.remove();
			for (Direction direction : Direction.CARDINALS) {
				Vec2 next = anchor.clone().add(direction.getVec2());
				if (walkable.contains(next) && reached.add(next)) {
					pending.add(next);
				}
			}
		}
		for (ColumnPaths.Opening opening : paths.exits.values()) {
			assertTrue(reached.contains(opening.anchor), "A full-width route must reach the rim approach.");
		}
		if (solution == null) {
			Set<ColumnPaths.Section> sections = new HashSet<>();
			Deque<ColumnPaths.Section> remaining = new ArrayDeque<>();
			remaining.add(paths.exits.values().iterator().next().section);
			while (!remaining.isEmpty()) {
				ColumnPaths.Section section = remaining.remove();
				if (sections.add(section)) {
					assertTrue(reached.containsAll(section.anchors), "A sector is only reachable through a bottleneck.");
					remaining.addAll(section.connections.keySet());
				}
			}
		}
	}

	private static MazeSettings settings() {
		MazeSettings settings = defaultSettings();
		settings.setValue(MazeProperty.SEED, 1024);
		// Keep the branching behavior fixed in fixtures for unrelated geometry settings.
		settings.setValue(MazeProperty.R, 0);
		return settings;
	}

	private static MazeSettings defaultSettings() {
		boolean wasLegacy = VersionUtil.IS_LEGACY_SERVER;
		try {
			// The legacy default palette can be created without a running Bukkit server.
			VersionUtil.IS_LEGACY_SERVER = true;
			return new MazeSettings();
		} finally {
			VersionUtil.IS_LEGACY_SERVER = wasLegacy;
		}
	}

	private static void generate(MazeMap map, List<Vec2> exits, MazeSettings settings) {
		ThetaLayout.generate(map, exits, settings);
		map.flip();
	}

	private static MazeMap circle(int diameter, int innerDiameter) {
		int min = -(diameter / 2);
		int max = min + diameter - 1;
		MazeMap map = new MazeMap(null, new Vec2(min, min), new Vec2(max, max), -64);
		double center = (min + max) / 2.0;
		for (int x = min; x <= max; x++) {
			for (int z = min; z <= max; z++) {
				double dx = x - center;
				double dz = z - center;
				double distance = Math.hypot(dx, dz);
				if (distance > radius(diameter)) {
					continue;
				}
				double farthestNeighbor = Math.hypot(Math.abs(dx) + 1, Math.abs(dz) + 1);
				if (innerDiameter > 0 && farthestNeighbor <= radius(innerDiameter)) {
					continue;
				}
				boolean border = farthestNeighbor > radius(diameter) ||
						(innerDiameter > 0 && distance <= radius(innerDiameter));
				map.setType(x, z, border ? AreaType.WALL : AreaType.FREE);
				map.setY(x, z, 60 + Math.floorMod(x + z, 3));
			}
		}
		return map;
	}

	private static double radius(int diameter) {
		return (diameter - 1) / 2.0 + 0.25;
	}

	private static void assertConnected(MazeMap map, Vec2 start) {
		Set<Vec2> reached = new HashSet<>();
		Deque<Vec2> pending = new ArrayDeque<>();
		pending.add(start);
		reached.add(start);
		while (!pending.isEmpty()) {
			Vec2 pos = pending.remove();
			for (Direction direction : Direction.CARDINALS) {
				Vec2 next = pos.clone().add(direction.getVec2());
				if (map.getType(next) == AreaType.PATH && reached.add(next)) {
					pending.add(next);
				}
			}
		}
		Vec2 min = map.getMin();
		Vec2 max = map.getMax();
		for (int x = min.getX(); x < max.getX(); x++) {
			for (int z = min.getZ(); z < max.getZ(); z++) {
				Vec2 pos = new Vec2(x, z);
				if (map.getType(pos) == AreaType.PATH) {
					assertTrue(reached.contains(pos), "Unreachable passage at " + pos);
				}
			}
		}
	}
}
