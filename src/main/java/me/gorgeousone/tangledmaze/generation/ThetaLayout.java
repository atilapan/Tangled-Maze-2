package me.gorgeousone.tangledmaze.generation;

import me.gorgeousone.tangledmaze.maze.MazeProperty;
import me.gorgeousone.tangledmaze.maze.MazeSettings;
import me.gorgeousone.tangledmaze.util.Direction;
import me.gorgeousone.tangledmaze.util.Vec2;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

/** Builds a polar cell graph from the cardinal connectivity of the rasterized Minecraft columns. */
final class ThetaLayout {
	private static final double FULL_TURN = 2 * Math.PI;
	private static final int MAX_LAYOUT_ATTEMPTS = 8;
	private final MazeMap map;
	private final ThetaFootprint footprint;
	private final MazeSettings settings;
	private final int pathWidth;
	private final ColumnPaths paths;
	private final double halfWidth;
	private final double cornerRadius;
	private final Vec2 min;
	private final Vec2 max;
	private int[][] blockedPrefix;
	private final int wallWidth;
	private final int curliness;
	private final int crossingPriority;
	private final int river;
	private final List<GrowthLink> growth = new ArrayList<>();
	private final Set<Vec2> crossingWalls = new HashSet<>();
	private final Random random;
	private final List<Cell> cells = new ArrayList<>();
	private final Set<Vec2> pavedAnchors = new HashSet<>();
	private final Map<Vec2, Front> fronts = new HashMap<>();
	private final Map<Vec2, List<Passage>> occupied = new HashMap<>();
	private final Map<Long, Edge> edges = new LinkedHashMap<>();

	static void generate(MazeMap map, List<Vec2> exits, MazeSettings settings) {
		generate(map, exits, settings, true);
	}

	static void generate(MazeMap map, List<Vec2> exits, MazeSettings settings, boolean preferSeparation) {
		ThetaFootprint footprint = new ThetaFootprint(map, exits);
		int seed = settings.getValue(MazeProperty.SEED);
		Random random = seed == 0 ? new Random() : new Random(seed);
		for (int attempt = 0; ; attempt++) {
			ThetaLayout layout = new ThetaLayout(map, footprint, settings, random);
			try {
				int crossingLimit = attempt < 2 ? Integer.MAX_VALUE : attempt + 1 < MAX_LAYOUT_ATTEMPTS ? 1 : 0;
				layout.plan(exits, crossingLimit, preferSeparation);
			} catch (InvalidLayoutException e) {
				if (attempt + 1 == MAX_LAYOUT_ATTEMPTS) {
					throw e;
				}
				// A new rotation can give a stepped rim or divider more clearance.
				continue;
			}
			layout.paint();
			return;
		}
	}

	private ThetaLayout(MazeMap map, ThetaFootprint footprint, MazeSettings settings, Random random) {
		this.map = map;
		this.settings = settings;
		this.footprint = footprint;
		this.random = random;
		pathWidth = settings.getValue(MazeProperty.PATH_WIDTH);
		paths = new ColumnPaths(pathWidth, settings.getValue(MazeProperty.RADIAL_CROSSING));
		halfWidth = (pathWidth - 1) / 2.0;
		cornerRadius = Math.sqrt(2) * halfWidth;
		min = map.getMin();
		max = map.getMax();
		wallWidth = settings.getValue(MazeProperty.WALL_WIDTH);
		curliness = settings.getValue(MazeProperty.CURLINESS);
		crossingPriority = settings.getValue(MazeProperty.CROSSING_PRIORITY);
		river = settings.getValue(MazeProperty.R);
	}

	private void plan(List<Vec2> exits, int crossingLimit, boolean preferSeparation) {
		double start = footprint.startRadius(wallWidth);
		double available = footprint.outerRadius() - start;
		// Allow a full square to move along diagonal sections of a circular band.
		double minBand = 2 * cornerRadius + 1.5;
		if (available < minBand + 1) {
			throw tooSmall();
		}
		int ringCount = Math.max(1, (int) ((available + wallWidth - 1) / (minBand + wallWidth)));
		double pitch = (available + wallWidth - 1) / ringCount;
		indexClearance(footprint.floodStart(start));
		Crossing[] crossings = createCells(start, pitch, ringCount, minBand, crossingLimit);
		if (cells.isEmpty()) {
			throw tooSmall();
		}
		findConnections();
		for (Crossing crossing : crossings) {
			if (crossing != null) {
				planCrossing(crossing);
			}
		}
		for (Vec2 exit : exits) {
			planExit(exit, exits);
		}
		createRooms();
		selectMaze();
		int solutions = settings.getValue(MazeProperty.SOLUTIONS);
		if (solutions > 1) {
			planAlternativeRoutes(solutions, preferSeparation);
		}
	}

	private void paint() {
		for (Cell cell : cells) {
			PathTypeForLoot type = cell.section.room >= 0 ? PathTypeForLoot.ROOM :
					cell.degree == 1 ? PathTypeForLoot.DEAD_END : PathTypeForLoot.HALLWAY;
			for (Vec2 column : cell.section.columns) {
				paintColumn(column, type);
			}
		}
		Set<ColumnPaths.Section> painted = new HashSet<>();
		for (Cell cell : cells) {
			painted.add(cell.section);
			for (Map.Entry<ColumnPaths.Section, Set<Vec2>> link : cell.section.connections.entrySet()) {
				if (!painted.contains(link.getKey())) {
					PathTypeForLoot type = cell.section.room >= 0 && cell.section.room == link.getKey().room
							? PathTypeForLoot.ROOM : PathTypeForLoot.HALLWAY;
					link.getValue().forEach(column -> paintColumn(column, type));
				}
			}
		}
		for (ColumnPaths.Opening opening : paths.exits.values()) {
			boolean room = opening.section.room >= 0;
			paintApproach(opening.approach, room);
			for (Vec2 column : opening.rimColumns) {
				map.setType(column, AreaType.PATH);
				if (room) {
					map.setLootType(column, PathTypeForLoot.ROOM);
				}
			}
		}
		map.setColumnLayout(paths, settings.getValue(MazeProperty.WALL_HEIGHT));
	}

