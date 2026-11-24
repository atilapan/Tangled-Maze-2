package me.gorgeousone.tangledmaze.view;

import me.gorgeousone.tangledmaze.generation.AreaType;
import me.gorgeousone.tangledmaze.generation.MazeMap;
import me.gorgeousone.tangledmaze.util.Direction;
import me.gorgeousone.tangledmaze.util.Vec2;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Discovery follows the rasterized openings, including the walls around theta crossings. */
final class DiscoveryLayout {
	static final int MODE = 3;
	static final int SOLID = Integer.MIN_VALUE;
	private static final int SIGHT_DISTANCE = 48;
	private static final int REVEAL_BUFFER = 2;
	private static final int APPROACH_DISTANCE = 6;
	private static final int MAX_MOVEMENT = 3;

	private final int minX, minZ, width, depth;
	final int wallWidth;
	private final int[] floor;
	private final SectorTopology topology;
	private final BitSet entrances;
	private final Map<UUID, Progress> players = new ConcurrentHashMap<>();
	private boolean dirty;

	DiscoveryLayout(int minX, int minZ, int width, int depth, int[] floor, BitSet entrances, SectorTopology topology) {
		this(minX, minZ, width, depth, floor, entrances, topology, 1);
	}

	DiscoveryLayout(int minX, int minZ, int width, int depth, int[] floor, BitSet entrances, SectorTopology topology,
	                int wallWidth) {
		if (floor.length != Math.multiplyExact(width, depth) || entrances.isEmpty() || entrances.length() > floor.length) {
			throw new IllegalArgumentException("Invalid discovery layout.");
		}
		this.minX = minX;
		this.minZ = minZ;
		this.width = width;
		this.depth = depth;
		this.floor = floor;
		this.wallWidth = wallWidth;
		this.topology = topology;
		this.entrances = entrances;
	}

	static DiscoveryLayout capture(MazeMap map, Vec2 entrance, int wallWidth) throws IOException {
		Vec2 min = map.getMin();
		Vec2 max = map.getMax();
		int width = max.getX() - min.getX();
		int depth = max.getZ() - min.getZ();
		int[] floor = new int[Math.multiplyExact(width, depth)];
		Arrays.fill(floor, SOLID);
		BitSet boundary = new BitSet(floor.length);
		for (int z = min.getZ(); z < max.getZ(); z++) {
			for (int x = min.getX(); x < max.getX(); x++) {
				if (map.getType(x, z) != AreaType.PATH) {
					continue;
				}
				int index = (z - min.getZ()) * width + x - min.getX();
				floor[index] = map.getY(x, z);
				if (map.getType(x - 1, z) == null || map.getType(x + 1, z) == null
						|| map.getType(x, z - 1) == null || map.getType(x, z + 1) == null) {
					boundary.set(index);
				}
			}
		}
		int start = (entrance.getZ() - min.getZ()) * width + entrance.getX() - min.getX();
		if (!map.contains(entrance) || !boundary.get(start)) {
			throw new IOException("Discovery mode needs the first marked opening on a walkable maze boundary.");
		}
		BitSet entrances = new BitSet(floor.length);
		ArrayDeque<Integer> pending = new ArrayDeque<>();
		pending.add(start);
		boundary.clear(start);
		while (!pending.isEmpty()) {
			int index = pending.removeFirst();
			entrances.set(index);
			int x = index % width;
			int z = index / width;
			for (Direction direction : Direction.CARDINALS) {
				int nextX = x + direction.getX();
				int nextZ = z + direction.getZ();
				int next = nextZ * width + nextX;
				if (nextX >= 0 && nextX < width && nextZ >= 0 && nextZ < depth && boundary.get(next)) {
					boundary.clear(next);
					pending.add(next);
				}
			}
		}
		return new DiscoveryLayout(min.getX(), min.getZ(), width, depth, floor, entrances, SectorTopology.capture(map, floor), wallWidth);
	}

	BitSet visible(UUID player) {
		Progress progress = player == null ? null : players.get(player);
		return progress == null ? null : progress.visible;
	}

