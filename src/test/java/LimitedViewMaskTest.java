package me.gorgeousone.tangledmaze.view;

import com.github.retrooper.packetevents.protocol.world.chunk.BaseChunk;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
