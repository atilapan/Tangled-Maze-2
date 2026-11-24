package me.gorgeousone.tangledmaze.maze;

import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.generation.building.BlockPalette;
import me.gorgeousone.tangledmaze.util.Vec2;
import me.gorgeousone.tangledmaze.util.VersionUtil;
import me.gorgeousone.tangledmaze.util.blocktype.BlockType;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MazeTemplateStoreTest {
	@Test
	void persistsSharedTemplatesAndRestoresIndependentSettings() throws Exception {
		boolean wasLegacy = VersionUtil.IS_LEGACY_SERVER;
		VersionUtil.IS_LEGACY_SERVER = true;
		Path directory = Files.createTempDirectory("tangled-maze-templates-");
		UUID player = UUID.randomUUID();
		try {
			MazeSettings settings = new MazeSettings();
			settings.setValue(MazeProperty.WALL_HEIGHT, 5);
			settings.setValue(MazeProperty.PATH_WIDTH, 4);
			settings.setValue(MazeProperty.R, 73);
			settings.setValue(MazeProperty.SEED, 1017);
			settings.setLimitedViewMaskBlock(MazeSettings.matchMaskBlock(" Minecraft:deepslate "));
			BlockPalette walls = new BlockPalette();
			walls.addBlock(BlockType.get(Material.STONE), 5);
			walls.addBlock(BlockType.get(Material.GLOWSTONE), 2);
			settings.setPalette(MazePart.WALLS, walls);
			BlockPalette floor = new BlockPalette();
			floor.addBlock(BlockType.get(Material.BRICKS), 3);
			settings.setPalette(MazePart.FLOOR, floor);

			MazeTemplateStore first = new MazeTemplateStore(directory);
			assertTrue(first.create("Stone-Theta", MazeTemplate.capture(MazeType.THETA, settings)));
			assertFalse(first.create("stone-theta", MazeTemplate.capture(MazeType.GRID, settings)));
			settings.setValue(MazeProperty.WALL_HEIGHT, 9);
			settings.setLimitedViewMaskBlock(Material.BRICKS);
			walls.addBlock(BlockType.get(Material.DIRT), 1);

			MazeTemplateStore reopened = new MazeTemplateStore(directory);
			assertEquals(Collections.singleton("stone-theta"), reopened.list());
			MazeTemplate saved = reopened.get("STONE-THETA");
			assertEquals(MazeType.THETA, saved.getType());
			assertNull(saved.getSelection());
			MazeSettings loaded = saved.createSettings();
			assertEquals(5, loaded.getValue(MazeProperty.WALL_HEIGHT));
			assertEquals(4, loaded.getValue(MazeProperty.PATH_WIDTH));
			assertEquals(73, loaded.getValue(MazeProperty.R));
			assertEquals(0, loaded.getValue(MazeProperty.SEED));
			assertEquals(Material.DEEPSLATE, loaded.getLimitedViewMaskBlock());
			assertEquals(7, loaded.getPalette(MazePart.WALLS).size());
			assertEquals(Material.GLOWSTONE, loaded.getPalette(MazePart.WALLS).getBlock(6).getType());
			assertEquals(3, loaded.getPalette(MazePart.FLOOR).size());
			assertNull(loaded.getPalette(MazePart.ROOF));
			loaded.getPalette(MazePart.WALLS).addBlock(BlockType.get(Material.DIRT), 10);
			assertEquals(7, saved.createSettings().getPalette(MazePart.WALLS).size());

			assertFalse(reopened.update("missing", saved));
			assertTrue(reopened.update("stone-theta", MazeTemplate.capture(MazeType.GRID, settings)));
			assertEquals(9, first.get("stone-theta").getValue(MazeProperty.WALL_HEIGHT));
			assertEquals(MazeType.GRID, first.get("stone-theta").getType());
			assertEquals(Material.BRICKS, first.get("stone-theta").getLimitedViewMaskBlock());
			assertTrue(first.delete("STONE-THETA"));
			assertFalse(reopened.delete("stone-theta"));
			assertNull(reopened.get("stone-theta"));
		} finally {
			VersionUtil.IS_LEGACY_SERVER = wasLegacy;
			Files.deleteIfExists(directory.resolve("global.yml"));
			Files.deleteIfExists(directory);
		}
	}

	@Test
	void savesCutoutsAndExitOrderAndKeepsTheSelectionOnASettingsOnlyUpdate() throws Exception {
		boolean wasLegacy = VersionUtil.IS_LEGACY_SERVER;
		VersionUtil.IS_LEGACY_SERVER = true;
		Path directory = Files.createTempDirectory("tangled-maze-selection-");
		UUID player = UUID.randomUUID();
		UUID worldId = UUID.randomUUID();
		try {
			Clip maze = new Clip(player, null);
			Vec2 outer = new Vec2(0, 2);
			Vec2 inner = new Vec2(1, 2);
			for (int x = 0; x <= 4; x++) {
				for (int z = 0; z <= 4; z++) {
					if (x != 2 || z != 2) {
						maze.add(x, z, 64 + x);
					}
				}
			}
			maze.addBorder(outer);
			maze.addBorder(inner);
			maze.getExits().addAll(Arrays.asList(inner, outer));
			MazeSettings settings = new MazeSettings();
			MazeTemplateStore store = new MazeTemplateStore(directory);
			MazeTemplateSelection selection = MazeTemplateSelection.capture(maze, worldId, "maze-world");
			assertTrue(store.create("donut", new MazeTemplate(MazeType.THETA, settings, selection)));

			maze.getExits().clear();
			settings.setValue(MazeProperty.WALL_HEIGHT, 7);
			assertTrue(store.update("donut", MazeTemplate.capture(MazeType.THETA, settings)));
			File savedFile = directory.resolve("global.yml").toFile();
			YamlConfiguration legacy = YamlConfiguration.loadConfiguration(savedFile);
			legacy.set("donut.settings.limited-view-mask-block", null);
			legacy.save(savedFile);
			MazeTemplate saved = new MazeTemplateStore(directory).get("donut");
			assertEquals(Material.STONE, saved.getLimitedViewMaskBlock());
			assertEquals(7, saved.getValue(MazeProperty.WALL_HEIGHT));
			assertEquals(worldId, saved.getSelection().getWorldId());
			assertEquals("maze-world", saved.getSelection().getWorldName());
			assertEquals(Arrays.asList("World maze-world", "X 0 to 4", "Y 64 to 68", "Z 0 to 4"),
					saved.getSelection().coordinateLore());
			Clip restored = new Clip(player, null);
			saved.getSelection().copyInto(restored);
			assertEquals(maze.getFill(), restored.getFill());
			assertEquals(maze.getBorder(), restored.getBorder());
			assertEquals(Arrays.asList(inner, outer), restored.getExits());
			assertFalse(restored.contains(new Vec2(2, 2)));
			restored.getExits().clear();
			Clip loadedAgain = new Clip(player, null);
			saved.getSelection().copyInto(loadedAgain);
			assertEquals(Arrays.asList(inner, outer), loadedAgain.getExits());
		} finally {
			VersionUtil.IS_LEGACY_SERVER = wasLegacy;
			Files.deleteIfExists(directory.resolve("global.yml"));
			Files.deleteIfExists(directory);
		}
	}

	@Test
	void importsLegacyNamesOnceAndKeepsCollisions() throws Exception {
		boolean wasLegacy = VersionUtil.IS_LEGACY_SERVER;
		VersionUtil.IS_LEGACY_SERVER = true;
		Path directory = Files.createTempDirectory("tangled-maze-global-migration-");
		File first = directory.resolve(new UUID(0, 1) + ".yml").toFile();
		File second = directory.resolve(new UUID(0, 2) + ".yml").toFile();
		try {
			YamlConfiguration old = new YamlConfiguration();
			MazeTemplate.capture(MazeType.GRID, new MazeSettings()).writeTo(old.createSection("shared"));
			old.save(first);
			MazeTemplate.capture(MazeType.THETA, new MazeSettings()).writeTo(old.createSection("shared"));
			old.save(second);
			MazeTemplateStore store = new MazeTemplateStore(directory);
			assertEquals(MazeType.GRID, store.get("shared").getType());
			assertEquals(MazeType.THETA, store.get("shared-2").getType());
			assertEquals(2, store.listTemplates().size());
			assertTrue(store.delete("shared"));
			assertNull(new MazeTemplateStore(directory).get("shared"));
			assertTrue(first.exists() && second.exists());
		} finally {
			VersionUtil.IS_LEGACY_SERVER = wasLegacy;
			Files.deleteIfExists(first.toPath());
			Files.deleteIfExists(second.toPath());
			Files.deleteIfExists(directory.resolve("global.yml"));
			Files.deleteIfExists(directory);
		}
	}


	@Test
	void templateNamesAreCaseInsensitiveAndSafeInCommands() {
		assertEquals("stone-theta_2", MazeTemplateStore.normalizeName("Stone-Theta_2"));
		assertNull(MazeTemplateStore.normalizeName("../Stone"));
		assertNull(MazeTemplateStore.normalizeName("stone /maze build"));
		assertNull(MazeTemplateStore.normalizeName(""));
	}
}