package me.gorgeousone.tangledmaze.generation;

import me.gorgeousone.tangledmaze.util.Vec2;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** The carved sectors and their connections. Each anchor expands to a full-width square of columns. */
final class ColumnPaths {
	final int width;
	final int radialCrossingMode;
	int radialCrossingCount;
	final Map<Vec2, Opening> exits = new LinkedHashMap<>();

	ColumnPaths(int width, int radialCrossingMode) {
		this.width = width;
		this.radialCrossingMode = radialCrossingMode;
	}

	void forEachColumn(Vec2 anchor, Consumer<Vec2> action) {
		for (int x = anchor.getX(); x < anchor.getX() + width; x++) {
			for (int z = anchor.getZ(); z < anchor.getZ() + width; z++) {
				action.accept(new Vec2(x, z));
			}
		}
	}

	static final class Section {
		final int ring;
		int room = -1;
		final List<Vec2> anchors = new ArrayList<>();
		final Set<Vec2> columns = new HashSet<>();
		final Map<Section, Set<Vec2>> connections = new LinkedHashMap<>();

		Section(int ring) {
			this.ring = ring;
		}

		void connect(Section other, Set<Vec2> columns) {
			connections.put(other, columns);
			other.connections.put(this, columns);
		}
	}

	static final class Opening {
		final Section section;
		final Vec2 anchor;
		final Set<Vec2> approach;
		final Set<Vec2> rimColumns;

		Opening(Section section, Vec2 anchor, Set<Vec2> approach, Set<Vec2> rimColumns) {
			this.section = section;
			this.anchor = anchor;
			this.approach = approach;
			this.rimColumns = rimColumns;
		}
	}
}