	private Crossing[] createCells(double start, double pitch, int ringCount, double minBand, int crossingLimit) {
		Map<Vec2, Long> zones = new TreeMap<>();
		Ring[] rings = new Ring[ringCount];
		double arcLength = (minBand + wallWidth) * (6.5 - curliness / 3.0);
		double rotation = random.nextDouble() * FULL_TURN;
		Random phases = new Random(Double.doubleToLongBits(rotation));
		Map<Long, Set<Vec2>> floors = new HashMap<>();
		for (int ring = 0; ring < ringCount; ring++) {
			double inner = start + pitch * ring;
			double outer = inner + pitch - wallWidth;
			// Size each sector at its narrow edge. Outer rings get more sectors as their circumference grows.
			int sectors = Math.max(2, (int) (FULL_TURN * inner / arcLength));
			double offset = staggerDividers(rings, ring, inner, sectors, rotation + phases.nextDouble() * FULL_TURN / sectors);
			rings[ring] = new Ring(inner, outer, sectors, offset, wallWidth);
		}
		Crossing[] crossings = pickCrossings(rings, crossingLimit);
		for (int x = min.getX(); x < max.getX(); x++) {
			for (int z = min.getZ(); z < max.getZ(); z++) {
				Vec2 pos = new Vec2(x, z);
				double radius = footprint.radius(pos);
				int ring = (int) Math.floor((radius - start) / pitch);
				if (ring >= 0 && ring < ringCount && radius < rings[ring].outer && map.getType(pos) == AreaType.FREE) {
					Ring band = rings[ring];
					Crossing crossing = crossings[ring];
					double angle = footprint.angle(x, z);
					double sector = band.sector(angle);
					if (band.distanceToDivider(sector) > band.dividerHalfAngle &&
							(crossing == null || !crossing.covers(angle, 0))) {
						floors.computeIfAbsent(pairKey(ring, (int) sector), ignored -> new HashSet<>()).add(pos);
					}
				}
				if (!isClear(pos)) {
					continue;
				}
				double centerX = x + halfWidth;
				double centerZ = z + halfWidth;
				radius = footprint.radius(centerX, centerZ);
				ring = (int) Math.floor((radius - start) / pitch);
				if (ring < 0 || ring >= ringCount) {
					continue;
				}
				Ring band = rings[ring];
				if (radius - cornerRadius < band.inner || radius + cornerRadius >= band.outer) {
					continue;
				}
				Crossing crossing = crossings[ring];
				double angle = footprint.angle(centerX, centerZ);
				double sector = band.sector(angle);
				double clearance = band.distanceToDivider(sector) - band.dividerHalfAngle;
				if (clearance > 0 && radius * Math.sin(clearance) > cornerRadius &&
						(crossing == null || !crossing.covers(angle, Math.asin(Math.min(1, cornerRadius / radius))))) {
					zones.put(pos, pairKey(ring, (int) sector));
				}
			}
		}

		// A stepped rim can leave small islands at a sector's edge. Keep its continuous arc.
		Map<Long, List<Vec2>> sectors = new LinkedHashMap<>();
		while (!zones.isEmpty()) {
			Vec2 first = zones.keySet().iterator().next();
			long zone = zones.remove(first);
			List<Vec2> arc = new ArrayList<>();
			Deque<Vec2> pending = new ArrayDeque<>();
			pending.add(first);
			while (!pending.isEmpty()) {
				Vec2 column = pending.remove();
				arc.add(column);
				for (Direction direction : Direction.CARDINALS) {
					Vec2 next = column.clone().add(direction.getVec2());
					if (Long.valueOf(zone).equals(zones.get(next))) {
						zones.remove(next);
						pending.add(next);
					}
				}
			}
			sectors.merge(zone, arc, (firstArc, nextArc) -> firstArc.size() >= nextArc.size() ? firstArc : nextArc);
		}
		for (Map.Entry<Long, List<Vec2>> sector : sectors.entrySet()) {
			long key = sector.getKey();
			int ring = (int) (key >>> 32);
			Cell cell = new Cell(cells.size(), ring, (int) key, rings[ring]);
			cell.section.anchors.addAll(sector.getValue());
			cell.section.columns.addAll(columns(cell.section.anchors));
			Set<Vec2> floor = floors.get(key);
			if (floor != null) {
				extendFloor(cell.section.columns, floor);
			}
			cells.add(cell);
		}
		return crossings;
	}

	private static void extendFloor(Set<Vec2> connected, Set<Vec2> candidates) {
		Deque<Vec2> pending = new ArrayDeque<>(connected);
		while (!pending.isEmpty()) {
			Vec2 column = pending.remove();
			for (Direction direction : Direction.CARDINALS) {
				Vec2 neighbor = column.clone().add(direction.getVec2());
				if (candidates.contains(neighbor) && connected.add(neighbor)) {
					pending.add(neighbor);
				}
			}
		}
	}

