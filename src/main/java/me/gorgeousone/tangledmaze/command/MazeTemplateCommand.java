package me.gorgeousone.tangledmaze.command;

import me.gorgeousone.tangledmaze.SessionHandler;
import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.cmdframework.command.BaseCommand;
import me.gorgeousone.tangledmaze.data.Message;
import me.gorgeousone.tangledmaze.event.MazeStartEvent;
import me.gorgeousone.tangledmaze.generation.building.BuildHandler;
import me.gorgeousone.tangledmaze.maze.MazeBackup;
import me.gorgeousone.tangledmaze.maze.MazePart;
import me.gorgeousone.tangledmaze.maze.MazeProperty;
import me.gorgeousone.tangledmaze.maze.MazeSettings;
import me.gorgeousone.tangledmaze.maze.MazeTemplate;
import me.gorgeousone.tangledmaze.maze.MazeTemplateSelection;
import me.gorgeousone.tangledmaze.maze.MazeTemplateStore;
import me.gorgeousone.tangledmaze.maze.MazeType;
import me.gorgeousone.tangledmaze.tool.ToolHandler;
import me.gorgeousone.tangledmaze.util.text.Placeholder;
import me.gorgeousone.tangledmaze.util.text.TextException;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

public final class MazeTemplateCommand extends BaseCommand {
	private static final List<String> ACTIONS = Arrays.asList("list", "show", "load", "build", "unbuild", "status", "seed", "create", "update", "delete");
	private final SessionHandler sessions;
	private final MazeTemplateStore store;
	private final ToolHandler tools;
	private final Logger logger;
	private final BuildHandler builds;

	public MazeTemplateCommand(SessionHandler sessions, MazeTemplateStore store, ToolHandler tools, BuildHandler builds, Logger logger) {
		super("template");
		this.sessions = sessions;
		this.store = store;
		this.tools = tools;
		this.builds = builds;
		this.logger = logger;
	}

	@Override
	protected void onCommand(CommandSender sender, String[] args) {
		UUID owner = getSenderId(sender);
		String action = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
		boolean build = action.equals("build");
		boolean unbuild = action.equals("unbuild");
		boolean list = action.equals("list");
		if (!ACTIONS.contains(action) || (!list && args.length < 2)
				|| args.length > (build || unbuild ? 3 : list ? 1 : 2)) {
			Message.COMMAND_TEMPLATE.sendTo(sender);
			return;
		}
		try {
			if (action.equals("list")) {
				list(sender, store.list());
				return;
			}
			String name = MazeTemplateStore.normalizeName(args[1]);
			if (name == null) {
				Message.ERROR_TEMPLATE_NAME.sendTo(sender);
				return;
			}
			Placeholder label = new Placeholder("name", name);
			if ((action.equals("create") || action.equals("update")) && !(sender instanceof Player)) {
				Message.ERROR_TEMPLATE_PLAYER_SELECTION.sendTo(sender);
				return;
			}
			switch (action) {
				case "create":
					if (store.create(name, capture(owner))) {
						Message.INFO_TEMPLATE_CREATED.sendTo(sender, label);
					} else {
						Message.ERROR_TEMPLATE_EXISTS.sendTo(sender, label);
					}
					break;
				case "update":
					if (store.update(name, capture(owner))) {
						Message.INFO_TEMPLATE_UPDATED.sendTo(sender, label);
					} else {
						Message.ERROR_TEMPLATE_MISSING.sendTo(sender, label);
					}
					break;
				case "delete":
					if (store.delete(name)) {
						Message.INFO_TEMPLATE_DELETED.sendTo(sender, label);
					} else {
						Message.ERROR_TEMPLATE_MISSING.sendTo(sender, label);
					}
					break;
				default:
					MazeTemplate template = store.get(name);
					if (action.equals("show")) {
						if (template == null) {
							Message.ERROR_TEMPLATE_MISSING.sendTo(sender, label);
						} else {
							show(sender, name, template);
						}
						return;
					}
					handleTarget(sender, name, template, action, args.length == 3 ? args[2].toLowerCase(Locale.ROOT) : "");
			}
		} catch (IOException ex) {
			logger.log(Level.WARNING, "Unable to complete maze template action " + action + " for " + owner, ex);
			Message.ERROR_TEMPLATE_IO.sendTo(sender);
		}
	}

	private MazeTemplate capture(UUID owner) {
		Clip maze = sessions.getMazeClip(owner);
		MazeType type = maze == null ? sessions.getMazeType(owner) : maze.getMazeType();
		return MazeTemplate.capture(type, sessions.getSettings(owner), maze == null ? sessions.getClip(owner) : maze);
	}

