package me.gorgeousone.tangledmaze.maze;

import java.util.Locale;

public enum MazeType {
	GRID, THETA;

	public String commandName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static MazeType match(String name) {
		for (MazeType type : values()) {
			if (type.commandName().equalsIgnoreCase(name)) {
				return type;
			}
		}
		return null;
	}
}