	private Set<Vec2> connectionColumns(Edge edge, Bridge bridge, double angle) {
		Set<Vec2> route = columns(bridge.anchors());
		if (route.isEmpty()) {
			return route;
		}
		double inner;
		double outer;
		double halfAngle;
		if (edge.a.band == edge.b.band) {
			Ring band = edge.a.band;
			inner = band.inner;
			outer = band.outer;
			angle = band.nearestDivider(angle);
			// Remove the entire divider between the bands' edges, without cutting into either circular wall.
			if (route.stream().anyMatch(column -> !band.contains(footprint.radius(column)))) {
				return Collections.emptySet();
			}
			halfAngle = band.dividerHalfAngle + 1.5 / inner;
		} else {
			Ring inside = edge.a.section.ring < edge.b.section.ring ? edge.a.band : edge.b.band;
			Ring outside = inside == edge.a.band ? edge.b.band : edge.a.band;
			inner = inside.outer;
			outer = outside.inner;
			halfAngle = Math.asin(Math.min(1, pathWidth / (2 * inner)));
			for (Vec2 column : route) {
				double radius = footprint.radius(column);
				if (radius >= inner && radius < outer) {
					halfAngle = Math.max(halfAngle, angleDistance(angle, footprint.angle(column.getX(), column.getZ())));
				} else if (!edge.a.section.columns.contains(column) && !edge.b.section.columns.contains(column)) {
					return Collections.emptySet();
				}
			}
		}

		extendFloor(route, wedgeColumns(inner, outer, angle, halfAngle));
		return route;
	}

	private Set<Vec2> wedgeColumns(double inner, double outer, double angle, double halfAngle) {
		Set<Vec2> wedge = new HashSet<>();
		double mid = (inner + outer) / 2;
		double midX = footprint.xAt(mid, angle);
		double midZ = footprint.zAt(mid, angle);
		int reach = (int) Math.ceil((outer - inner) / 2 + 2 * outer * Math.sin(halfAngle / 2));
		int fromX = Math.max(min.getX(), (int) Math.floor(midX) - reach);
		int toX = Math.min(max.getX() - 1, (int) Math.ceil(midX) + reach);
		int fromZ = Math.max(min.getZ(), (int) Math.floor(midZ) - reach);
		int toZ = Math.min(max.getZ() - 1, (int) Math.ceil(midZ) + reach);
		for (int bx = fromX; bx <= toX; bx++) {
			for (int bz = fromZ; bz <= toZ; bz++) {
				double radius = footprint.radius(bx, bz);
				if (radius >= inner && radius < outer && map.getType(bx, bz) == AreaType.FREE &&
						angleDistance(angle, footprint.angle(bx, bz)) <= halfAngle) {
					wedge.add(new Vec2(bx, bz));
				}
			}
		}
		return wedge;
	}

	private static double angleDistance(double a, double b) {
		return Math.abs(Math.IEEEremainder(a - b, FULL_TURN));
	}

	private void findConnections() {
		Deque<Front> pending = new ArrayDeque<>();
		for (Cell cell : cells) {
			Set<Vec2> cellColumns = cell.section.columns;
			Passage passage = new Passage(cell, cell);
			if (!canCarve(cellColumns, passage)) {
				throw new InvalidLayoutException("Two theta sectors touch. Use a wider circle or narrower passages.");
			}
			occupy(cellColumns, passage);
			for (Vec2 column : cell.section.anchors) {
				Front front = new Front(cell, column, null);
				fronts.put(column, front);
				pending.add(front);
			}
		}
		// Flood the walls from the candidate cells. Where two fronts meet, their parent chains
		// give an opening that really connects the cells in the block grid.
		while (!pending.isEmpty()) {
			Front front = pending.remove();
			for (Direction direction : Direction.CARDINALS) {
				Vec2 pos = front.anchor.clone().add(direction.getVec2());
				Front other = fronts.get(pos);
				if (other == null) {
					if (isClear(pos)) {
						Front next = new Front(front.cell, pos, front);
						fronts.put(pos, next);
						pending.add(next);
					}
				} else if (front.cell.id < other.cell.id && front.cell.neighbors(other.cell)) {
					long key = pairKey(front.cell.id, other.cell.id);
					Edge edge = edges.computeIfAbsent(key, ignored -> new Edge(front.cell, other.cell));
					edge.bridges.add(new Bridge(front, other));
				}
			}
		}
		for (Edge edge : edges.values()) {
			edge.bridges.sort(Comparator.comparingInt(Bridge::length));
			edge.a.edges.add(edge);
			edge.b.edges.add(edge);
		}
	}

	private double staggerDividers(Ring[] rings, int ring, double inner, int sectors, double start) {
		double step = FULL_TURN / sectors;
		double extent = Math.asin(Math.min(1, wallWidth / (2 * inner))) + 1 / inner;
		double bestOffset = start;
		double bestOverlap = Double.POSITIVE_INFINITY;
		for (int phase = 0; phase < 12; phase++) {
			double offset = start + phase * step / 12;
			double overlap = 0;
			for (int sector = 0; sector < sectors; sector++) {
				double angle = offset + sector * step;
				double adjacent = ring == 0 ? 0 : dividerOverlap(rings[ring - 1], angle, extent);
				overlap += adjacent;
				if (ring > 1) {
					// Give extra weight to a divider that would extend an existing wall through a third ring.
					double earlier = dividerOverlap(rings[ring - 2], angle, extent);
					overlap += 3 * Math.min(adjacent, earlier);
				}
			}
			if (overlap < bestOverlap) {
				bestOffset = offset;
				bestOverlap = overlap;
			}
		}
		return bestOffset;
	}

	private static double dividerOverlap(Ring band, double angle, double extent) {
		return Math.max(0, band.dividerHalfAngle + extent - band.distanceToDivider(band.sector(angle)));
	}

