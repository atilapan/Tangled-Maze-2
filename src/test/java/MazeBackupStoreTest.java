package me.gorgeousone.tangledmaze.maze;

import me.gorgeousone.tangledmaze.SessionHandler;
import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.cmdframework.command.BaseCommand;
import me.gorgeousone.tangledmaze.command.BuildSeedCommand;
import me.gorgeousone.tangledmaze.command.MazeTemplateCommand;
import me.gorgeousone.tangledmaze.data.Message;
import me.gorgeousone.tangledmaze.util.BlockVec;
import me.gorgeousone.tangledmaze.util.Vec2;
import me.gorgeousone.tangledmaze.util.VersionUtil;
import me.gorgeousone.tangledmaze.util.blocktype.BlockLocType;
import me.gorgeousone.tangledmaze.util.blocktype.BlockType;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MazeBackupStoreTest {
	@Test
	void diskBackupRestoresTheSelectionSeedAndOriginalBlocksAfterRestart() throws Exception {
		boolean wasLegacy = VersionUtil.IS_LEGACY_SERVER;
		VersionUtil.IS_LEGACY_SERVER = true;
		Path directory = Files.createTempDirectory("tangled-maze-built-");
		UUID worldId = UUID.randomUUID();
		UUID player = UUID.randomUUID();
		try {
			Clip maze = new Clip(player, null);
			maze.add(10, -4, 64);
			maze.add(11, -4, 65);
			maze.addBorder(new Vec2(10, -4));
			maze.getExits().add(new Vec2(10, -4));
			maze.setMazeType(MazeType.THETA);
			MazeSettings settings = new MazeSettings();
			settings.setValue(MazeProperty.WALL_HEIGHT, 5);
			settings.setValue(MazeProperty.SOLUTIONS, 3);
			settings.setPalette(MazePart.FLOOR, null);
			settings.copy().computePaletteIfAbsent(MazePart.FLOOR);
			MazeBackup original = new MazeBackup(maze, settings);
			original.setTemplateName("arena");
			Location shared = new Location(null, 10, 65, -4);
			original.replaceBlocks(MazePart.WALLS,
					Collections.singleton(new BlockLocType(shared, BlockType.get(Material.DIRT))));
			original.replaceBlocks(MazePart.ROOF,
					Collections.singleton(new BlockLocType(shared, BlockType.get(Material.STONE))));
			original.addLootLocations(Collections.singletonMap("maze.chest", new BlockVec(11, 66, -4)));
			MazeTemplateSelection footprint = MazeTemplateSelection.capture(maze, worldId, "maze-world");
			new MazeBackupStore(directory, Logger.getAnonymousLogger()).save(original, null, footprint);

			MazeBackupStore reopened = new MazeBackupStore(directory, Logger.getAnonymousLogger());
			List<MazeBackup> saved = reopened.load(worldId, null);
			assertEquals(1, saved.size());
			assertTrue(reopened.load(UUID.randomUUID(), null).isEmpty());
			MazeBackup restored = saved.get(0);
			assertTrue(restored.prefersSeparatedSolutions());
			Path savedFile = directory.resolve(original.getId() + ".yml");
			YamlConfiguration legacy = new YamlConfiguration();
			legacy.load(savedFile.toFile());
			legacy.set("prefer-separated-solutions", null);
			legacy.save(savedFile.toFile());
			assertFalse(reopened.load(worldId, null).get(0).prefersSeparatedSolutions());
			assertEquals(original.getId(), restored.getId());
			assertEquals("arena", restored.getTemplateName());
			assertEquals(original.getResolvedSeed(), restored.getResolvedSeed());
			assertEquals(original.getLootLocations(), restored.getLootLocations());
			assertEquals(player, restored.getMaze().getOwnerId());
			assertEquals(maze.getFill(), restored.getMaze().getFill());
			assertEquals(maze.getExits(), restored.getMaze().getExits());
			assertEquals(MazeType.THETA, restored.getMaze().getMazeType());
			assertEquals(5, restored.getSettings().getValue(MazeProperty.WALL_HEIGHT));
			assertEquals(3, restored.getSettings().getValue(MazeProperty.SOLUTIONS));
			assertEquals(0, restored.createSessionSettings().getValue(MazeProperty.SEED));
			assertEquals(original.getSettings().getValue(MazeProperty.SEED), restored.getSettings().getValue(MazeProperty.SEED));
			assertTrue(restored.getSettings().getValue(MazeProperty.SEED) > 0);
			assertEquals(1, restored.getAllBlocks().size());
			assertEquals(Material.DIRT, restored.getAllBlocks().iterator().next().getType().getType());
			assertEquals(65, restored.getAllBlocks().iterator().next().getLocation().getBlockY());

			SessionHandler sessions = new SessionHandler();
			sessions.setMazeBackup(restored.getMaze(), restored);
			sessions.setMazeClip(player, restored.getMaze());
			assertTrue(sessions.isBuilt(sessions.getMazeClip(player)));
			assertEquals(restored, sessions.findTemplateBuild("arena"));
			assertConsoleCanLoadSavedBuild(sessions, restored, directory);

			reopened.save(restored, MazePart.ROOF, footprint);
			assertFalse(reopened.load(worldId, null).get(0).hasBlocks(MazePart.ROOF));
			reopened.delete(restored);
			assertTrue(reopened.load(worldId, null).isEmpty());
		} finally {
			VersionUtil.IS_LEGACY_SERVER = wasLegacy;
			Files.deleteIfExists(directory.resolve("templates/global.yml"));
			try (java.nio.file.DirectoryStream<Path> files = Files.newDirectoryStream(directory)) {
				for (Path file : files) {
					Files.deleteIfExists(file);
				}
			}
			Files.deleteIfExists(directory);
		}
	}
	private static void assertConsoleCanLoadSavedBuild(SessionHandler sessions, MazeBackup restored, Path directory)
			throws Exception {
		try (InputStreamReader language = new InputStreamReader(
				MazeBackupStoreTest.class.getResourceAsStream("/language.yml"), StandardCharsets.UTF_8)) {
			Message.loadLanguage(YamlConfiguration.loadConfiguration(language));
		}
		List<String> messages = new ArrayList<>();
		ConsoleCommandSender console = (ConsoleCommandSender) Proxy.newProxyInstance(
				ConsoleCommandSender.class.getClassLoader(), new Class<?>[] {ConsoleCommandSender.class}, (proxy, method, args) -> {
					if (method.getName().equals("sendMessage")) {
						messages.add((String) args[0]);
						return null;
					}
					throw new AssertionError("Unexpected console method " + method.getName());
				});
		MazeTemplateStore templates = new MazeTemplateStore(directory.resolve("templates"), Logger.getAnonymousLogger());
		MazeTemplateCommand command = new MazeTemplateCommand(sessions, templates, null, null, Logger.getAnonymousLogger());
		command.execute(console, new String[] {"load", "arena"}, () -> {});
		assertEquals(restored.getMaze(), sessions.getMazeClip(BaseCommand.CONSOLE_ID));
		assertTrue(messages.get(messages.size() - 1).contains(String.valueOf(restored.getResolvedSeed())));
		command.execute(console, new String[] {"seed", "arena"}, () -> {});
		new BuildSeedCommand(sessions).execute(console, new String[0], () -> {});
		assertEquals(messages.get(messages.size() - 2), messages.get(messages.size() - 1));
	}
}
