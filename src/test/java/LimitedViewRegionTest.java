package me.gorgeousone.tangledmaze.view;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.BitSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LimitedViewRegionTest {
	@Test
	void clipsTheMaskToTheArenaAndUsesFloorDivisionForNegativeChunks() {
		UUID world = UUID.randomUUID();
		LimitedViewRegion region = new LimitedViewRegion(world, -17, -4, -16, 34, 8, 34, -4, 6, 1, null, Material.STONE);
		assertTrue(region.intersects(-2, -1));
		assertFalse(region.intersects(-3, -1));
		assertFalse(region.intersects(-2, -2));
		assertTrue(region.contains(-17, -4, -16));
		assertTrue(region.contains(34, 8, 34));
		assertFalse(region.contains(-17, -5, -16));
		assertFalse(region.contains(35, 8, 34));
	}

	@Test
	void revealsOnlyNearbyChunksAtMazeHeightAndInTheSameWorld() {
		UUID world = UUID.randomUUID();
		LimitedViewRegion region = new LimitedViewRegion(world, -64, 60, -64, 64, 78, 64, 61, 70, 1, null, Material.STONE);
		LimitedViewPosition viewer = new LimitedViewPosition(world, -1, 62, -16, false, false);
		assertTrue(region.reveals(viewer, 0, -2));
		assertFalse(region.reveals(viewer, 1, -2));
		assertFalse(region.reveals(new LimitedViewPosition(world, -1, 71, -16, false, false), 0, -2));
		assertFalse(region.reveals(new LimitedViewPosition(world, -1, 60, -16, false, false), 0, -2));
		assertFalse(region.reveals(new LimitedViewPosition(UUID.randomUUID(), -1, 62, -16, false, false), 0, -2));
		assertFalse(region.reveals(null, 0, -2));
	}

	@Test
	void footprintSurvivesReloadWithAnUnmaskedCutoutAndEmptyChunk() {
		UUID world = UUID.randomUUID();
		BitSet footprint = new BitSet();
		footprint.set(0);
		footprint.set(31 * 32 + 31);
		LimitedViewRegion region = new LimitedViewRegion(world, -16, 61, -16, 15, 67, 15, 61, 67, 1, footprint, Material.STONE);
		LimitedViewRegion restored = new LimitedViewRegion(world, -16, 61, -16, 15, 67, 15, 61, 67, 1,
				LimitedViewRegion.decodeFootprint(region.encodeFootprint()), Material.STONE);

		assertTrue(restored.contains(-16, 62, -16));
		assertTrue(restored.contains(15, 62, 15));
		assertFalse(restored.contains(0, 62, 0));
		assertFalse(restored.intersects(0, -1));
		assertTrue(restored.intersects(0, 0));
	}

	@Test
	void bypassCanRevealFromOutsideTheRevealBandAndInSpectatorMode() {
		UUID world = UUID.randomUUID();
		LimitedViewRegion region = new LimitedViewRegion(world, 0, 60, 0, 95, 68, 95, 61, 68, 1, null, Material.STONE);
		LimitedViewPosition spectator = new LimitedViewPosition(world, 0, 62, 0, true, false);
		LimitedViewPosition staff = new LimitedViewPosition(world, 0, 130, 0, true, true);
		assertFalse(region.reveals(spectator, 0, 0));
		assertTrue(region.reveals(staff, 5, 5));
		assertFalse(region.reveals(new LimitedViewPosition(UUID.randomUUID(), 0, 130, 0, true, true), 5, 5));
	}
}
