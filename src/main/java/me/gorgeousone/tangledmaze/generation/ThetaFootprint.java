package me.gorgeousone.tangledmaze.generation;

import me.gorgeousone.tangledmaze.util.Direction;
import me.gorgeousone.tangledmaze.util.Vec2;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Geometry inferred from the existing circle selection and optional inner cut. */
final class ThetaFootprint {
	private final double centerX;
	private final double centerZ;
	private final double outerRadius;
	private final double innerRadius;
	private final Set<Vec2> cutout = new HashSet<>();

	ThetaFootprint(MazeMap map, List<Vec2> exits) {
		Vec2 min = map.getMin();
		Vec2 max = map.getMax();
		int diameter = max.getX() - min.getX();
		if (diameter != max.getZ() - min.getZ() || diameter < 3) {
			throw new InvalidLayoutException("Select a circle with equal width and length for a theta maze.");
		}
		centerX = (min.getX() + (double) max.getX() - 1) / 2;
		centerZ = (min.getZ() + (double) max.getZ() - 1) / 2;
		outerRadius = (diameter - 1) / 2.0 + 0.25;

		double farthestMissing = 0;
		double firstFreeRadius = Double.POSITIVE_INFINITY;
		for (int x = min.getX(); x < max.getX(); x++) {
			for (int z = min.getZ(); z < max.getZ(); z++) {
				Vec2 pos = new Vec2(x, z);
				double radius = radius(pos);
				if (map.getType(pos) == AreaType.FREE) {
					firstFreeRadius = Math.min(firstFreeRadius, radius);
				}
				if (map.getType(pos) != null && radius > outerRadius) {
					throw new InvalidLayoutException("Use the circle wand for the outer theta boundary.");
				}
				if (map.getType(pos) == null && radius <= outerRadius) {
					cutout.add(pos);
					farthestMissing = Math.max(farthestMissing, radius);
				}
			}
		}
		if (!cutout.isEmpty()) {
			validateCut(cutout);
			List<Double> rimRadii = new ArrayList<>();
			for (Vec2 pos : cutout) {
				for (Direction direction : Direction.CARDINALS) {
					Vec2 rim = pos.clone().add(direction.getVec2());
					if (radius(rim) > outerRadius || map.getType(rim) == AreaType.FREE) {
						throw new InvalidLayoutException("Leave a complete inner rim inside the outer circle.");
					}
					if (map.getType(rim) == AreaType.WALL) {
						rimRadii.add(radius(rim));
					}
				}
			}
			innerRadius = Math.max(firstFreeRadius,
				rimRadii.stream().mapToDouble(Double::doubleValue).average().orElse(farthestMissing));
			if (exits.stream().noneMatch(this::isInnerRim)) {
				throw new InvalidLayoutException("Mark at least one opening on the inner rim with the exit wand.");
			}
		} else {
			innerRadius = 0;
		}
	}

	private void validateCut(Set<Vec2> cutout) {
		int minX = cutout.stream().mapToInt(Vec2::getX).min().getAsInt();
		int maxX = cutout.stream().mapToInt(Vec2::getX).max().getAsInt();
		int minZ = cutout.stream().mapToInt(Vec2::getZ).min().getAsInt();
		int maxZ = cutout.stream().mapToInt(Vec2::getZ).max().getAsInt();
		double cutCenterX = (minX + (double) maxX) / 2;
		double cutCenterZ = (minZ + (double) maxZ) / 2;
		if (maxX - minX != maxZ - minZ ||
				Math.abs(cutCenterX - centerX) > 0.5 || Math.abs(cutCenterZ - centerZ) > 0.5) {
			throw new InvalidLayoutException("Cut one concentric inner circle for a doughnut-shaped theta maze.");
		}
		// A circular clip excludes a column from its removable interior if any of its eight neighbors leave the circle.
		double cutRadius = (maxX - minX) / 2.0 + 1.25;
		if (!matchesCut(minX, maxX, minZ, maxZ, cutCenterX, cutCenterZ, cutRadius) &&
				!matchesCut(minX, maxX, minZ, maxZ, cutCenterX, cutCenterZ, cutRadius + 1)) {
			throw new InvalidLayoutException("Use a circular wand selection for the inner theta cut.");
		}
	}

	private boolean matchesCut(int minX, int maxX, int minZ, int maxZ,
	                           double cutCenterX, double cutCenterZ, double cutRadius) {
		for (int x = minX - 1; x <= maxX + 1; x++) {
			for (int z = minZ - 1; z <= maxZ + 1; z++) {
				double cornerX = Math.abs(x - cutCenterX) + 1;
				double cornerZ = Math.abs(z - cutCenterZ) + 1;
				boolean inside = Math.hypot(cornerX, cornerZ) <= cutRadius;
				if (inside != cutout.contains(new Vec2(x, z))) {
					return false;
				}
			}
		}
		return true;
	}

	boolean isCutout(Vec2 column) {
		return cutout.contains(column);
	}

	boolean isInnerRim(Vec2 exit) {
		for (Direction direction : Direction.CARDINALS) {
			if (cutout.contains(exit.clone().add(direction.getVec2()))) {
				return true;
			}
		}
		return false;
	}

	boolean isOuterRim(Vec2 column) {
		for (Direction direction : Direction.CARDINALS) {
			if (radius(column.clone().add(direction.getVec2())) > outerRadius) {
				return true;
			}
		}
		return false;
	}

	double radius(Vec2 pos) {
		return radius(pos.getX(), pos.getZ());
	}

	double radius(double x, double z) {
		return Math.hypot(x - centerX, z - centerZ);
	}

	double angle(double x, double z) {
		double angle = Math.atan2(z - centerZ, x - centerX);
		return angle < 0 ? angle + 2 * Math.PI : angle;
	}

	double xAt(double radius, double angle) {
		return centerX + radius * Math.cos(angle);
	}

	double zAt(double radius, double angle) {
		return centerZ + radius * Math.sin(angle);
	}

	double outerRadius() {
		return outerRadius;
	}

	double startRadius(int wallWidth) {
		return cutout.isEmpty() ? Math.max(1.5, wallWidth) : innerRadius;
	}

	double floodStart(double ringStart) {
		return cutout.isEmpty() ? ringStart : ringStart - 2;
	}
}