	private Crossing[] pickCrossings(Ring[] rings, int limit) {
		Crossing[] selected = new Crossing[rings.length];
		int ringSlots = (rings.length + 1) / 4;
		int priorityLimit = (int) Math.ceil(ringSlots * crossingPriority / 100.0);
		limit = Math.min(limit, priorityLimit);
		if (limit == 0) {
			return selected;
		}
		List<Crossing> candidates = new ArrayList<>();
		for (int ring = 1; ring < rings.length - 1; ring++) {
			Ring inside = rings[ring - 1];
			Ring middle = rings[ring];
			Ring outside = rings[ring + 1];
			double opening = Math.asin(Math.min(1, (cornerRadius + 1.25) / inside.outer));
			double rail = opening + Math.asin(Math.min(1, (wallWidth + 0.75) / middle.inner));
			if (rail >= middle.step / 2) {
				continue;
			}
			for (int divider = 0; divider < 4 * middle.sectors; divider++) {
				double angle = middle.rotation + divider * middle.step / 4;
				if (fitsLanding(inside, angle, opening) && fitsLanding(outside, angle, opening)) {
					candidates.add(new Crossing(ring, middle, angle, opening, rail));
				}
			}
		}
		while (limit > 0 && !candidates.isEmpty()) {
			Crossing crossing = candidates.get(random.nextInt(candidates.size()));
			selected[crossing.ring] = crossing;
			Ring band = crossing.band;
			// Move the middle divider to the chosen ray. Its landing bands remain unchanged.
			double rotation = band.rotation + Math.IEEEremainder(crossing.angle - band.rotation, band.step);
			rings[crossing.ring] = new Ring(band.inner, band.outer, band.sectors, rotation, wallWidth);
			limit--;
			// Leave space between crossings so a sector belongs to at most one preconnected group.
			candidates.removeIf(other -> Math.abs(crossing.ring - other.ring) < 4);
		}
		return selected;
	}

	private boolean fitsLanding(Ring band, double angle, double opening) {
		return band.distanceToDivider(band.sector(angle)) > band.dividerHalfAngle + opening + 1 / band.inner;
	}

	private void planCrossing(Crossing crossing) {
		Cell inside = landing(crossing.ring - 1, crossing.angle);
		Cell outside = landing(crossing.ring + 1, crossing.angle);
		if (inside == null || outside == null) {
			throw crossingDoesNotFit();
		}

		Cell corridor = new Cell(cells.size(), crossing.ring, -1, crossing.band);
		double landingDepth = 2 * cornerRadius + 1.25;
		Set<Vec2> floor = wedgeColumns(inside.band.outer - landingDepth, outside.band.inner + landingDepth,
				crossing.angle, crossing.opening);
		Passage passage = new Passage(inside, outside, corridor);
		if (!canCarve(floor, passage) || !hasWideCrossing(inside, outside, null, floor, Collections.emptySet())) {
			throw crossingDoesNotFit();
		}

		Cell side = null;
		Set<Vec2> door = Collections.emptySet();
		if (paths.radialCrossingMode == 1) {
			int firstSide = random.nextBoolean() ? 1 : -1;
			for (int direction : new int[] {firstSide, -firstSide}) {
				double doorAngle = crossing.angle + direction * crossing.rail / 2;
				double overlap = 1.25 / crossing.band.inner;
				Cell candidate = landing(crossing.ring, crossing.angle + direction * (crossing.rail + overlap));
				Set<Vec2> opening = wedgeColumns(crossing.band.inner, crossing.band.outer, doorAngle,
						crossing.rail / 2 + overlap);
				if (candidate != null && canCarve(opening, new Passage(corridor, candidate)) &&
						hasWideCrossing(inside, outside, candidate, floor, opening)) {
					side = candidate;
					door = opening;
					break;
				}
			}
			if (side == null) {
				throw crossingDoesNotFit();
			}
		}

		Set<Vec2> walls = wedgeColumns(crossing.band.inner, crossing.band.outer, crossing.angle, crossing.rail);
		walls.removeAll(floor);
		walls.removeAll(door);
		crossingWalls.addAll(walls);
		occupy(floor, passage);
		corridor.section.columns.addAll(floor);
		cells.add(corridor);
		paths.radialCrossingCount++;
		linkCrossing(corridor, inside, Collections.emptySet());
		linkCrossing(corridor, outside, Collections.emptySet());
		if (side != null) {
			occupy(door, new Passage(corridor, side));
			linkCrossing(corridor, side, door);
		}
	}

	private static void linkCrossing(Cell corridor, Cell landing, Set<Vec2> doorway) {
		preconnect(corridor, landing, doorway);
		corridor.degree++;
		landing.degree++;
	}

	private Cell landing(int ring, double angle) {
		for (Cell cell : cells) {
			if (cell.section.ring == ring && (int) cell.band.sector(angle) == cell.sector) {
				return cell;
			}
		}
		return null;
	}

	private boolean hasWideCrossing(Cell inside, Cell outside, Cell side, Set<Vec2> floor, Set<Vec2> door) {
		Set<Vec2> allowed = new HashSet<>(floor);
		allowed.addAll(door);
		allowed.addAll(inside.section.columns);
		allowed.addAll(outside.section.columns);
		if (side != null) {
			allowed.addAll(side.section.columns);
		}
		Set<Vec2> reached = new HashSet<>(inside.section.anchors);
		Deque<Vec2> pending = new ArrayDeque<>(inside.section.anchors);
		while (!pending.isEmpty()) {
			Vec2 anchor = pending.remove();
			for (Direction direction : Direction.CARDINALS) {
				Vec2 next = anchor.clone().add(direction.getVec2());
				if (!reached.contains(next) && fitsSquare(allowed, next) && reached.add(next)) {
					pending.add(next);
				}
			}
		}
		return outside.section.anchors.stream().anyMatch(reached::contains) &&
				(side == null || side.section.anchors.stream().anyMatch(reached::contains));
	}

	private boolean fitsSquare(Set<Vec2> floor, Vec2 anchor) {
		for (int x = 0; x < pathWidth; x++) {
			for (int z = 0; z < pathWidth; z++) {
				if (!floor.contains(new Vec2(anchor.getX() + x, anchor.getZ() + z))) {
					return false;
				}
			}
		}
		return true;
	}

