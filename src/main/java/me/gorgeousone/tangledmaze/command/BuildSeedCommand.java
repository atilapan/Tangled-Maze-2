package me.gorgeousone.tangledmaze.command;

import me.gorgeousone.tangledmaze.SessionHandler;
import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.cmdframework.command.BaseCommand;
import me.gorgeousone.tangledmaze.data.Message;
import me.gorgeousone.tangledmaze.util.text.Placeholder;
import org.bukkit.command.CommandSender;

public final class BuildSeedCommand extends BaseCommand {
	private final SessionHandler sessions;

	public BuildSeedCommand(SessionHandler sessions) {
		super("seed");
		this.sessions = sessions;
	}

	@Override
	protected void onCommand(CommandSender sender, String[] args) {
		Clip maze = sessions.getMazeClip(getSenderId(sender));
		if (maze == null || !sessions.isBuilt(maze)) {
			Message.INFO_MAZE_NOT_BUILT.sendTo(sender);
			return;
		}
		Message.INFO_MAZE_SEED.sendTo(sender, new Placeholder("seed", sessions.getBackup(maze).getResolvedSeed()));
	}
}
