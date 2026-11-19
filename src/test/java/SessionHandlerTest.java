package me.gorgeousone.tangledmaze;

import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.generation.MazeMap;
import me.gorgeousone.tangledmaze.maze.MazeBackup;
import me.gorgeousone.tangledmaze.maze.MazeSettings;
import me.gorgeousone.tangledmaze.maze.MazeType;
import me.gorgeousone.tangledmaze.util.Vec2;
import me.gorgeousone.tangledmaze.util.Version;
import me.gorgeousone.tangledmaze.util.VersionUtil;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionHandlerTest {
	@Test
	void disconnectKeepsTheBuiltMazeAndTheBackupUsedByUnbuild() {
		Version previousVersion = VersionUtil.PLUGIN_VERSION;
		boolean wasLegacy = VersionUtil.IS_LEGACY_SERVER;
		try {
			VersionUtil.PLUGIN_VERSION = new Version("3.1.1");
			VersionUtil.IS_LEGACY_SERVER = true;
			UUID player = UUID.randomUUID();
			SessionHandler sessions = new SessionHandler();
			Clip maze = new Clip(player, null);
			sessions.setMazeClip(player, maze);
			sessions.setMazeType(player, MazeType.THETA);
			MazeSettings settings = sessions.getSettings(player);
			MazeMap map = new MazeMap(null, new Vec2(0, 0), new Vec2(1, 1), 0);
			MazeBackup backup = new MazeBackup(maze, settings) {
				@Override
				public MazeMap getMazeMap() {
					return map;
				}
			};
			sessions.setMazeBackup(maze, backup);
			sessions.setClip(player, new Clip(player, null));

			sessions.removePlayer(player);

			Clip selectedOnRejoin = sessions.getMazeClip(player);
			assertTrue(maze == selectedOnRejoin);
			assertTrue(sessions.isBuilt(selectedOnRejoin));
			assertTrue(backup == sessions.getBackup(selectedOnRejoin));
			assertTrue(settings == sessions.getSettings(player));
			assertEquals(MazeType.THETA, sessions.getMazeType(player));
			assertNull(sessions.getClip(player));
		} finally {
			VersionUtil.PLUGIN_VERSION = previousVersion;
			VersionUtil.IS_LEGACY_SERVER = wasLegacy;
		}
	}

	@Test
	void disconnectStillClearsUnbuiltSelections() {
		UUID player = UUID.randomUUID();
		SessionHandler sessions = new SessionHandler();
		Clip draft = new Clip(player, null);
		sessions.setMazeClip(player, draft);
		sessions.setMazeType(player, MazeType.THETA);
		sessions.setClip(player, draft);

		sessions.removePlayer(player);

		assertFalse(sessions.isBuilt(draft));
		assertNull(sessions.getMazeClip(player));
		assertNull(sessions.getClip(player));
		assertEquals(MazeType.GRID, sessions.getMazeType(player));
	}
}
