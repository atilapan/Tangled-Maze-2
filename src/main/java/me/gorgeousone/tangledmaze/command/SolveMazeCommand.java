package me.gorgeousone.tangledmaze.command;

import me.gorgeousone.tangledmaze.SessionHandler;
import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.cmdframework.command.BaseCommand;
import me.gorgeousone.tangledmaze.data.Message;
import me.gorgeousone.tangledmaze.generation.GridCell;
import me.gorgeousone.tangledmaze.generation.InvalidLayoutException;
import me.gorgeousone.tangledmaze.generation.MazeMap;
import me.gorgeousone.tangledmaze.generation.MazeSolver;
import me.gorgeousone.tangledmaze.maze.MazeBackup;
import me.gorgeousone.tangledmaze.maze.MazeProperty;
import me.gorgeousone.tangledmaze.render.RenderHandler;
import me.gorgeousone.tangledmaze.render.RenderSession;
import me.gorgeousone.tangledmaze.util.text.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Set;
import java.util.UUID;

/**
 * The command to render the solution of a maze with fake blocks to the player.
 */
public class SolveMazeCommand extends BaseCommand {
	
	private final SessionHandler sessionHandler;
	private final RenderHandler renderHandler;
	
	public SolveMazeCommand(
			SessionHandler sessionHandler,
			RenderHandler renderHandler) {
		super("solve");
		setPlayerRequired(true);
		
		this.sessionHandler = sessionHandler;
		this.renderHandler = renderHandler;
	}
	
	@Override
	protected void onCommand(CommandSender sender, String[] args) {
		UUID playerId = getSenderId(sender);
		Clip maze = sessionHandler.getMazeClip(playerId);
		
		if (null == maze) {
			Message.ERROR_MAZE_MISSING.sendTo(sender);
			return;
		}
		if (!sessionHandler.isBuilt(maze)) {
			Message.INFO_MAZE_NOT_BUILT.sendTo(sender);
			return;
		}
		Player player = (Player) sender;
		if (!maze.getWorld().equals(player.getWorld())) {
			Message.ERROR_MAZE_WRONG_WORLD.sendTo(sender, new Placeholder("world", maze.getWorld().getName()));
			return;
		}
		MazeBackup backup = sessionHandler.getBackup(maze);
		try {
			backup.createMazeMapIfAbsent();
		} catch (InvalidLayoutException ex) {
			Message.ERROR_INVALID_LAYOUT.sendTo(sender, new Placeholder("reason", ex.getMessage()));
			return;
		}
		MazeMap mazeMap = backup.getMazeMap();
		
		int exitCount = mazeMap.hasColumnLayout() ? mazeMap.getColumnExits().size() : mazeMap.getPathMap().getExits().size();
		if (exitCount < 2) {
			Message.INFO_MAZE_SINGLE_EXIT.sendTo(sender);
			return;
		}
		int solutions = backup.getSettings().getValue(MazeProperty.SOLUTIONS);
		RenderSession render = renderHandler.getPlayerRender(playerId);
		if (mazeMap.hasColumnLayout()) {
			renderHandler.displayColumnSolution(render, mazeMap, MazeSolver.findColumnSolutions(mazeMap, solutions));
		} else {
			Set<GridCell> solution = MazeSolver.findGridSolutions(mazeMap.getPathMap(), solutions);
			renderHandler.displayMazeSolution(render, mazeMap, solution);
		}
	}
}
