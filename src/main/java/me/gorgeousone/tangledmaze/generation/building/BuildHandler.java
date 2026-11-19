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
import me.gorgeousone.tangledmaze.generation.InvalidLayoutException;
import me.gorgeousone.tangledmaze.generation.MazeMap;
import me.gorgeousone.tangledmaze.maze.MazeBackup;
import me.gorgeousone.tangledmaze.maze.MazePart;
import me.gorgeousone.tangledmaze.maze.MazeProperty;
import me.gorgeousone.tangledmaze.maze.MazeSettings;
import me.gorgeousone.tangledmaze.SessionHandler;
import me.gorgeousone.tangledmaze.util.BlockVec;
import me.gorgeousone.tangledmaze.util.text.Placeholder;
import me.gorgeousone.tangledmaze.util.text.TextException;
import me.gorgeousone.tangledmaze.view.LimitedView;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.util.Set;
import java.util.logging.Level;

/**
 * A class to handle the building and unbuilding of maze walls, floor and roof distributed over time.
 */
public class BuildHandler {
	
	private final JavaPlugin plugin;
	private final SessionHandler sessionHandler;
	private final LimitedView limitedView;
	
	public BuildHandler(JavaPlugin plugin, SessionHandler sessionHandler, LimitedView limitedView) {
		this.plugin = plugin;
		this.sessionHandler = sessionHandler;
		this.limitedView = limitedView;
	}
	
	/**
	 * Starts the building process of maze walls, floor or roof.
	 * @param callback a runnable that is called after the building process is finished
	 * @throws TextException if the maze is not built yet
	 */
	public void buildMaze(Clip maze, MazeSettings settings, MazePart mazePart, boolean areWallsHollow, Runnable callback) throws TextException {
		if (mazePart != MazePart.WALLS && !sessionHandler.isBuilt(maze)) {
			throw new TextException(Message.INFO_MAZE_NOT_BUILT);
		}
		boolean firstBuild = mazePart == MazePart.WALLS && !sessionHandler.isBuilt(maze);
		boolean requestLimitedView = firstBuild && settings.getValue(MazeProperty.LIMITED_VIEW) > 0;
		if (requestLimitedView && !limitedView.isAvailable()) {
			throw new TextException(Message.ERROR_INVALID_LAYOUT,
					new Placeholder("reason", "Limited view requires PacketEvents and Minecraft 1.21.5 or newer."));
		}
		MazeBackup backup = sessionHandler.backupMaze(maze, settings);
		try {
			backup.createMazeMapIfAbsent(settings);
		} catch (InvalidLayoutException e) {
			throw new TextException(Message.ERROR_INVALID_LAYOUT, new Placeholder("reason", e.getMessage()));
		}
		MazeMap mazeMap = backup.getMazeMap();
		
		createBlockSegments(backup, mazePart, mazeMap, settings, areWallsHollow);
		Set<BlockVec> blocks = backup.getPartBlockLocs(mazePart).listBlocks();
		if (requestLimitedView || limitedView.contains(mazeMap)) {
			try {
				if (!limitedView.isAvailable()) {
					throw new IOException("PacketEvents is unavailable.");
				}
				limitedView.protect(mazeMap, settings, blocks, maze.getExits().get(0), requestLimitedView);
			} catch (IOException ex) {
				if (firstBuild) {
					sessionHandler.removeBackup(maze);
				}
				plugin.getLogger().log(Level.WARNING, "Could not prepare the limited-view mask.", ex);
				throw new TextException(Message.ERROR_INVALID_LAYOUT, new Placeholder("reason", ex.getMessage()));
			}
		}
		settings.computePaletteIfAbsent(mazePart);

		new BlockPlacer(mazeMap.getWorld(), blocks, settings.getPalette(mazePart), ConfigSettings.BLOCKS_PLACED_PER_TICK, backupBlocks -> {
			backup.setBlocksIfAbsent(mazePart, backupBlocks);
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
		if (!sessionHandler.isBuilt(maze)) {
			throw new TextException(Message.INFO_MAZE_NOT_BUILT);
		}
		MazeBackup backup = sessionHandler.getBackup(maze);
		
		//unbuild the whole maze
		if (mazePart == MazePart.WALLS) {
			new BlockResetter(plugin, backup.getAllBlocks(), ConfigSettings.BLOCKS_PLACED_PER_TICK, () -> {
				limitedView.remove(backup.getMazeMap());
				backup.removeAllMazeParts();
				backup.getMaze().updateHeights();
				backup.getMaze().setEditable(true);
				Bukkit.getPluginManager().callEvent(new MazeUnbuildEvent(maze, mazePart));
				callback.run();
			}).runTaskTimer(plugin, 0, 1);
			return;
		}
		if (!backup.getBuiltParts().contains(mazePart)) {
			callback.run();
			return;
		}
		new BlockResetter(plugin, backup.getBlocks(mazePart), ConfigSettings.BLOCKS_PLACED_PER_TICK, () -> {
			backup.removeMazePart(mazePart);
			Bukkit.getPluginManager().callEvent(new MazeUnbuildEvent(maze, mazePart));
			callback.run();
		}).runTaskTimer(plugin, 0, 1);
	}
}