	private static InvalidLayoutException crossingDoesNotFit() {
		return new InvalidLayoutException("A walled theta crossing does not fit this rotation.");
	}

	private void createRooms() {
		int count = settings.getValue(MazeProperty.ROOM_COUNT);
		if (count == 0) {
			return;
		}
		int size = settings.getValue(MazeProperty.ROOM_SIZE);
		List<Edge> candidates = new ArrayList<>(edges.values());
		Collections.shuffle(candidates, random);
		int room = 0;
		for (Edge edge : candidates) {
			if (room == count) {
				break;
			}
			if (!edge.a.preconnected.isEmpty() || !edge.b.preconnected.isEmpty() || roomWidth(edge) > size) {
				continue;
			}
			Passage passage = new Passage(edge.a, edge.b);
			Set<Vec2> roomColumns = new HashSet<>();
			for (Bridge bridge : edge.bridges) {
				Set<Vec2> opening = connectionColumns(edge, bridge, bridgeAngle(bridge));
				if (!opening.isEmpty() && canCarve(opening, passage)) {
					roomColumns.addAll(opening);
				}
			}
			if (roomColumns.isEmpty()) {
				continue;
			}
			edge.a.section.room = room;
			edge.b.section.room = room++;
			occupy(roomColumns, new Passage(edge.a, edge.b));
			preconnect(edge.a, edge.b, roomColumns);
			edge.a.degree++;
			edge.b.degree++;
		}
	}

	private int roomWidth(Edge edge) {
		int minX = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int minZ = Integer.MAX_VALUE;
		int maxZ = Integer.MIN_VALUE;
		for (Cell cell : new Cell[] {edge.a, edge.b}) {
			for (Vec2 pos : cell.section.columns) {
				minX = Math.min(minX, pos.getX());
				maxX = Math.max(maxX, pos.getX());
				minZ = Math.min(minZ, pos.getZ());
				maxZ = Math.max(maxZ, pos.getZ());
			}
		}
		return Math.max(maxX - minX, maxZ - minZ) + 1;
	}

	private void selectMaze() {
		int elitism = settings.getValue(MazeProperty.E);
		if (elitism == 50 || paths.exits.size() < 2) {
			planMaze();
			return;
		}

		// Keep the footprint, rooms, crossings and marked openings fixed while comparing connection trees.
		int candidateCount = 2 + Math.abs(elitism - 50) / 15;
		List<GrowthLink> best = null;
		int bestSize = 0;
		for (int i = 0; i < candidateCount; i++) {
			try {
				planMaze();
				int size = MazeSolver.findColumnSolution(paths).size();
				if (best == null || (elitism > 50 ? size < bestSize : size > bestSize)) {
					best = new ArrayList<>(growth);
					bestSize = size;
				}
			} catch (InvalidLayoutException ex) {
				if (i + 1 == candidateCount && best == null) {
					throw ex;
				}
			}
			resetGrowth();
		}
		for (GrowthLink link : best) {
			reserveConnection(link.edge, link.columns);
		}
	}

	private void planAlternativeRoutes(int requested, boolean preferSeparation) {
		SolutionRoutes<ColumnPaths.Section> routes = MazeSolver.columnRoutes(paths);
		routes.begin(requested);
		List<Edge> candidates = new ArrayList<>(edges.values());
		Collections.shuffle(candidates, random);
		if (requested == 2 && preferSeparation) {
			routes.prioritizeSeparation(candidates, edge -> edge.a.section, edge -> edge.b.section, 1);
		}
		for (Edge edge : candidates) {
			if (routes.reached(requested)) {
				break;
			}
			routes.tryOpening(edge.a.section, edge.b.section, requested, () -> planOpening(edge));
		}
		routes.require(requested);
	}

	private void resetGrowth() {
		for (GrowthLink link : growth) {
			Edge edge = link.edge;
			edge.a.degree--;
			edge.b.degree--;
			edge.a.section.connections.remove(edge.b.section);
			edge.b.section.connections.remove(edge.a.section);
			for (Vec2 column : link.columns) {
				List<Passage> passages = occupied.get(column);
				passages.remove(link.passage);
				if (passages.isEmpty()) {
					occupied.remove(column);
				}
			}
		}
		growth.clear();
		for (Cell cell : cells) {
			cell.visited = false;
			cell.radialHeading = 0;
		}
		for (Edge edge : edges.values()) {
			edge.blocked = false;
			edge.radialAngle = Double.NaN;
		}
	}

	private void planMaze() {
		GrowthFrontier frontier = new GrowthFrontier(river > 0);
		int visited = visitGroup(cells.get(random.nextInt(cells.size())), frontier);
		while (visited < cells.size()) {
			boolean favorRadial = random.nextInt(100) < crossingPriority;
			boolean followRecent = river > 0 && random.nextInt(100) < river;
			int added = expand(frontier, favorRadial, followRecent);
			if (added == 0) {
				added = expand(frontier, !favorRadial, followRecent);
			}
			if (added == 0) {
				throw new InvalidLayoutException("The theta rings are disconnected. Use a wider circle or smaller wall and path widths.");
			}
			visited += added;
		}
	}

	private int expand(GrowthFrontier frontier, boolean radial, boolean followRecent) {
		if (radial && curliness > 2 && random.nextInt(8) < curliness - 2) {
			int added = expandFrom(frontier, frontier.reversals.queue(followRecent), true, true);
			if (added > 0) {
				return added;
			}
		}
		return expandFrom(frontier, (radial ? frontier.radial : frontier.arc).queue(followRecent), radial, false);
	}