	/** Runs on the server thread. Published bitsets are replaced rather than mutated. */
	BitSet discover(LimitedViewRegion region, UUID player, int x, int y, int z) {
		int current = index(x, z);
		Progress progress = players.get(player);
		int origin = -1;
		if (atFloor(current, y)) {
			if (entrances.get(current) || (progress != null && progress.last >= 0
					&& (progress.visible.get(current) || canWalk(progress.last, current)))) {
				origin = current;
			}
		} else if (x >= minX - APPROACH_DISTANCE && x < minX + width + APPROACH_DISTANCE
				&& z >= minZ - APPROACH_DISTANCE && z < minZ + depth + APPROACH_DISTANCE
				&& !region.containsColumn(x, z)) {
			origin = entranceAhead(region, x, y, z);
		}

		if (origin < 0) {
			// A jump, wall edge or missed movement sample can put a walking player off the raster briefly.
			if (!region.containsColumn(x, z)) {
				forgetPosition(player);
			}
			return null;
		}
		if (progress == null) {
			progress = new Progress();
			players.put(player, progress);
		}
		int standing = current == origin ? current : -1;
		if (progress.last == standing && progress.origin == origin) {
			return null;
		}

		dirty = true;
		int priorStanding = progress.last;
		progress.last = standing;
		int priorOrigin = progress.origin;
		progress.origin = origin;
		if (topology != null && topology.owner(priorOrigin) == topology.owner(origin)
				&& (standing < 0 || priorStanding >= 0)) {
			return null;
		}
		BitSet found = topology == null ? sightlines(region, origin) : topology.revealFrom(origin, standing >= 0);
		revealWalls(region, found);
		found.andNot(progress.visible);
		if (found.isEmpty()) {
			return null;
		}
		BitSet published = (BitSet) progress.visible.clone();
		published.or(found);
		progress.visible = published;
		return found;
	}

	void forgetPosition(UUID player) {
		Progress progress = players.get(player);
		if (progress != null && (progress.last != -1 || progress.origin != -1)) {
			progress.last = -1;
			progress.origin = -1;
			dirty = true;
		}
	}

	int x(int index) {
		return minX + index % width;
	}

	int z(int index) {
		return minZ + index / width;
	}

	int index(int x, int z) {
		int localX = x - minX;
		int localZ = z - minZ;
		return localX >= 0 && localX < width && localZ >= 0 && localZ < depth ? localZ * width + localX : -1;
	}

	BitSet exteriorWalls(LimitedViewRegion region) {
		BitSet walls = new BitSet();
		for (int z = minZ; z < minZ + depth; z++) {
			for (int x = minX; x < minX + width; x++) {
				if (walkable(index(x, z)) || !region.containsColumn(x, z)) {
					continue;
				}
				for (Direction side : Direction.CARDINALS) {
					int dx = side.getX();
					int dz = side.getZ();
					if (!region.containsColumn(x + dx, z + dz)) {
						revealWallRun(region, walls, x, z, -dx, -dz);
					}
				}
			}
		}
		return walls;
	}

	void expandSavedWalls(LimitedViewRegion region) {
		for (Progress progress : players.values()) {
			BitSet expanded = (BitSet) progress.visible.clone();
			revealWalls(region, expanded);
			if (!expanded.equals(progress.visible)) {
				progress.visible = expanded;
				dirty = true;
			}
		}
	}

	int lowestMaskedY(int x, int z) {
		int column = index(x, z);
		return walkable(column) ? floor[column] + 1 : SOLID;
	}

	private boolean walkable(int index) {
		return index >= 0 && floor[index] != SOLID;
	}

	private boolean atFloor(int index, int y) {
		return walkable(index) && y > floor[index] && y <= floor[index] + 3;
	}

	private int entranceAhead(LimitedViewRegion region, int x, int y, int z) {
		for (Direction direction : Direction.CARDINALS) {
			for (int step = 1; step <= APPROACH_DISTANCE; step++) {
				int nextX = x + direction.getX() * step;
				int nextZ = z + direction.getZ() * step;
				int next = index(nextX, nextZ);
				if (atFloor(next, y) && entrances.get(next)) {
					return next;
				}
				if (region.containsColumn(nextX, nextZ)) {
					break;
				}
			}
		}
		return -1;
	}

	private boolean canWalk(int from, int to) {
		if (from < 0 || Math.abs(x(from) - x(to)) > MAX_MOVEMENT || Math.abs(z(from) - z(to)) > MAX_MOVEMENT) {
			return false;
		}
		return trace(null, null, x(from), z(from), x(to), z(to));
	}

