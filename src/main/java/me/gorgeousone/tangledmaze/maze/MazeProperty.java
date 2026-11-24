package me.gorgeousone.tangledmaze.maze;

import java.util.Arrays;

/**
 * An enum to distinguish between different properties of a maze.
 */
public enum MazeProperty {
	WALL_HEIGHT(2, 128),
	WALL_WIDTH(1, 64),
	PATH_WIDTH(1, 64),
	CURLINESS(2, 10),
	RADIAL_CROSSING(0, 1, 0),
	CROSSING_PRIORITY(90, 100, 0),
	E(50, 100, 0),
	R(90, 100, 0),
	ROOF_WIDTH(1, 64),
	ROOM_COUNT(0, 100, 0),
	ROOM_SIZE(15, 65, 3),
	SEED(0, 2147483647, 0),
	LIMITED_VIEW(0, 3, 0),
	SOLUTIONS(1, 16);
	
	private final int maxVal;
	private final int minVal;
	private final int defaultVal;

	MazeProperty(int defaultVal, int maxVal) {
		this(defaultVal, maxVal, 1);
	}

	MazeProperty(int defaultVal, int maxVal, int minVal) {
		this.maxVal = maxVal;
		this.defaultVal = defaultVal;
		this.minVal = minVal;
	}

	public int getDefault() {
		return defaultVal;
	}

	public int getMax() {
		return maxVal;
	}

	public int getMin() {
		return minVal;
	}

	public String textName() {
		return toString().toLowerCase().replace("_", " ");
	}

	public String valueLabel(int value) {
		switch (this) {
			case LIMITED_VIEW:
				switch (value) {
					case 1: return "Nearby chunks (1)";
					case 2: return "Nearby chunks (2)";
					case 3: return "Sector discovery";
					default: return "Off";
				}
			case RADIAL_CROSSING:
				return value == 1 ? "One side opening" : "Walls on both sides";
			case SEED:
				return value == 0 ? "Random on each build" : Integer.toString(value);
			default:
				return Integer.toString(value);
		}
	}

	public String commandName() {
		return toString().toLowerCase().replace("_", "");
	}

	public static String[] commandNames() {
		return Arrays.stream(values()).map(MazeProperty::commandName).toArray(String[]::new);
	}

	public static MazeProperty match(String playerInput) {
		for (MazeProperty dimension : MazeProperty.values()) {
			if (dimension.commandName().equalsIgnoreCase(playerInput)) {
				return dimension;
			}
		}
		return null;
	}
}