	private int expandFrom(GrowthFrontier frontier, PriorityQueue<GrowthEntry> queue, boolean radial, boolean reverse) {
		while (!queue.isEmpty()) {
			GrowthEntry entry = queue.remove();
			Cell current = entry.cell;
			if (entry.degree != current.degree) {
				continue;
			}
			List<Edge> choices = new ArrayList<>();
			for (Edge edge : current.edges) {
				Cell next = edge.other(current);
				if (!next.visited && !edge.blocked && (current.band != next.band) == radial &&
						(!reverse || current.radialHeading * radialHeading(current, next) < 0)) {
					choices.add(edge);
				}
			}
			Edge edge = chooseOpening(choices);
			if (edge == null) {
				continue;
			}

			frontier.add(current);
			Cell next = edge.other(current);
			int heading = radialHeading(current, next);
			next.radialHeading = heading == 0 ? current.radialHeading : heading;
			return visitGroup(next, frontier);
		}
		return 0;
	}

	// Preconnected sectors (a room or a walled crossing) enter the spanning tree together.
	private int visitGroup(Cell first, GrowthFrontier frontier) {
		Deque<Cell> group = new ArrayDeque<>();
		group.add(first);
		first.visited = true;
		int count = 0;
		while (!group.isEmpty()) {
			Cell cell = group.removeFirst();
			cell.frontierOrder = random.nextInt();
			cell.visitOrder = frontier.nextVisitOrder++;
			frontier.add(cell);
			count++;
			for (Cell attached : cell.preconnected) {
				if (!attached.visited) {
					attached.visited = true;
					int heading = radialHeading(cell, attached);
					attached.radialHeading = heading == 0 ? cell.radialHeading : heading;
					group.add(attached);
				}
			}
		}
		return count;
	}

	private static void preconnect(Cell a, Cell b, Set<Vec2> columns) {
		a.preconnected.add(b);
		b.preconnected.add(a);
		a.section.connect(b.section, columns);
	}

	private double bridgeAngle(Bridge bridge) {
		double x = (bridge.a.anchor.getX() + (double) bridge.b.anchor.getX()) / 2 + halfWidth;
		double z = (bridge.a.anchor.getZ() + (double) bridge.b.anchor.getZ()) / 2 + halfWidth;
		return footprint.angle(x, z);
	}

	private static int radialHeading(Cell from, Cell to) {
		return Integer.compare(to.section.ring, from.section.ring);
	}

	private Edge chooseOpening(List<Edge> choices) {
		Collections.shuffle(choices, random);
		for (Edge edge : choices) {
			if (planOpening(edge)) {
				return edge;
			}
			edge.blocked = true;
		}
		return null;
	}

	private boolean planOpening(Edge edge) {
		int shortest = edge.bridges.get(0).length();
		int near = 1;
		while (near < edge.bridges.size() && edge.bridges.get(near).length() <= shortest + 1) {
			near++;
		}
		List<Bridge> candidates = new ArrayList<>(edge.bridges);
		Collections.shuffle(candidates.subList(0, near), random);
		Passage passage = new Passage(edge.a, edge.b);
		for (Bridge bridge : candidates) {
			double angle = bridgeAngle(bridge);
			if (edge.a.band != edge.b.band && (continuesThrough(edge.a, edge.b, angle) || continuesThrough(edge.b, edge.a, angle))) {
				continue;
			}
			Set<Vec2> opening = connectionColumns(edge, bridge, angle);
			if (!opening.isEmpty() && canCarve(opening, passage)) {
				reserveConnection(edge, opening);
				if (edge.a.band != edge.b.band) {
					edge.radialAngle = angle;
				}
				return true;
			}
		}
		return false;
	}


	// Ordinary ring links may end in a sector, but cannot line up into an open-sided through corridor.
	private boolean continuesThrough(Cell from, Cell to, double angle) {
		int step = to.section.ring - from.section.ring;
		for (Edge existing : from.edges) {
			Cell other = existing.other(from);
			if (!Double.isNaN(existing.radialAngle) && other.section.ring - from.section.ring == -step &&
					angleDistance(angle, existing.radialAngle) * from.band.inner <= pathWidth) {
				return true;
			}
		}
		return false;
	}

	private void planExit(Vec2 exit, List<Vec2> markedExits) {
		boolean inner = footprint.isInnerRim(exit);
		if (map.getType(exit) != AreaType.WALL || (!inner && !footprint.isOuterRim(exit))) {
			throw new InvalidLayoutException("Mark theta openings on the inner or outer rim.");
		}
		Front approach = null;
		Set<Vec2> opening = null;
		Set<Vec2> approachAnchors = null;
		int shortest = Integer.MAX_VALUE;
		for (Direction direction : Direction.CARDINALS) {
			Vec2 step = direction.getVec2();
			if (map.getType(exit.clone().sub(step)) != null) {
				continue;
			}
			// Offset the stripe along the rim so the marked block can be on either side of its center.
			int acrossX = Math.abs(step.getZ());
			int acrossZ = Math.abs(step.getX());
			for (int depth = 0; depth < shortest; depth++) {
				Vec2 inside = exit.clone().add(step.getX() * depth, step.getZ() * depth);
				if (map.getType(inside) == null) {
					break;
				}
				for (int offset = 0; offset < pathWidth; offset++) {
					int centeredOffset = (offset + (pathWidth - 1) / 2) % pathWidth;
					Vec2 edge = inside.clone().sub(acrossX * centeredOffset, acrossZ * centeredOffset);
					Vec2 anchor = edge.clone().add(Math.min(0, step.getX()) * (pathWidth - 1),
							Math.min(0, step.getZ()) * (pathWidth - 1));
					Front candidate = fronts.get(anchor);
					if (candidate == null || depth + candidate.distance >= shortest) {
						continue;
					}
					Set<Vec2> rim = traceRim(edge, step, acrossX, acrossZ, depth + pathWidth + 2, inner);
					if (rim == null || !rim.contains(exit) ||
							markedExits.stream().anyMatch(mark -> !mark.equals(exit) && rim.contains(mark))) {
						continue;
					}
					Set<Vec2> anchors = new HashSet<>();
					candidate.addApproach(anchors);
					Set<Vec2> entranceColumns = columns(anchors);
					entranceColumns.addAll(rim);
					if (canCarve(entranceColumns, new Passage(candidate.cell, candidate.cell))) {
						shortest = depth + candidate.distance;
						opening = rim;
						approach = candidate;
						approachAnchors = anchors;
					}
				}
			}
		}
		if (approach == null) {
			throw new InvalidLayoutException("The marked opening " + exit +
					" cannot reach a theta ring at the current path width. Move it along the rim or use a wider footprint.");
		}
		approach.cell.degree++;
		Set<Vec2> entranceColumns = columns(approachAnchors);
		entranceColumns.addAll(opening);
		occupy(entranceColumns, new Passage(approach.cell, approach.cell));
		paths.exits.put(exit, new ColumnPaths.Opening(approach.cell.section, approach.anchor, approachAnchors, opening));
	}