	private BitSet sightlines(LimitedViewRegion region, int origin) {
		BitSet result = new BitSet();
		int x = x(origin);
		int z = z(origin);
		int lowX = Math.max(region.minX, x - SIGHT_DISTANCE);
		int highX = Math.min(region.maxX, x + SIGHT_DISTANCE);
		int lowZ = Math.max(region.minZ, z - SIGHT_DISTANCE);
		int highZ = Math.min(region.maxZ, z + SIGHT_DISTANCE);
		revealFrom(region, result, x, z, lowX, highX, lowZ, highZ, 2, 2);
		// Walking to the edge of the current block can expose a turn before the block position changes.
		for (int offsetX = 1; offsetX <= 3; offsetX += 2) {
			for (int offsetZ = 1; offsetZ <= 3; offsetZ += 2) {
				revealFrom(region, result, x, z, lowX, highX, lowZ, highZ, offsetX, offsetZ);
			}
		}
		// Long, uninterrupted straight views stay visible beyond the local fan.
		trace(region, result, x, z, region.minX, z);
		trace(region, result, x, z, region.maxX, z);
		trace(region, result, x, z, x, region.minZ);
		trace(region, result, x, z, x, region.maxZ);
		extendAlongPassages(result);
		return result;
	}

	private void revealWalls(LimitedViewRegion region, BitSet result) {
		for (int cell = result.nextSetBit(0); cell >= 0; cell = result.nextSetBit(cell + 1)) {
			if (walkable(cell)) {
				int x = x(cell);
				int z = z(cell);
				for (Direction side : Direction.CARDINALS) {
					int dx = side.getX();
					int dz = side.getZ();
					revealWallRun(region, result, x + dx, z + dz, dx, dz);
				}
			}
		}
	}

	private void revealWallRun(LimitedViewRegion region, BitSet result, int x, int z, int dx, int dz) {
		for (int layer = 0; layer < wallWidth; layer++, x += dx, z += dz) {
			if (!region.containsColumn(x, z) || walkable(index(x, z))) {
				break;
			}
			result.set(index(x, z));
		}
	}

	void extendAlongPassages(BitSet visible) {
		BitSet frontier = (BitSet) visible.clone();
		for (int step = 0; step < REVEAL_BUFFER && !frontier.isEmpty(); step++) {
			BitSet next = new BitSet();
			for (int cell = frontier.nextSetBit(0); cell >= 0; cell = frontier.nextSetBit(cell + 1)) {
				if (!walkable(cell)) {
					continue;
				}
				for (Direction direction : Direction.CARDINALS) {
					int neighbor = index(x(cell) + direction.getX(), z(cell) + direction.getZ());
					if (walkable(neighbor) && !visible.get(neighbor)) {
						next.set(neighbor);
					}
				}
			}
			visible.or(next);
			frontier = next;
		}
	}


	private void revealFrom(LimitedViewRegion region, BitSet visible, int x, int z,
	                        int lowX, int highX, int lowZ, int highZ, int offsetX, int offsetZ) {
		for (int edgeX = lowX; edgeX <= highX; edgeX++) {
			trace(region, visible, x, z, edgeX, lowZ, offsetX, offsetZ);
			trace(region, visible, x, z, edgeX, highZ, offsetX, offsetZ);
		}
		for (int edgeZ = lowZ; edgeZ <= highZ; edgeZ++) {
			trace(region, visible, x, z, lowX, edgeZ, offsetX, offsetZ);
			trace(region, visible, x, z, highX, edgeZ, offsetX, offsetZ);
		}
	}

	private boolean trace(LimitedViewRegion region, BitSet visible, int x, int z, int endX, int endZ) {
		return trace(region, visible, x, z, endX, endZ, 2, 2);
	}

