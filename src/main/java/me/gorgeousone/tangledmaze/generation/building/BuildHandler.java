package me.gorgeousone.tangledmaze.generation.building;

import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.data.ConfigSettings;
import me.gorgeousone.tangledmaze.data.Message;
import me.gorgeousone.tangledmaze.event.MazeBuildEvent;
import me.gorgeousone.tangledmaze.event.MazeUnbuildEvent;
import me.gorgeousone.tangledmaze.generation.generator.ColumnBlockGen;
import me.gorgeousone.tangledmaze.generation.generator.FloorGen;
import me.gorgeousone.tangledmaze.generation.generator.RoofBlockGen;
import me.gorgeousone.tangledmaze.generation.generator.WallBlockGen;
import me.gorgeousone.tangledmaze.generation.MazeMap;
import me.gorgeousone.tangledmaze.loot.LootChangeEvent;
import me.gorgeousone.tangledmaze.maze.MazeBackup;
import me.gorgeousone.tangledmaze.maze.MazeBackupStore;
import me.gorgeousone.tangledmaze.maze.MazePart;
import me.gorgeousone.tangledmaze.maze.MazeProperty;
import me.gorgeousone.tangledmaze.maze.MazeSettings;
import me.gorgeousone.tangledmaze.SessionHandler;
import me.gorgeousone.tangledmaze.util.BlockVec;
import me.gorgeousone.tangledmaze.util.MaterialUtil;
import me.gorgeousone.tangledmaze.util.blocktype.BlockLocType;
import me.gorgeousone.tangledmaze.util.blocktype.BlockType;
import me.gorgeousone.tangledmaze.util.text.Placeholder;
import me.gorgeousone.tangledmaze.util.text.TextException;
import me.gorgeousone.tangledmaze.view.LimitedView;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * A class to handle the building and unbuilding of maze walls, floor and roof distributed over time.
 */
public class BuildHandler implements Listener {
	
	private final JavaPlugin plugin;
	private final SessionHandler sessionHandler;
	private final LimitedView limitedView;
	private final MazeBackupStore backups;
	private final Set<Clip> busy = new HashSet<>();
	private final Set<UUID> restored = new HashSet<>();
	
	public BuildHandler(JavaPlugin plugin, SessionHandler sessionHandler, LimitedView limitedView) {
		this.plugin = plugin;
		this.sessionHandler = sessionHandler;
		this.limitedView = limitedView;
		this.backups = new MazeBackupStore(plugin.getDataFolder().toPath().resolve("built-mazes"), plugin.getLogger());
	}
	
	public void restore(World world) {
		try {
			Set<UUID> selectedHere = new HashSet<>();
			List<MazeBackup> saved = backups.load(world);
			for (MazeBackup backup : saved) {
				if (!restored.add(backup.getId())) {
					continue;
				}
				Clip maze = backup.getMaze();
				maze.setEditable(false);
				restoreSelection(backup, selectedHere);
			}
			limitedView.restoreFloorProfiles(saved);
		} catch (IOException ex) {
			plugin.getLogger().log(Level.SEVERE, "Could not restore built maze backups or their mask floors.", ex);
		}
	}

	@EventHandler
	public void onWorldLoad(WorldLoadEvent event) {
		restore(event.getWorld());
	}

	@EventHandler
	public void onLootChange(LootChangeEvent event) {
		Clip maze = event.getMaze();
		MazeBackup backup = sessionHandler.getBackup(maze);
		if (backup != null && !backup.getBuiltParts().isEmpty()) {
			try {
				backups.save(backup);
			} catch (IOException ex) {
				plugin.getLogger().log(Level.WARNING, "Could not save maze loot locations.", ex);
			}
		}
	}

	private void restoreSelection(MazeBackup backup, Set<UUID> selectedHere) {
		Clip maze = backup.getMaze();
		UUID owner = maze.getOwnerId();
		sessionHandler.setMazeBackup(maze, backup);
		if (sessionHandler.getMazeClip(owner) == null || selectedHere.contains(owner)) {
			if (backup.getTemplateName() == null) {
				sessionHandler.setMazeClip(owner, maze);
			} else {
				sessionHandler.setTemplateMaze(owner, maze, backup.getTemplateName());
			}
			sessionHandler.setSettings(owner, backup.createSessionSettings());
			sessionHandler.setMazeType(owner, maze.getMazeType());
			selectedHere.add(owner);
		}
	}