	private void handleTarget(CommandSender sender, String name, MazeTemplate template, String action, String partArg) {
		Placeholder label = new Placeholder("name", name);
		UUID owner = getSenderId(sender);
		MazeBackup backup = sessions.findTemplateBuild(name);
		if (template == null && backup == null) {
			Message.ERROR_TEMPLATE_MISSING.sendTo(sender, label);
			return;
		}
		MazeTemplateSelection selection = template == null ? null : template.getSelection();
		World world = selection == null ? null : Bukkit.getWorld(selection.getWorldId());
		if (backup == null && selection != null && world == null) {
			Message.ERROR_TEMPLATE_WORLD.sendTo(sender, new Placeholder("world", selection.getWorldName()));
			return;
		}
		Clip restored = world == null ? null : selection.restore(owner, world);
		if (backup == null && restored != null) {
			backup = sessions.findSharedBuildAt(restored);
		}
		if (action.equals("status") || action.equals("seed")) {
			if (backup == null) {
				Message.INFO_TEMPLATE_NOT_BUILT.sendTo(sender, label);
			} else if (action.equals("seed")) {
				Message.INFO_MAZE_SEED.sendTo(sender, seed(backup));
			} else {
				Message.INFO_TEMPLATE_ACTIVE.sendTo(sender, label, seed(backup));
				String parts = backup.getBuiltParts().stream().map(MazeTemplateCommand::partName).collect(Collectors.joining(", "));
				Message.INFO_TEMPLATE_BUILT_PARTS.sendTo(sender, new Placeholder("part", parts));
			}
			return;
		}
		if (action.equals("load")) {
			load(sender, name, template, restored, backup);
			return;
		}
		if (partArg.startsWith("-")) {
			partArg = partArg.substring(1);
		}
		boolean all = partArg.equals("all");
		boolean hollow = partArg.equals("hollow");
		MazePart part;
		switch (partArg) {
			case "floor": part = MazePart.FLOOR; break;
			case "roof": part = MazePart.ROOF; break;
			case "":
			case "walls":
			case "all":
			case "hollow": part = MazePart.WALLS; break;
			default: Message.ERROR_TEMPLATE_PART.sendTo(sender); return;
		}
		if (action.equals("unbuild")) {
			if (hollow) {
				Message.ERROR_TEMPLATE_PART.sendTo(sender);
			} else if (backup == null || (part != MazePart.WALLS && !backup.hasBlocks(part))) {
				Message.INFO_TEMPLATE_NOT_BUILT.sendTo(sender, label);
			} else {
				unbuild(sender, label, backup.getMaze(), part);
			}
			return;
		}
		if (all && backup != null) {
			if (!backup.hasBlocks(MazePart.FLOOR)) {
				part = MazePart.FLOOR;
			} else {
				part = MazePart.ROOF;
			}
		}
		if (backup != null && (part == MazePart.WALLS || backup.hasBlocks(part))) {
			Message.INFO_TEMPLATE_ACTIVE.sendTo(sender, label, seed(backup));
			return;
		}
		if (backup == null && restored == null) {
			Message.ERROR_TEMPLATE_SELECTION_REQUIRED.sendTo(sender, label);
			return;
		}
		Clip target = backup == null ? restored : backup.getMaze();
		MazeSettings settings = backup == null ? template.createSettings() : backup.getSettings().copy();
		if (backup == null) {
			if (target.getExits().isEmpty()) {
				Message.INFO_TEMPLATE_LOADED_NO_EXITS.sendTo(sender, label);
				return;
			}
			target.updateHeights();
			target.setMazeType(template.getType());
		}
		try {
			buildPart(sender, name, target, settings, part, hollow, all);
			setAsync(sender);
			if (sender instanceof Player) {
				activate(sender, target, name, backup == null ? settings : backup.createSessionSettings());
			}
			target.setEditable(false);
		} catch (TextException ex) {
			ex.sendTextTo(sender);
		}
	}

	private void buildPart(CommandSender sender, String name, Clip maze, MazeSettings settings, MazePart part,
	                       boolean hollow, boolean all) throws TextException {
		Placeholder label = new Placeholder("name", name);
		builds.buildMaze(maze, settings, part, hollow, name, () -> {
			try {
				if (all && part != MazePart.ROOF) {
					MazePart next = part == MazePart.WALLS && !sessions.getBackup(maze).hasBlocks(MazePart.FLOOR)
							? MazePart.FLOOR : MazePart.ROOF;
					if (!sessions.getBackup(maze).hasBlocks(next)) {
						buildPart(sender, name, maze, settings, next, false, true);
						return;
					}
				}
				Message.INFO_TEMPLATE_BUILT.sendTo(sender, label, new Placeholder("part", all ? "walls, floor and roof" : partName(part)),
						seed(sessions.getBackup(maze)));
			} catch (TextException ex) {
				ex.sendTextTo(sender);
				Message.INFO_TEMPLATE_PARTIAL.sendTo(sender, label);
			}
			finishAsync(sender);
		});
	}

	private void unbuild(CommandSender sender, Placeholder label, Clip maze, MazePart part) {
		try {
			builds.unbuildMaze(maze, part, () -> {
				MazeBackup remaining = sessions.getBackup(maze);
				if (remaining != null && remaining.hasBlocks(part)) {
					Message.ERROR_TEMPLATE_RESTORE.sendTo(sender, label);
				} else {
					Message.INFO_TEMPLATE_UNBUILT.sendTo(sender, label,
							new Placeholder("part", part == MazePart.WALLS ? "entire maze" : partName(part)));
				}
				finishAsync(sender);
			});
			setAsync(sender);
		} catch (TextException ex) {
			ex.sendTextTo(sender);
		}
	}