	// The flat cross-section ends at different depths along a stepped circular rim.
	private Set<Vec2> traceRim(Vec2 edge, Vec2 inward, int acrossX, int acrossZ, int limit, boolean inner) {
		Set<Vec2> opening = new HashSet<>();
		for (int offset = 0; offset < pathWidth; offset++) {
			Vec2 column = edge.clone().add(acrossX * offset, acrossZ * offset);
			int distance = 0;
			while (map.getType(column) != null && distance <= limit) {
				opening.add(column);
				column = column.clone().sub(inward);
				distance++;
			}
			if (map.getType(column) != null || footprint.isCutout(column) != inner) {
				return null;
			}
		}
		return opening;
	}

	private void reserveConnection(Edge edge, Set<Vec2> columns) {
		Passage passage = new Passage(edge.a, edge.b);
		occupy(columns, passage);
		edge.a.section.connect(edge.b.section, columns);
		edge.a.degree++;
		edge.b.degree++;
		growth.add(new GrowthLink(edge, columns, passage));
	}

	private void paintApproach(Set<Vec2> anchors, boolean room) {
		PathTypeForLoot type = room ? PathTypeForLoot.ROOM : PathTypeForLoot.HALLWAY;
		anchors.forEach(anchor -> pave(anchor, type));
	}

	private Set<Vec2> columns(Iterable<Vec2> anchors) {
		Set<Vec2> result = new HashSet<>();
		anchors.forEach(anchor -> paths.forEachColumn(anchor, result::add));
		return result;
	}

	private void occupy(Set<Vec2> columns, Passage passage) {
		for (Vec2 column : columns) {
			occupied.computeIfAbsent(column, ignored -> new ArrayList<>(1)).add(passage);
		}
	}

	// Check the actual rasterized opening, including side contacts that would create a shortcut.
	private boolean canCarve(Set<Vec2> columns, Passage passage) {
		for (Vec2 column : columns) {
			if (crossingWalls.contains(column) || touchesUnrelated(column, passage)) {
				return false;
			}
			for (Direction direction : Direction.CARDINALS) {
				if (touchesUnrelated(column.clone().add(direction.getVec2()), passage)) {
					return false;
				}
			}
		}
		return true;
	}

	private boolean touchesUnrelated(Vec2 column, Passage passage) {
		List<Passage> neighbors = occupied.get(column);
		return neighbors != null && neighbors.stream().anyMatch(other -> !other.sharesCell(passage));
	}


	private void pave(Vec2 anchor, PathTypeForLoot type) {
		if (!pavedAnchors.add(anchor) && type == PathTypeForLoot.HALLWAY) {
			return;
		}
		paths.forEachColumn(anchor, column -> paintColumn(column, type));
	}

	private void paintColumn(Vec2 column, PathTypeForLoot type) {
		map.setType(column, AreaType.PATH);
		if (type == PathTypeForLoot.ROOM ||
				type == PathTypeForLoot.DEAD_END && map.getLootType(column) != PathTypeForLoot.ROOM) {
			map.setLootType(column, type);
		}
	}

	// A summed-area table lets the flood reject squares crossing a rim or the solid core in constant time.
	private void indexClearance(double coreRadius) {
		blockedPrefix = new int[max.getX() - min.getX() + 1][max.getZ() - min.getZ() + 1];
		for (int x = 1; x < blockedPrefix.length; x++) {
			for (int z = 1; z < blockedPrefix[x].length; z++) {
				int columnX = min.getX() + x - 1;
				int columnZ = min.getZ() + z - 1;
				boolean solid = map.getType(columnX, columnZ) != AreaType.FREE ||
						footprint.radius(columnX, columnZ) < coreRadius;
				blockedPrefix[x][z] = blockedPrefix[x - 1][z] + blockedPrefix[x][z - 1] - blockedPrefix[x - 1][z - 1] + (solid ? 1 : 0);
			}
		}
	}

	private boolean isClear(Vec2 anchor) {
		int x = anchor.getX() - min.getX();
		int z = anchor.getZ() - min.getZ();
		int endX = x + pathWidth;
		int endZ = z + pathWidth;
		return x >= 0 && z >= 0 && endX < blockedPrefix.length && endZ < blockedPrefix[0].length &&
				blockedPrefix[endX][endZ] - blockedPrefix[x][endZ] - blockedPrefix[endX][z] + blockedPrefix[x][z] == 0;
	}

	private static InvalidLayoutException tooSmall() {
		return new InvalidLayoutException("The theta footprint is too small for the current wall and path widths.");
	}

	private static long pairKey(int first, int second) {
		return ((long) first << 32) | (second & 0xffffffffL);
	}

	private static final class GrowthLink {
		final Edge edge;
		final Set<Vec2> columns;
		final Passage passage;

		GrowthLink(Edge edge, Set<Vec2> columns, Passage passage) {
			this.edge = edge;
			this.columns = columns;
			this.passage = passage;
		}
	}