	/**
	 * Starts the building process of maze walls, floor or roof.
	 * @param callback a runnable that is called after the building process is finished
	 * @throws TextException if the maze is not built yet
	 */
	public void buildMaze(Clip maze, MazeSettings settings, MazePart mazePart, boolean areWallsHollow, Runnable callback) throws TextException {
		buildMaze(maze, settings, mazePart, areWallsHollow, null, callback);
	}

	public void buildMaze(Clip maze, MazeSettings settings, MazePart mazePart, boolean areWallsHollow,
	                      String templateName, Runnable callback) throws TextException {
		checkAvailable(maze);
		if (mazePart != MazePart.WALLS && !sessionHandler.isBuilt(maze)) {
			throw new TextException(Message.INFO_MAZE_NOT_BUILT);
		}
		boolean firstBuild = mazePart == MazePart.WALLS && !sessionHandler.isBuilt(maze);
		if (firstBuild && (sessionHandler.hasOtherBuildAt(maze) || (templateName != null && sessionHandler.findTemplateBuild(templateName) != null))) {
			throw new TextException(Message.ERROR_INVALID_LAYOUT, new Placeholder("reason", "A built maze already uses this footprint."));
		}
		boolean requestLimitedView = firstBuild && settings.getValue(MazeProperty.LIMITED_VIEW) > 0;
		if (requestLimitedView && !limitedView.isAvailable()) {
			throw new TextException(Message.ERROR_INVALID_LAYOUT,
					new Placeholder("reason", "Limited view requires PacketEvents and Minecraft 1.21.5 or newer."));
		}
		MazeBackup backup = sessionHandler.backupMaze(maze, settings);
		if (firstBuild) {
			backup.setTemplateName(templateName);
		}
		try {
			backup.createMazeMapIfAbsent();
		} catch (IllegalArgumentException e) {
			if (firstBuild) {
				sessionHandler.removeBackup(maze);
			}
			throw new TextException(Message.ERROR_INVALID_LAYOUT, new Placeholder("reason", e.getMessage()));
		}
		MazeMap mazeMap = backup.getMazeMap();
		
		createBlockSegments(backup, mazePart, mazeMap, settings, areWallsHollow);
		Set<BlockVec> blocks = backup.getPartBlockLocs(mazePart).listBlocks();
		Set<BlockLocType> previous = backup.getBlocks(mazePart);
		Set<BlockLocType> original = new LinkedHashSet<>();
		if (previous != null) {
			original.addAll(previous);
		}
		Set<BlockVec> placeable = new HashSet<>();
		for (BlockVec pos : blocks) {
			Block block = mazeMap.getWorld().getBlockAt(pos.getX(), pos.getY(), pos.getZ());
			if (MaterialUtil.canBeReplaced(block.getType())) {
				placeable.add(pos);
				original.add(new BlockLocType(block.getLocation(), BlockType.get(block)));
			}
		}
		backup.replaceBlocks(mazePart, original);
		boolean saved = false;
		try {
			backups.save(backup);
			saved = true;
			if (requestLimitedView || limitedView.contains(mazeMap)) {
				if (!limitedView.isAvailable()) {
					throw new IOException("PacketEvents is unavailable.");
				}
				limitedView.protect(maze, mazeMap, settings, blocks, maze.getExits().get(0), requestLimitedView);
			}
		} catch (IOException ex) {
			if (previous == null) {
				backup.removeMazePart(mazePart);
			} else {
				backup.replaceBlocks(mazePart, previous);
			}
			if (saved) {
				try {
					backups.save(backup);
				} catch (IOException rollback) {
					ex.addSuppressed(rollback);
				}
			}
			if (firstBuild) {
				sessionHandler.removeBackup(maze);
			}
			plugin.getLogger().log(Level.WARNING, "Could not prepare the maze backup or mask.", ex);
			throw new TextException(Message.ERROR_INVALID_LAYOUT, new Placeholder("reason", ex.getMessage()));
		}
		settings.computePaletteIfAbsent(mazePart);

		busy.add(maze);
		new BlockPlacer(mazeMap.getWorld(), placeable, settings.getPalette(mazePart), ConfigSettings.BLOCKS_PLACED_PER_TICK, () -> {
			busy.remove(maze);
			Bukkit.getPluginManager().callEvent(new MazeBuildEvent(maze));
			callback.run();
		}).runTaskTimer(plugin, 0, 1);
	}