	/** Ray origin offsets are quarter blocks. An exact corner must not look through either wall. */
	private boolean trace(LimitedViewRegion region, BitSet visible, int x, int z, int endX, int endZ,
	                      int offsetX, int offsetZ) {
		long deltaX = 4L * (endX - x) + 2 - offsetX;
		long deltaZ = 4L * (endZ - z) + 2 - offsetZ;
		long dx = Math.abs(deltaX);
		long dz = Math.abs(deltaZ);
		int stepX = Long.signum(deltaX);
		int stepZ = Long.signum(deltaZ);
		int firstX = stepX >= 0 ? 4 - offsetX : offsetX;
		int firstZ = stepZ >= 0 ? 4 - offsetZ : offsetZ;
		int crossedX = 0;
		int crossedZ = 0;
		while (true) {
			if (!visit(region, visible, x, z)) {
				return false;
			}
			if (x == endX && z == endZ) {
				return true;
			}
			long nextX = (4L * crossedX + firstX) * dz;
			long nextZ = (4L * crossedZ + firstZ) * dx;
			if (nextX == nextZ) {
				boolean sideX = visit(region, visible, x + stepX, z);
				boolean sideZ = visit(region, visible, x, z + stepZ);
				if (visible == null ? !sideX && !sideZ : !sideX || !sideZ) {
					return false;
				}
			}
			if (nextX <= nextZ) {
				x += stepX;
				crossedX++;
			}
			if (nextZ <= nextX) {
				z += stepZ;
				crossedZ++;
			}
		}
	}

	private boolean visit(LimitedViewRegion region, BitSet visible, int x, int z) {
		int index = index(x, z);
		if (visible != null && region.containsColumn(x, z)) {
			visible.set(index);
		}
		return walkable(index);
	}

	String encode() throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream output = new DataOutputStream(new GZIPOutputStream(bytes))) {
			for (int height : floor) {
				output.writeInt(height);
			}
			byte[] entry = entrances.toByteArray();
			output.writeInt(entry.length);
			output.write(entry);
			if (topology != null) {
				output.writeByte(2);
				topology.write(output);
			}
		}
		return Base64.getEncoder().encodeToString(bytes.toByteArray());
	}

	static DiscoveryLayout decode(String encoded, int minX, int minZ, int width, int depth) throws IOException {
		return decode(encoded, minX, minZ, width, depth, 1);
	}

	static DiscoveryLayout decode(String encoded, int minX, int minZ, int width, int depth, int wallWidth) throws IOException {
		int[] floor = new int[Math.multiplyExact(width, depth)];
		byte[] bytes = Base64.getDecoder().decode(encoded);
		try (DataInputStream input = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes)))) {
			for (int index = 0; index < floor.length; index++) {
				floor[index] = input.readInt();
			}
			int size = input.readInt();
			if (size < 1 || size > ((long) floor.length + 7) / 8) {
				throw new IOException("Invalid discovery entrances.");
			}
			byte[] entrances = new byte[size];
			input.readFully(entrances);
			SectorTopology topology = null;
			int extension = input.read();
			if (extension == 1) {
				// Older builds saved terrain heights for the shallow block mask.
				for (int index = 0; index < floor.length; index++) {
					input.readInt();
				}
			} else if (extension == 2) {
				int[] owners = new int[floor.length];
				for (int index = 0; index < owners.length; index++) {
					owners[index] = input.readInt();
				}
				topology = new SectorTopology(width, depth, owners);
			} else if (extension != -1) {
				throw new IOException("Invalid discovery topology.");
			}
			return new DiscoveryLayout(minX, minZ, width, depth, floor, BitSet.valueOf(entrances), topology, wallWidth);
		}
	}

	Map<UUID, String> encodeProgress() {
		Map<UUID, String> encoded = new HashMap<>();
		players.forEach((id, progress) -> encoded.put(id,
				progress.last + ":" + Base64.getEncoder().encodeToString(progress.visible.toByteArray())));
		return encoded;
	}

	void loadProgress(UUID player, String data) {
		int split = data.indexOf(':');
		if (split < 0) {
			throw new IllegalArgumentException("Invalid discovery progress.");
		}
		int last = Integer.parseInt(data.substring(0, split));
		BitSet visible = BitSet.valueOf(Base64.getDecoder().decode(data.substring(split + 1)));
		if (visible.length() > floor.length || (last != -1 && (last < 0 || last >= floor.length || !walkable(last)))) {
			throw new IllegalArgumentException("Invalid discovery progress.");
		}
		Progress progress = new Progress();
		progress.visible = visible;
		progress.last = last;
		players.put(player, progress);
	}

	boolean isDirty() {
		return dirty;
	}

	private static final class Progress {
		volatile BitSet visible = new BitSet();
		int last = -1;
		int origin = -1;
	}
}
