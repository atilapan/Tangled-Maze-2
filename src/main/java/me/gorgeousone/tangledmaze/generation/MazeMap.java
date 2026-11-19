package me.gorgeousone.tangledmaze.generation;

import me.gorgeousone.tangledmaze.util.Vec2;
import org.bukkit.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A class for laying out the final design of a maze and to finish it off to be ready for building.
 * It stores the locations of the maze blocks with their terrain height. Each location is assigned an area type
 * if it is a wall or path. The grid layout also keeps its original cell map for rectangular operations.
 */
public class MazeMap {
	
	private final World world;
	private final Vec2 mapMin;
	private final Vec2 mapMax;
	private final AreaType[][] areaTypeMap;
	private final int[][] terrainMap;
	private GridMap gridMap;
	private ColumnPaths columnPaths;
	private int columnWallHeight;
	private final Map<Vec2, PathTypeForLoot> lootTypes = new HashMap<>();
	
	public MazeMap(World world, Vec2 min, Vec2 max, int worldMinY) {
		this.world = world;
		this.mapMin = min;
		this.mapMax = max.add(1, 1);
		
		int sizeX = max.getX() - min.getX();
		int sizeZ = max.getZ() - min.getZ();
		areaTypeMap = new AreaType[sizeX][sizeZ];
		terrainMap = new int[sizeX][sizeZ];
		
		if (worldMinY != 0) {
			for (int[] rows : terrainMap) {
				Arrays.fill(rows, worldMinY);
			}
		}
	}
	
	public World getWorld() {
		return world;
	}
	
	public Vec2 getMin() {
		return mapMin.clone();
	}
	
	public Vec2 getMax() {
		return mapMax.clone();
	}
	
	public boolean contains(Vec2 loc) {
		return contains(loc.getX(), loc.getZ());
	}
	
	public boolean contains(int x, int z) {
		return x >= mapMin.getX() && x < mapMax.getX() &&
		       z >= mapMin.getZ() && z < mapMax.getZ();
	}
	
	public AreaType getType(Vec2 loc) {
		return getType(loc.getX(), loc.getZ());
	}
	
	public AreaType getType(int x, int z) {
		if (!contains(x, z)) {
			return null;
		}
		return areaTypeMap[x - mapMin.getX()][z - mapMin.getZ()];
	}
	
	public void setType(Vec2 loc, AreaType type) {
		setType(loc.getX(), loc.getZ(), type);
	}
	
	public void setType(int x, int z, AreaType type) {
		areaTypeMap[x - mapMin.getX()][z - mapMin.getZ()] = type;
	}
	
	public void setType(Vec2 min, Vec2 max, AreaType type) {
		for (int x = min.getX(); x < max.getX(); ++x) {
			for (int z = min.getZ(); z < max.getZ(); ++z) {
				if (contains(x, z)) {
					areaTypeMap[x - mapMin.getX()][z - mapMin.getZ()] = type;
				}
			}
		}
	}
	
	public int getY(Vec2 loc) {
		return getY(loc.getX(), loc.getZ());
	}

	/**
	 * Returns the terrain y height of the maze's floor at a given x and z position
	 */
	public int getY(int x, int z) {
		if (!contains(x, z)) {
			throw new IllegalArgumentException("Position " + x + ", " + z + " out of maze map.");
		}
		return terrainMap[x - mapMin.getX()][z - mapMin.getZ()];
	}
	
	public void setY(Vec2 loc, int y) {
		setY(loc.getX(), loc.getZ(), y);
	}
	
	public void setY(int x, int z, int y) {
		terrainMap[x - mapMin.getX()][z - mapMin.getZ()] = y;
	}
	
	public boolean hasColumnLayout() {
		return columnPaths != null;
	}

	public List<Vec2> getColumnExits() {
		return new ArrayList<>(columnPaths.exits.keySet());
	}

	public List<Collection<Vec2>> getThetaSectors() {
		List<Collection<Vec2>> sectors = new ArrayList<>();
		if (columnPaths == null) {
			return sectors;
		}
		ArrayDeque<ColumnPaths.Section> pending = new ArrayDeque<>();
		Set<ColumnPaths.Section> visited = new HashSet<>();
		columnPaths.exits.values().forEach(opening -> pending.addLast(opening.section));
		while (!pending.isEmpty()) {
			ColumnPaths.Section section = pending.removeFirst();
			if (visited.add(section)) {
				sectors.add(new ArrayList<>(section.columns));
				pending.addAll(section.connections.keySet());
			}
		}
		return sectors;
	}


	ColumnPaths getColumnPaths() {
		return columnPaths;
	}

	void setColumnLayout(ColumnPaths paths, int wallHeight) {
		columnPaths = paths;
		columnWallHeight = wallHeight;
	}

	public int getRadialCrossingCount() {
		return columnPaths.radialCrossingCount;
	}

	public int getRadialCrossingMode() {
		return columnPaths.radialCrossingMode;
	}

	public int getColumnWallHeight() {
		return columnWallHeight;
	}

	public PathTypeForLoot getLootType(Vec2 column) {
		return lootTypes.getOrDefault(column, PathTypeForLoot.HALLWAY);
	}

	void setLootType(Vec2 column, PathTypeForLoot type) {
		lootTypes.put(column, type);
	}

	public GridMap getPathMap() {
		return gridMap;
	}
	
	public void setGridMap(GridMap gridMap) {
		this.gridMap = gridMap;
	}
	
	/**
	 * Switches all area types from FREE and EXIT to WALL and PATH
	 */
	public void flip() {
		for (int x = 0; x < terrainMap.length; ++x) {
			for (int z = 0; z < terrainMap[0].length; ++z) {
				AreaType type = areaTypeMap[x][z];
				
				if (type == null) {
					continue;
				}
				switch (type) {
					case FREE:
						areaTypeMap[x][z] = AreaType.WALL;
						break;
					case EXIT:
						areaTypeMap[x][z] = AreaType.PATH;
						break;
					default:
						break;
				}
			}
		}
	}
}
