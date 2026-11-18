package me.gorgeousone.tangledmaze.command;

import me.gorgeousone.tangledmaze.SessionHandler;
import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.cmdframework.argument.ArgType;
import me.gorgeousone.tangledmaze.cmdframework.argument.ArgValue;
import me.gorgeousone.tangledmaze.cmdframework.argument.Argument;
import me.gorgeousone.tangledmaze.cmdframework.command.ArgCommand;
import me.gorgeousone.tangledmaze.data.Message;
import me.gorgeousone.tangledmaze.maze.MazeType;
import me.gorgeousone.tangledmaze.util.text.Placeholder;
import org.bukkit.command.CommandSender;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class MazeTypeCommand extends ArgCommand {
	private final SessionHandler sessions;

	public MazeTypeCommand(SessionHandler sessions) {
		super("type");
		setPlayerRequired(true);
		addArg(new Argument("type", ArgType.STRING,
				Arrays.stream(MazeType.values()).map(MazeType::commandName).toArray(String[]::new)));
		this.sessions = sessions;
	}

	@Override
	protected void executeArgs(CommandSender sender, List<ArgValue> args, Set<String> flags) {
		MazeType type = MazeType.match(args.get(0).get());
		if (type == null) {
			Message.ERROR_INVALID_MAZE_TYPE.sendTo(sender);
			return;
		}
		UUID playerId = getSenderId(sender);
		Clip maze = sessions.getMazeClip(playerId);
		if (maze != null && !maze.isEditable()) {
			Message.INFO_MAZE_NOT_EDITABLE.sendTo(sender);
			return;
		}
		sessions.setMazeType(playerId, type);
		Message.INFO_MAZE_TYPE.sendTo(sender, new Placeholder("type", type.commandName()));
	}
}