	/**
	 * Creates a collection of blocks for the given maze part and stores them in the backup.
	 */
	private void createBlockSegments(MazeBackup backup, MazePart mazePart, MazeMap mazeMap, MazeSettings settings, boolean areWallsHollow) {
		if (mazeMap.hasColumnLayout()) {
			backup.computeSegmentsIfAbsent(mazePart,
					part -> ColumnBlockGen.generate(mazeMap, settings, part, areWallsHollow));
			return;
		}
		switch (mazePart) {
			case WALLS:
				backup.computeSegmentsIfAbsent(MazePart.WALLS, walls -> WallBlockGen.genWalls(mazeMap, settings, areWallsHollow));
				break;
			case FLOOR:
				backup.computeSegmentsIfAbsent(MazePart.FLOOR, floor -> FloorGen.genFloor(mazeMap));
				break;
			case ROOF:
				backup.computeSegmentsIfAbsent(MazePart.ROOF, roof -> RoofBlockGen.genRoof(mazeMap, settings));
				break;
		}
	}
	
	/**
	 * Starts the unbuilding process of maze walls, floor or roof.
	 * @param callback a runnable that is called after the unbuilding process is finished
	 * @throws TextException if the maze is not built yet
	 */
	public void unbuildMaze(Clip maze, MazePart mazePart, Runnable callback) throws TextException {
		checkAvailable(maze);
		if (!sessionHandler.isBuilt(maze)) {
			throw new TextException(Message.INFO_MAZE_NOT_BUILT);
		}
		MazeBackup backup = sessionHandler.getBackup(maze);
		
		//unbuild the whole maze
		if (mazePart == MazePart.WALLS) {
			busy.add(maze);
			new BlockResetter(plugin, backup.getAllBlocks(), ConfigSettings.BLOCKS_PLACED_PER_TICK, () -> {
				busy.remove(maze);
				try {
					limitedView.remove(maze);
					backups.delete(backup);
				} catch (IOException ex) {
					reportSaveFailure(maze, ex);
					callback.run();
					return;
				}
				backup.removeAllMazeParts();
				backup.getMaze().updateHeights();
				backup.getMaze().setEditable(true);
				Bukkit.getPluginManager().callEvent(new MazeUnbuildEvent(maze, mazePart));
				sessionHandler.removeBackup(maze);
				callback.run();
			}).runTaskTimer(plugin, 0, 1);
			return;
		}
		if (!backup.getBuiltParts().contains(mazePart)) {
			callback.run();
			return;
		}
		Set<BlockLocType> previous = backup.getBlocks(mazePart);
		busy.add(maze);
		new BlockResetter(plugin, previous, ConfigSettings.BLOCKS_PLACED_PER_TICK, () -> {
			busy.remove(maze);
			try {
				backups.save(backup, mazePart);
			} catch (IOException ex) {
				reportSaveFailure(maze, ex);
				callback.run();
				return;
			}
			backup.removeMazePart(mazePart);
			Bukkit.getPluginManager().callEvent(new MazeUnbuildEvent(maze, mazePart));
			callback.run();
		}).runTaskTimer(plugin, 0, 1);
	}

	private void checkAvailable(Clip maze) throws TextException {
		if (busy.contains(maze)) {
			throw new TextException(Message.ERROR_MAZE_BUSY);
		}
	}

	private void reportSaveFailure(Clip maze, IOException ex) {
		plugin.getLogger().log(Level.SEVERE, "Could not update the built maze backup after restoring blocks.", ex);
		Player player = Bukkit.getPlayer(maze.getOwnerId());
		if (player != null) {
			Message.ERROR_INVALID_LAYOUT.sendTo(player, new Placeholder("reason", "Could not update the maze backup. Retry unbuild after fixing storage."));
		}
	}
}