	private static final class GrowthFrontier {
		final GrowthQueue radial;
		final GrowthQueue arc;
		final GrowthQueue reversals;
		int nextVisitOrder;

		GrowthFrontier(boolean riverEnabled) {
			radial = new GrowthQueue(riverEnabled);
			arc = new GrowthQueue(riverEnabled);
			reversals = new GrowthQueue(riverEnabled);
		}

		void add(Cell cell) {
			GrowthEntry entry = new GrowthEntry(cell);
			radial.add(entry);
			arc.add(entry);
			if (cell.radialHeading != 0) {
				reversals.add(entry);
			}
		}
	}

	private static final class GrowthQueue {
		private static final Comparator<GrowthEntry> BRANCH_ORDER = Comparator.<GrowthEntry>comparingInt(entry -> entry.degree)
				.reversed().thenComparingInt(entry -> entry.cell.frontierOrder);
		private static final Comparator<GrowthEntry> RECENT_ORDER = Comparator.<GrowthEntry>comparingInt(entry -> entry.cell.visitOrder)
				.reversed();
		private final PriorityQueue<GrowthEntry> branches = new PriorityQueue<>(BRANCH_ORDER);
		private final PriorityQueue<GrowthEntry> recent;

		GrowthQueue(boolean riverEnabled) {
			recent = riverEnabled ? new PriorityQueue<>(RECENT_ORDER) : null;
		}

		void add(GrowthEntry entry) {
			branches.add(entry);
			if (recent != null) {
				recent.add(entry);
			}
		}

		PriorityQueue<GrowthEntry> queue(boolean followRecent) {
			return followRecent ? recent : branches;
		}
	}

	private static final class GrowthEntry {
		final Cell cell;
		final int degree;

		GrowthEntry(Cell cell) {
			this.cell = cell;
			this.degree = cell.degree;
		}
	}

	private static final class Crossing {
		final int ring;
		final Ring band;
		final double angle;
		final double opening;
		final double rail;

		Crossing(int ring, Ring band, double angle, double opening, double rail) {
			this.ring = ring;
			this.band = band;
			this.angle = angle;
			this.opening = opening;
			this.rail = rail;
		}

		boolean covers(double angle, double padding) {
			return angleDistance(this.angle, angle) <= rail + padding;
		}
	}

	private static final class Ring {
		final double inner;
		final double outer;
		final int sectors;
		final double rotation;
		final double step;
		final double dividerHalfAngle;

		Ring(double inner, double outer, int sectors, double rotation, int wallWidth) {
			this.inner = inner;
			this.outer = outer;
			this.sectors = sectors;
			this.rotation = rotation;
			this.step = FULL_TURN / sectors;
			this.dividerHalfAngle = Math.asin(Math.min(1, wallWidth / (2 * inner)));
		}

		double sector(double angle) {
			double turn = (angle - rotation) / FULL_TURN;
			return (turn - Math.floor(turn)) * sectors;
		}

		double distanceToDivider(double sector) {
			return Math.abs(sector - Math.rint(sector)) * step;
		}

		double nearestDivider(double angle) {
			return rotation + Math.rint((angle - rotation) / step) * step;
		}

		boolean contains(double radius) {
			return radius >= inner && radius < outer;
		}
	}

	private static final class Cell {
		final int id;
		final ColumnPaths.Section section;
		final int sector;
		final Ring band;
		final List<Edge> edges = new ArrayList<>();
		final List<Cell> preconnected = new ArrayList<>();
		int degree;
		int frontierOrder;
		int visitOrder;
		int radialHeading;
		boolean visited;

		Cell(int id, int ring, int sector, Ring band) {
			this.id = id;
			this.section = new ColumnPaths.Section(ring);
			this.sector = sector;
			this.band = band;
		}

		boolean neighbors(Cell other) {
			if (band != other.band) {
				return Math.abs(section.ring - other.section.ring) == 1;
			}
			int difference = Math.abs(sector - other.sector);
			return difference == 1 || difference == band.sectors - 1;
		}
	}

	private static final class Front {
		final Cell cell;
		final Vec2 anchor;
		final Front parent;
		final int distance;

		Front(Cell cell, Vec2 anchor, Front parent) {
			this.cell = cell;
			this.anchor = anchor;
			this.parent = parent;
			distance = parent == null ? 0 : parent.distance + 1;
		}

		void addApproach(Set<Vec2> anchors) {
			for (Front step = this; step.parent != null; step = step.parent) {
				anchors.add(step.anchor);
			}
		}
	}

	private static final class Passage {
		final Cell a;
		final Cell b;
		final Cell crossing;

		Passage(Cell a, Cell b) {
			this(a, b, null);
		}

		Passage(Cell a, Cell b, Cell crossing) {
			this.a = a;
			this.b = b;
			this.crossing = crossing;
		}

		boolean sharesCell(Passage other) {
			return other.contains(a) || other.contains(b) || other.contains(crossing);
		}

		private boolean contains(Cell cell) {
			return cell != null && (cell == a || cell == b || cell == crossing);
		}
	}

	private static final class Edge {
		final Cell a;
		final Cell b;
		final List<Bridge> bridges = new ArrayList<>();
		boolean blocked;
		double radialAngle = Double.NaN;

		Edge(Cell a, Cell b) {
			this.a = a;
			this.b = b;
		}

		Cell other(Cell cell) {
			return cell == a ? b : a;
		}
	}

	private static final class Bridge {
		final Front a;
		final Front b;

		Bridge(Front a, Front b) {
			this.a = a;
			this.b = b;
		}

		Set<Vec2> anchors() {
			Set<Vec2> anchors = new HashSet<>();
			a.addApproach(anchors);
			b.addApproach(anchors);
			return anchors;
		}

		int length() {
			return a.distance + b.distance;
		}
	}
}
