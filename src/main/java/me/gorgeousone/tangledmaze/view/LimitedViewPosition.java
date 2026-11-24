package me.gorgeousone.tangledmaze.view;

import java.util.UUID;

final class LimitedViewPosition {
	final UUID world;
	final int x, y, z, chunkX, chunkZ;
	final boolean spectator, bypass;

	LimitedViewPosition(UUID world, int blockX, int y, int blockZ, boolean spectator, boolean bypass) {
		this.world = world;
		this.chunkX = blockX >> 4;
		this.x = blockX;
		this.y = y;
		this.z = blockZ;
		this.chunkZ = blockZ >> 4;
		this.spectator = spectator;
		this.bypass = bypass;
	}

	boolean sameBlock(LimitedViewPosition other) {
		return matches(other) && x == other.x && z == other.z;
	}

	boolean matches(LimitedViewPosition other) {
		return other != null && world.equals(other.world)
				&& chunkX == other.chunkX && y == other.y && chunkZ == other.chunkZ
				&& spectator == other.spectator && bypass == other.bypass;
	}
}
