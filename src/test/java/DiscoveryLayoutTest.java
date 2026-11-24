package me.gorgeousone.tangledmaze.view;

import me.gorgeousone.tangledmaze.generation.AreaType;
import me.gorgeousone.tangledmaze.generation.MazeMap;
import me.gorgeousone.tangledmaze.util.Vec2;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscoveryLayoutTest {
	private static final int WIDTH = 21;

	@Test
	void entranceRevealsStraightPassageButNotTheCorridorBehindItsWall() throws Exception {
		DiscoveryLayout layout = layout();
		LimitedViewRegion region = region(layout);
		UUID player = UUID.randomUUID();
		assertNull(layout.discover(region, player, 3, 65, 5));
		assertNull(layout.discover(region, player, 0, 72, 3));

		BitSet first = layout.discover(region, player, -1, 65, 3);
		assertTrue(first.get(index(9, 3)));
		assertTrue(first.get(index(4, 4)));
		assertFalse(first.get(index(4, 5)));
		assertNull(layout.visible(UUID.randomUUID()));
		LimitedViewRegion.Mask unexplored = new LimitedViewRegion.Mask(region, null);
		assertFalse(unexplored.contains(4, 64, 3));
		assertTrue(unexplored.contains(4, 65, 3));

		LimitedViewRegion.Mask mask = new LimitedViewRegion.Mask(region, layout.visible(player));
		assertFalse(mask.contains(9, 65, 3));
		assertTrue(mask.contains(4, 65, 5));
	}

	@Test
	void aWallCannotBeCrossedByProximityAndTheBendOpensOnFoot() throws Exception {
		DiscoveryLayout layout = layout();
		LimitedViewRegion region = region(layout);
		UUID player = UUID.randomUUID();
		layout.discover(region, player, 0, 65, 3);
		layout.discover(region, player, 1, 65, 3);
		assertNull(layout.discover(region, player, 2, 65, 5));
		assertFalse(layout.visible(player).get(index(4, 5)));

		for (int x = 0; x <= 10; x++) {
			layout.discover(region, player, x, 65, 3);
		}
		layout.discover(region, player, 10, 65, 4);
		layout.discover(region, player, 10, 65, 5);
		assertTrue(layout.visible(player).get(index(4, 5)));
		assertTrue(layout.visible(player).get(index(4, 3)));
	}

	@Test
	void teleportKeepsHistoryButDoesNotUnlockTheDestination() throws Exception {
		DiscoveryLayout layout = layout();
		LimitedViewRegion region = region(layout);
		UUID player = UUID.randomUUID();
		layout.discover(region, player, 0, 65, 3);
		BitSet known = layout.visible(player);
		layout.forgetPosition(player);
		assertNull(layout.discover(region, player, 10, 65, 5));
		assertEquals(known, layout.visible(player));
		assertFalse(known.get(index(2, 5)));
	}

	@Test
	void reloadRetainsDiscoveryAndNewBuildStartsEmpty() throws Exception {
		DiscoveryLayout original = layout();
		UUID player = UUID.randomUUID();
		original.discover(region(original), player, 0, 65, 3);
		DiscoveryLayout loaded = DiscoveryLayout.decode(original.encode(), 0, 0, WIDTH, 11);
		loaded.loadProgress(player, original.encodeProgress().get(player));
		assertEquals(original.visible(player), loaded.visible(player));
		assertTrue(loaded.visible(player).get(index(8, 3)));
		assertNull(layout().visible(player));
	}

	@Test
	void discoveryResumesAfterBrieflyLeavingTheWalkableRaster() throws Exception {
		DiscoveryLayout layout = layout();
		LimitedViewRegion region = region(layout);
		UUID player = UUID.randomUUID();
		layout.discover(region, player, 0, 65, 3);
		layout.discover(region, player, 1, 65, 3);
		assertNull(layout.discover(region, player, 2, 69, 3));
		assertNull(layout.discover(region, player, 2, 66, 2));

		for (int x = 3; x <= 10; x++) {
			layout.discover(region, player, x, 65, 3);
		}
		layout.discover(region, player, 10, 65, 4);
		layout.discover(region, player, 10, 65, 5);
		assertTrue(layout.visible(player).get(index(4, 5)));
	}


	@Test
	void olderTerrainProfilesStillLoad() throws Exception {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream output = new DataOutputStream(new GZIPOutputStream(bytes))) {
			output.writeInt(64);
			output.writeInt(DiscoveryLayout.SOLID);
			output.writeInt(1);
			output.writeByte(1);
			output.writeByte(1);
			output.writeInt(64);
			output.writeInt(66);
		}
		DiscoveryLayout loaded = DiscoveryLayout.decode(Base64.getEncoder().encodeToString(bytes.toByteArray()), 0, 0, 2, 1);
		LimitedViewRegion region = new LimitedViewRegion(UUID.randomUUID(), 0, 64, 0, 1, 70, 0, 64, 67,
				DiscoveryLayout.MODE, null, Material.STONE, loaded);
		assertTrue(loaded.discover(region, UUID.randomUUID(), 0, 65, 0).get(0));
	}

	@Test
	void sectorRevealIncludesTwoConnectionsButStopsBeforeTheThird() throws Exception {
		int width = 12;
		int depth = 5;
		int[] owners = new int[width * depth];
		int[] floors = new int[owners.length];
		Arrays.fill(owners, -1);
		Arrays.fill(floors, DiscoveryLayout.SOLID);
		for (int x = 0; x < width; x++) {
			owners[2 * width + x] = x / 3;
			floors[2 * width + x] = 64;
		}
		owners[width + 2] = 4;
		floors[width + 2] = 64;
		owners[2] = 4;
		floors[2] = 64;
		BitSet entrances = new BitSet();
		entrances.set(2 * width);
		DiscoveryLayout original = new DiscoveryLayout(0, 0, width, depth, floors, entrances,
				new SectorTopology(width, depth, owners));
		DiscoveryLayout layout = DiscoveryLayout.decode(original.encode(), 0, 0, width, depth);
		LimitedViewRegion region = new LimitedViewRegion(UUID.randomUUID(), 0, 64, 0, width - 1, 70, depth - 1, 64, 67,
				DiscoveryLayout.MODE, null, Material.STONE, layout);
		UUID player = UUID.randomUUID();

		BitSet approach = layout.discover(region, player, -1, 65, 2);
		assertTrue(approach.get(2 * width + 2));
		assertFalse(approach.get(2 * width + 3));
		BitSet initial = layout.discover(region, player, 0, 65, 2);
		assertTrue(layout.visible(player).get(2 * width + 2)); // Current sector.
		assertTrue(initial.get(2 * width + 5)); // Entire first neighbor.
		assertTrue(initial.get(2)); // The other neighbor, around a bend.
		assertTrue(initial.get(2 * width + 8)); // Two connections away.
		assertFalse(initial.get(2 * width + 9)); // The third connection stays masked.
		assertNull(layout.discover(region, player, 2, 65, 2));
		assertTrue(layout.discover(region, player, 3, 65, 2).get(2 * width + 11));
		assertTrue(layout.visible(player).get(2));
	}


	@Test
	void revealBufferFollowsTwoOpenStepsAroundTheBendAndStopsAtWalls() throws Exception {
		DiscoveryLayout layout = layout();
		BitSet visible = new BitSet();
		visible.set(index(10, 3));
		visible.set(index(4, 3));
		visible.set(index(4, 4)); // Seeing the wall face does not give access to the passage behind it.

		layout.extendAlongPassages(visible);

		assertTrue(visible.get(index(10, 4)));
		assertTrue(visible.get(index(10, 5)));
		assertFalse(visible.get(index(9, 5)));
		assertFalse(visible.get(index(4, 5)));
	}


	private static DiscoveryLayout layout() throws Exception {
		MazeMap map = new MazeMap(null, new Vec2(0, 0), new Vec2(WIDTH - 1, 10), 64);
		map.setType(map.getMin(), map.getMax(), AreaType.WALL);
		map.setY(new Vec2(4, 4), 66);
		for (int x = 0; x <= 10; x++) {
			map.setType(new Vec2(x, 3), AreaType.PATH);
		}
		map.setType(new Vec2(10, 4), AreaType.PATH);
		for (int x = 2; x <= 10; x++) {
			map.setType(new Vec2(x, 5), AreaType.PATH);
		}
		return DiscoveryLayout.capture(map, new Vec2(0, 3), 1);
	}

	private static LimitedViewRegion region(DiscoveryLayout layout) {
		return new LimitedViewRegion(UUID.randomUUID(), 0, 64, 0, WIDTH - 1, 70, 10, 64, 67,
				DiscoveryLayout.MODE, null, Material.STONE, layout);
	}

	private static int index(int x, int z) {
		return z * WIDTH + x;
	}
}
