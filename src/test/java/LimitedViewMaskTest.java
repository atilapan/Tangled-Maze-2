package me.gorgeousone.tangledmaze.view;

import com.github.retrooper.packetevents.protocol.world.chunk.BaseChunk;
import me.gorgeousone.tangledmaze.clip.Clip;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LimitedViewMaskTest {
	@Test
	void rewritesOnlyCoveredBlocksAcrossSectionsBelowZero() {
		int[][][] lower = new int[16][16][16];
		int[][][] upper = new int[16][16][16];
		BaseChunk[] sections = {backedBy(lower), backedBy(upper)};
		BitSet footprint = new BitSet();
		footprint.set(0);
		footprint.set(5);
		LimitedViewRegion region = new LimitedViewRegion(UUID.randomUUID(), -18, -49, 2, -15, -47, 3, -49, -47, 1, footprint, Material.STONE);

		LimitedViewPackets.maskBlocks(sections, new LimitedViewRegion.Mask(region, null), -32, -64, 0, 7);

		for (int x = 0; x < 16; x++) {
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					boolean covered = (x == 14 && z == 2) || (x == 15 && z == 3);
					assertEquals(covered && y == 15 ? 7 : 0, lower[x][y][z]);
					assertEquals(covered && y <= 1 ? 7 : 0, upper[x][y][z]);
				}
			}
		}
	}

	@Test
	void preservesTheFloorAndTerrainUnderEachColumnAfterReload() throws Exception {
		LimitedViewRegion legacy = new LimitedViewRegion(UUID.randomUUID(), 0, -54, 0, 2, -43, 0,
				-54, -43, 1, null, Material.STONE);
		Clip selection = new Clip(UUID.randomUUID(), null);
		selection.add(0, 0, -53);
		selection.add(1, 0, -47);
		LimitedViewRegion saved = legacy.withFloorProfile(LimitedViewRegion.captureFloorProfile(selection, 0, 0, 2, 0));
		LimitedViewRegion loaded = legacy.withFloorProfile(LimitedViewRegion.decodeFloorProfile(saved.encodeFloorProfile(), 3, 1));
		LimitedViewRegion.Mask mask = new LimitedViewRegion.Mask(loaded, null);
		assertFalse(mask.contains(0, -53, 0));
		assertFalse(mask.contains(1, -47, 0));
		assertTrue(mask.contains(0, -52, 0));
		assertTrue(mask.contains(1, -46, 0));
		assertFalse(mask.contains(2, -43, 0));

		int[][][] lower = new int[16][16][16];
		int[][][] upper = new int[16][16][16];
		LimitedViewPackets.maskBlocks(new BaseChunk[] {backedBy(lower), backedBy(upper)}, mask, 0, -64, 0, 7);
		assertEquals(0, lower[0][11][0]); // Low floor remains real.
		assertEquals(7, lower[0][12][0]);
		assertEquals(0, lower[1][15][0]); // Same Y below the higher floor.
		assertEquals(0, upper[1][1][0]); // High floor remains real.
		assertEquals(7, upper[1][2][0]);
		assertEquals(7, upper[1][5][0]);
		assertEquals(0, upper[1][6][0]); // Above the cap remains real.
		assertEquals(0, upper[2][2][0]);

		long[] original = new long[37];
		original[0] = 12L | (18L << 9) | (5L << 18);
		long[] heights = LimitedViewPackets.maskHeightmaps(Collections.singletonMap("surface", original),
				Collections.singletonList(mask), 0, -64, 0, 384).get("surface");
		assertEquals(22L, heights[0] & 511L);
		assertEquals(22L, (heights[0] >>> 9) & 511L);
		assertEquals(5L, (heights[0] >>> 18) & 511L);
	}

	@Test
	void updatesHeightmapOnlyInsideFootprintAndKeepsTerrainHigherThanTheMask() {
		BitSet footprint = new BitSet();
		footprint.set(6);
		footprint.set(8);
		LimitedViewRegion region = new LimitedViewRegion(UUID.randomUUID(), 0, -10, 0, 15, 19, 0, -10, 19, 1, footprint, Material.STONE);
		long[] original = new long[37];
		original[0] = (30L << 45) | (40L << 54);
		original[1] = 42L | (90L << 9);

		long[] masked = LimitedViewPackets.maskHeightmaps(Collections.singletonMap("surface", original),
				Collections.singletonList(new LimitedViewRegion.Mask(region, null)), 0, -64, 0, 384).get("surface");

		assertEquals(30L, (masked[0] >>> 45) & 511);
		assertEquals(84L, (masked[0] >>> 54) & 511);
		assertEquals(42L, masked[1] & 511);
		assertEquals(90L, (masked[1] >>> 9) & 511);
		assertEquals(40L, (original[0] >>> 54) & 511);
	}


	@Test
	void discoveryUsesFullHeightMaskAndPreservesExteriorAndDiscoveredWalls() {
		BitSet entrance = new BitSet();
		entrance.set(0);
		int[] floors = new int[15];
		Arrays.fill(floors, DiscoveryLayout.SOLID);
		floors[0] = 64;
		DiscoveryLayout layout = new DiscoveryLayout(0, 0, 5, 3, floors, entrance, null);
		LimitedViewRegion region = new LimitedViewRegion(UUID.randomUUID(), 0, 64, 0, 4, 70, 2, 64, 70,
				DiscoveryLayout.MODE, null, Material.STONE, layout);
		BitSet seen = new BitSet();
		seen.set(8);
		LimitedViewRegion.Mask mask = new LimitedViewRegion.Mask(region, seen);
		int[][][] blocks = new int[16][16][16];
		for (int x = 0; x <= 4; x++) {
			for (int y = 0; y <= 6; y++) {
				blocks[x][y][1] = 7;
			}
		}

		LimitedViewPackets.maskBlocks(new BaseChunk[] {backedBy(blocks)}, mask, 0, 64, 0, 9);
		assertEquals(7, blocks[0][4][1]);
		assertEquals(9, blocks[1][0][1]);
		assertEquals(9, blocks[1][1][1]);
		assertEquals(9, blocks[1][6][1]);
		assertEquals(9, blocks[2][2][1]);
		assertEquals(9, blocks[2][3][1]);
		assertEquals(9, blocks[2][6][1]);
		assertEquals(7, blocks[3][4][1]);

		long[] original = new long[37];
		original[2] = (129L << 18) | (129L << 27) | (129L << 36) | (129L << 45);
		long[] masked = LimitedViewPackets.maskHeightmaps(Collections.singletonMap("surface", original),
				Collections.singletonList(mask), 0, -64, 0, 384).get("surface");
		assertEquals(129L, (masked[2] >>> 18) & 511);
		assertEquals(135L, (masked[2] >>> 27) & 511);
		assertEquals(135L, (masked[2] >>> 36) & 511);
		assertEquals(129L, (masked[2] >>> 45) & 511);
	}


	@Test
	void showsTheFullThicknessOfDiscoveredWallsAndKeepsTheNextCorridorMasked() throws Exception {
		int width = 16;
		int depth = 12;
		int[] floors = new int[width * depth];
		Arrays.fill(floors, DiscoveryLayout.SOLID);
		int[] sectors = new int[floors.length];
		Arrays.fill(sectors, -1);
		for (int x = 0; x < width; x++) {
			floors[3 * width + x] = 64;
			sectors[3 * width + x] = 0;
			floors[7 * width + x] = 64;
			sectors[7 * width + x] = 1;
		}
		BitSet entrance = new BitSet();
		entrance.set(3 * width);
		DiscoveryLayout legacy = new DiscoveryLayout(0, 0, width, depth, floors, entrance,
				new SectorTopology(width, depth, sectors));
		UUID player = UUID.randomUUID();
		LimitedViewRegion previous = new LimitedViewRegion(UUID.randomUUID(), 0, 64, 0, 15, 70, 11, 64, 67,
				DiscoveryLayout.MODE, null, Material.STONE, legacy);
		legacy.discover(previous, player, 0, 65, 3);
		assertFalse(legacy.visible(player).get(5 * width + 8));

		DiscoveryLayout layout = DiscoveryLayout.decode(legacy.encode(), 0, 0, width, depth, 3);
		LimitedViewRegion region = new LimitedViewRegion(previous.world, 0, 64, 0, 15, 70, 11, 64, 67,
				DiscoveryLayout.MODE, null, Material.STONE, layout);
		layout.loadProgress(player, legacy.encodeProgress().get(player));
		layout.expandSavedWalls(region);

		LimitedViewRegion.Mask mask = new LimitedViewRegion.Mask(region, layout.visible(player));
		assertTrue(new LimitedViewRegion.Mask(region, null).contains(8, 65, 5));
		int[][][] blocks = new int[16][16][16];
		for (int z = 0; z < depth; z++) {
			for (int y = 0; y <= 6; y++) {
				blocks[8][y][z] = 7;
			}
		}
		LimitedViewPackets.maskBlocks(new BaseChunk[] {backedBy(blocks)}, mask, 0, 64, 0, 9);
		assertEquals(7, blocks[8][5][1]); // Middle of the exterior wall.
		assertEquals(7, blocks[8][5][4]);
		assertEquals(7, blocks[8][5][5]); // Middle of the interior wall.
		assertEquals(7, blocks[8][5][6]);
		assertEquals(7, blocks[8][0][7]); // The undiscovered passage's floor stays real.
		assertEquals(9, blocks[8][1][7]); // The blocks above it stay masked through the top.
		assertEquals(9, blocks[8][6][7]);

		UUID newPlayer = UUID.randomUUID();
		BitSet discovered = layout.discover(region, newPlayer, 0, 65, 3);
		assertTrue(discovered.get(5 * width + 8));
		assertFalse(discovered.get(7 * width + 8));
	}

	@Test
	void discoveryDeltaOnlyResendsNewColumnsAboveTheirFloors() {
		int width = 19;
		int depth = 3;
		int[] floors = new int[width * depth];
		Arrays.fill(floors, 63);
		BitSet entrance = new BitSet();
		entrance.set(0);
		DiscoveryLayout layout = new DiscoveryLayout(-17, -1, width, depth, floors, entrance, null);
		int[] columnMinY = new int[floors.length];
		Arrays.fill(columnMinY, 64);
		columnMinY[width + 17] = 65;
		columnMinY[width + 1] = 67; // No masked blocks in this column.
		LimitedViewRegion region = new LimitedViewRegion(UUID.randomUUID(), -17, 63, -1, 1, 66, 1, 63, 66,
				DiscoveryLayout.MODE, null, Material.STONE, layout, columnMinY);
		BitSet changed = new BitSet();
		changed.set(width);
		changed.set(width + 1);
		changed.set(width + 17);
		DiscoveryRefresh refresh = new DiscoveryRefresh(UUID.randomUUID(), region, changed, 0, 0);

		List<String> blocks = new ArrayList<>();
		while (refresh.hasMore()) {
			blocks.add(refresh.x() + "," + refresh.y() + "," + refresh.z());
			refresh.advance();
		}
		assertEquals(Arrays.asList("0,65,0", "0,66,0", "-17,64,0", "-17,65,0", "-17,66,0"), blocks);
	}
	private static BaseChunk backedBy(int[][][] blocks) {
		return (BaseChunk) Proxy.newProxyInstance(BaseChunk.class.getClassLoader(), new Class<?>[] {BaseChunk.class},
				(proxy, method, args) -> {
					if (method.getName().equals("set")) {
						blocks[(int) args[0]][(int) args[1]][(int) args[2]] = (int) args[3];
						return null;
					}
					throw new AssertionError("Unexpected chunk operation " + method.getName());
				});
	}
}