	private void load(CommandSender sender, String name, MazeTemplate template, Clip restored, MazeBackup backup) {
		UUID owner = getSenderId(sender);
		Placeholder label = new Placeholder("name", name);
		if (backup != null) {
			activate(sender, backup.getMaze(), name, backup.createSessionSettings());
			Message.INFO_TEMPLATE_ACTIVE.sendTo(sender, label, seed(backup));
			return;
		}
		if (restored == null && !(sender instanceof Player)) {
			Message.ERROR_TEMPLATE_SELECTION_REQUIRED.sendTo(sender, label);
			return;
		}
		MazeSettings settings = template.createSettings();
		if (restored != null) {
			restored.updateHeights();
			restored.setMazeType(template.getType());
			activate(sender, restored, name, settings);
		} else {
			sessions.setSettings(owner, settings);
			Clip current = sessions.getMazeClip(owner);
			sessions.setMazeType(owner, template.getType());
			if (current != null && !current.isEditable()) {
				Message.INFO_TEMPLATE_SETTINGS_ONLY.sendTo(sender, label);
				return;
			}
		}
		if (restored == null) {
			Message.INFO_TEMPLATE_LOADED_NO_MAZE.sendTo(sender, label);
		} else if (restored.getExits().isEmpty()) {
			Message.INFO_TEMPLATE_LOADED_NO_EXITS.sendTo(sender, label);
		} else {
			Message.INFO_TEMPLATE_LOADED.sendTo(sender, label);
		}
	}

	private void activate(CommandSender sender, Clip clip, String name, MazeSettings settings) {
		UUID owner = getSenderId(sender);
		sessions.setTemplateMaze(owner, clip, name);
		sessions.setSettings(owner, settings);
		sessions.setMazeType(owner, clip.getMazeType());
		if (sender instanceof Player) {
			tools.resetClipTool(owner);
			Bukkit.getPluginManager().callEvent(new MazeStartEvent(clip, owner));
		}
	}

	private static Placeholder seed(MazeBackup backup) {
		return new Placeholder("seed", backup.getResolvedSeed());
	}

	private static String partName(MazePart part) {
		return part.name().toLowerCase(Locale.ROOT);
	}
	private void list(CommandSender sender, Set<String> names) {
		if (names.isEmpty()) {
			Message.INFO_TEMPLATE_EMPTY.sendTo(sender);
			return;
		}
		Message.INFO_TEMPLATE_LIST.sendTo(sender);
		for (String name : names) {
			sendTemplateLink(sender, name);
		}
	}

	private void show(CommandSender sender, String name, MazeTemplate template) {
		Message.INFO_TEMPLATE_DETAILS.sendTo(sender, new Placeholder("name", name),
				new Placeholder("type", template.getType().commandName()));
		MazeTemplateSelection selection = template.getSelection();
		if (selection != null) {
			selection.coordinateLore().forEach(sender::sendMessage);
		}
		String settings = Arrays.stream(MazeProperty.values())
				.map(property -> property.commandName() + "=" + property.valueLabel(template.getValue(property)))
				.collect(Collectors.joining(", "));
		sender.sendMessage(org.bukkit.ChatColor.GRAY + settings);
		for (MazePart part : MazePart.values()) {
			String materials = template.describePalette(part);
			if (materials != null) {
				Message.INFO_TEMPLATE_PALETTE.sendTo(sender,
						new Placeholder("part", part.name().toLowerCase(Locale.ROOT)),
						new Placeholder("materials", materials));
			}
		}
		sendTemplateLink(sender, name);
	}

	private void sendTemplateLink(CommandSender sender, String name) {
		if (!(sender instanceof Player)) {
			sender.sendMessage(name);
			return;
		}
		Player player = (Player) sender;
		String loadCommand = "/maze template load " + name;
		TextComponent row = new TextComponent(name + "  ");
		TextComponent load = new TextComponent("[Load]");
		load.setColor(ChatColor.GREEN);
		load.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, loadCommand));
		row.addExtra(load);
		try {
			player.spigot().sendMessage(row);
		} catch (NoSuchMethodError ex) {
			player.sendMessage(name + "  " + loadCommand);
		}
	}

	@Override
	public List<String> getTabList(String[] args) {
		if (args.length == 1) {
			return ACTIONS;
		}
		if (args.length == 2 && ACTIONS.contains(args[0].toLowerCase(Locale.ROOT))
				&& !args[0].equalsIgnoreCase("create") && !args[0].equalsIgnoreCase("list")) {
			try {
				return new ArrayList<>(store.list());
			} catch (IOException ex) {
				return Collections.emptyList();
			}
		}
		if (args.length == 3 && args[0].equalsIgnoreCase("build")) {
			return Arrays.asList("walls", "hollow", "floor", "roof", "all");
		}
		if (args.length == 3 && args[0].equalsIgnoreCase("unbuild")) {
			return Arrays.asList("all", "floor", "roof");
		}
		return Collections.emptyList();
	}
}