package me.gorgeousone.tangledmaze.command;

import me.gorgeousone.tangledmaze.SessionHandler;
import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.cmdframework.argument.ArgValue;
import me.gorgeousone.tangledmaze.cmdframework.command.ArgCommand;
import me.gorgeousone.tangledmaze.data.Message;
import me.gorgeousone.tangledmaze.generation.MazeMap;
import me.gorgeousone.tangledmaze.generation.building.BlockPalette;
import me.gorgeousone.tangledmaze.generation.building.BuildHandler;
import me.gorgeousone.tangledmaze.maze.MazePart;
import me.gorgeousone.tangledmaze.maze.MazeSettings;
import me.gorgeousone.tangledmaze.tool.ToolHandler;
import me.gorgeousone.tangledmaze.util.MaterialUtil;
import me.gorgeousone.tangledmaze.util.MathUtil;
import me.gorgeousone.tangledmaze.util.blocktype.BlockType;
import me.gorgeousone.tangledmaze.util.text.Placeholder;
import me.gorgeousone.tangledmaze.util.text.TextException;
import org.bukkit.command.CommandSender;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The command to build the walls, floor or roof of a maze.
 */
public class BuildMazeCommand extends ArgCommand {
	
	private final SessionHandler sessionHandler;
	private final BuildHandler buildHandler;
	private final ToolHandler toolHandler;

	public BuildMazeCommand(SessionHandler sessionHandler, BuildHandler buildHandler, ToolHandler toolHandler) {
		super("build");
		addAlias("b");
		addFlag("floor");
		addFlag("roof");
		addFlag("hollow");

		this.toolHandler = toolHandler;
		this.sessionHandler = sessionHandler;
		this.buildHandler = buildHandler;
	}

	@Override
	protected void executeArgs(CommandSender sender, List<ArgValue> argValues, Set<String> usedFlags) {
		UUID playerId = getSenderId(sender);
		Clip maze = sessionHandler.getMazeClip(playerId);
		
		if (null == maze) {
			Message.ERROR_MAZE_MISSING.sendTo(sender);
			return;
		}
		if (maze.getExits().isEmpty()) {
			Message.ERROR_EXIT_MISSING.sendTo(sender);
			return;
		}
		MazeSettings settings = sessionHandler.getSettings(playerId);
		MazePart mazePart = getMazePart(usedFlags);

		if (!argValues.isEmpty()) {
			try {
				BlockPalette palette = deserializeBlockPalette(argValues);
				settings.setPalette(mazePart, palette);
			} catch (TextException e) {
				e.sendTextTo(sender);
				return;
			}
		}
		boolean areWallsHollow = usedFlags.contains("hollow");
		boolean newWalls = mazePart == MazePart.WALLS && !sessionHandler.isBuilt(maze);

		try {
			setAsync(sender);
			buildHandler.buildMaze(maze, settings, mazePart, areWallsHollow, sessionHandler.getLoadedTemplate(playerId), () -> {
				if (newWalls) {
					Message.INFO_MAZE_PART_BUILT.sendTo(sender, new Placeholder("part", "walls"));
					Message.INFO_MAZE_SEED.sendTo(sender, new Placeholder("seed", sessionHandler.getBackup(maze).getResolvedSeed()));
					reportCrossings(sender, sessionHandler.getBackup(maze).getMazeMap());
				} else {
					Message.INFO_MAZE_PART_BUILT.sendTo(sender, new Placeholder("part", mazePart.name().toLowerCase(Locale.ROOT)));
				}
				finishAsync(sender);
			});
		} catch (TextException e) {
			e.sendTextTo(sender);
			finishAsync(sender);
			return;
		}
		maze.setEditable(false);
		toolHandler.resetClipTool(playerId);
	}

	private static void reportCrossings(CommandSender sender, MazeMap map) {
		if (!map.hasColumnLayout()) {
			return;
		}
		int count = map.getRadialCrossingCount();
		if (count == 0) {
			Message.INFO_THETA_NO_RADIAL_CROSSINGS.sendTo(sender);
			return;
		}
		Placeholder value = new Placeholder("count", count);
		if (map.getRadialCrossingMode() == 1) {
			Message.INFO_THETA_ONE_SIDE_CROSSINGS.sendTo(sender, value);
		} else {
			Message.INFO_THETA_CLOSED_CROSSINGS.sendTo(sender, value);
		}
	}

	private MazePart getMazePart(Set<String> usedFlags) {
		if (usedFlags.contains("floor")) {
			return MazePart.FLOOR;
		} else if (usedFlags.contains("roof")) {
			return MazePart.ROOF;
		}
		return MazePart.WALLS;
	}

	public BlockPalette deserializeBlockPalette(List<ArgValue> args) throws TextException {
		return parseBlockPalette(args.stream().map(ArgValue::get).collect(Collectors.toList()));
	}

	/**
	 * Converts a list of material strings in the format "count(optional)*material:subId(optional)" into a BlockPalette.
	 * @param stringArgs the list of strings provided by the command sender
	 * @return the BlockPalette created from the strings
	 * @throws TextException if the strings are not in the correct format
	 */
	public static BlockPalette parseBlockPalette(List<String> stringArgs) throws TextException {
		BlockPalette palette = new BlockPalette();
		
		for (String inputString : stringArgs) {
			int count = 1;
			String materialString;
			
			if (inputString.contains("*")) {
				String[] stringParts = inputString.split("\\*", -1);
				
				if (stringParts.length != 2 || !MathUtil.isInt(stringParts[0])) {
					throw new TextException(Message.ERROR_INVALID_BLOCK_NAME, new Placeholder("block", inputString));
				}
				count = Integer.parseInt(stringParts[0]);
				materialString = stringParts[1];
			} else {
				materialString = inputString;
			}
			if (materialString.isEmpty()) {
				throw new TextException(Message.ERROR_INVALID_BLOCK_NAME, new Placeholder("block", inputString));
			}
			try {
				BlockType blockType = BlockType.get(materialString, true);
				palette.addBlock(blockType, MathUtil.clamp(count, 1, 1000));
			} catch (IllegalArgumentException e) {
				throw new TextException(Message.ERROR_INVALID_BLOCK_NAME, new Placeholder("block", materialString));
			}
		}
		return palette;
	}
	
	/**
	 * Returns a list of block names that the sender could tab complete to.
	 */
	@Override
	public List<String> getTabList(String[] stringArgs) {
		List<String> tabList = super.getTabList(stringArgs);
		
		if (!tabList.isEmpty()) {
			return tabList;
		}
		String tabbedArg = stringArgs[stringArgs.length - 1];
		String factorString;
		
		if (tabbedArg.contains("*")) {
			String[] stringParts = tabbedArg.split("\\*");
			
			if (stringParts.length != 2 || stringParts.length > 2 || !MathUtil.isInt(stringParts[0])) {
				return tabList;
			}
			factorString = stringParts[0] + "*";
			
		} else if (MathUtil.isInt(tabbedArg)) {
			factorString = tabbedArg + "*";
		} else {
			return MaterialUtil.getBlockNames();
		}
		
		for (String blockName : MaterialUtil.getBlockNames()) {
			tabList.add(factorString + blockName);
		}
		return tabList;
	}
}
