package me.gorgeousone.tangledmaze;

import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.event.ClipDeleteEvent;
import me.gorgeousone.tangledmaze.maze.MazeBackup;
import me.gorgeousone.tangledmaze.maze.MazeSettings;
import me.gorgeousone.tangledmaze.maze.MazeType;
import org.bukkit.Bukkit;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A class that stores the maze data of players while they are building a maze.
 */
public class SessionHandler {
	
	private final Map<UUID, Clip> playerClips;
	private final Map<UUID, Clip> playerMazes;
	private final Map<UUID, MazeSettings> mazeSettings;
	private final Map<Clip, MazeBackup> mazeBackups;
	private final Map<UUID, String> loadedTemplates = new HashMap<>();
	private final Map<UUID, MazeType> mazeTypes = new HashMap<>();
	
	public SessionHandler() {
		playerClips = new HashMap<>();
		playerMazes = new HashMap<>();
		mazeSettings = new HashMap<>();
		mazeBackups = new HashMap<>();
	}
	
	public void disable() {
		playerClips.clear();
		playerMazes.clear();
		mazeSettings.clear();
		mazeTypes.clear();
		loadedTemplates.clear();
		mazeBackups.clear();
	}
	
	public void removePlayer(UUID playerId) {
		playerClips.remove(playerId);
		loadedTemplates.remove(playerId);
		Clip maze = playerMazes.get(playerId);
		// The active built maze is the handle used by /maze unbuild after reconnecting.
		if (maze != null && isBuilt(maze)) {
			return;
		}
		playerMazes.remove(playerId);
		mazeSettings.remove(playerId);
		mazeTypes.remove(playerId);
	}
	
	public Map<UUID, Clip> getPlayerClips() {
		return playerClips;
	}
	
	public Map<UUID, Clip> getPlayerMazes() {
		return playerMazes;
	}
	
	public Clip getClip(UUID playerId) {
		return playerClips.get(playerId);
	}
	
	public Clip getMazeClip(UUID playerId) {
		return playerMazes.get(playerId);
	}
	
	public void setClip(UUID playerId, Clip clip) {
		playerClips.put(playerId, clip);
	}
	
	public void removeClip(UUID playerId, boolean callEvent) {
		Clip clip = playerClips.remove(playerId);
		
		if (clip != null && callEvent) {
			Bukkit.getPluginManager().callEvent(new ClipDeleteEvent(playerId, clip));
		}
	}
	
	public void setMazeClip(UUID playerId, Clip clip) {
		playerMazes.put(playerId, clip);
		loadedTemplates.remove(playerId);
	}

	public void setTemplateMaze(UUID sender, Clip clip, String name) {
		setMazeClip(sender, clip);
		loadedTemplates.put(sender, name);
	}

	public String getLoadedTemplate(UUID sender) {
		return loadedTemplates.get(sender);
	}
	
	public MazeType getMazeType(UUID playerId) {
		return mazeTypes.getOrDefault(playerId, MazeType.GRID);
	}

	public void setMazeType(UUID playerId, MazeType type) {
		mazeTypes.put(playerId, type);
		Clip maze = getMazeClip(playerId);
		if (maze != null && maze.isEditable()) {
			maze.setMazeType(type);
		}
	}

	public MazeSettings getSettings(UUID playerId) {
		return mazeSettings.computeIfAbsent(playerId, setting -> new MazeSettings());
	}
	
	public void setSettings(UUID playerId, MazeSettings settings) {
		mazeSettings.put(playerId, settings);
	}
	
	public boolean isBuilt(Clip maze) {
		MazeBackup backup = mazeBackups.get(maze);
		return backup != null && (backup.getMazeMap() != null || !backup.getBuiltParts().isEmpty());
	}
	
	/**
	 * Compute a maze backup of this maze if none exists yet.
	 */
	public MazeBackup backupMaze(Clip maze, MazeSettings settings) {
		return mazeBackups.computeIfAbsent(maze, backup -> new MazeBackup(maze, settings));
	}
	
	public Clip findBuiltMazeAt(Clip selection) {
		for (Clip maze : mazeBackups.keySet()) {
			if (selection.getOwnerId().equals(maze.getOwnerId()) && selection.getWorld().equals(maze.getWorld()) &&
					selection.getFill().keySet().equals(maze.getFill().keySet()) && isBuilt(maze)) {
				return maze;
			}
		}
		return null;
	}

	public MazeBackup findTemplateBuild(String name) {
		for (MazeBackup backup : mazeBackups.values()) {
			if (name.equals(backup.getTemplateName()) && isBuilt(backup.getMaze())) {
				return backup;
			}
		}
		return null;
	}

	public MazeBackup findSharedBuildAt(Clip selection) {
		for (MazeBackup backup : mazeBackups.values()) {
			Clip maze = backup.getMaze();
			if (selection.getWorld().equals(maze.getWorld())
					&& selection.getFill().keySet().equals(maze.getFill().keySet()) && isBuilt(maze)) {
				return backup;
			}
		}
		return null;
	}

	public boolean hasOtherBuildAt(Clip selection) {
		for (Clip maze : mazeBackups.keySet()) {
			if (maze != selection && selection.getWorld().equals(maze.getWorld())
					&& selection.getFill().keySet().equals(maze.getFill().keySet()) && isBuilt(maze)) {
				return true;
			}
		}
		return false;
	}


	public MazeBackup getBackup(Clip maze) {
		return mazeBackups.get(maze);
	}
	
	public void removeBackup(Clip maze) {
		mazeBackups.remove(maze);
	}
	
	public void setMazeBackup(Clip maze, MazeBackup backup) {
		mazeBackups.put(maze, backup);
	}
}
