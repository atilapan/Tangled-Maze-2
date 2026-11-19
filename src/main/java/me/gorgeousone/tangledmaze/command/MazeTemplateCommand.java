package me.gorgeousone.tangledmaze.command;

import me.gorgeousone.tangledmaze.SessionHandler;
import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.cmdframework.command.BaseCommand;
import me.gorgeousone.tangledmaze.data.Message;
import me.gorgeousone.tangledmaze.event.MazeStartEvent;
import me.gorgeousone.tangledmaze.maze.MazePart;
import me.gorgeousone.tangledmaze.maze.MazeProperty;
import me.gorgeousone.tangledmaze.maze.MazeTemplate;
import me.gorgeousone.tangledmaze.maze.MazeTemplateSelection;
import me.gorgeousone.tangledmaze.maze.MazeTemplateStore;
import me.gorgeousone.tangledmaze.maze.MazeType;
import me.gorgeousone.tangledmaze.tool.ToolHandler;
import me.gorgeousone.tangledmaze.util.text.Placeholder;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.IOException;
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
	private static final List<String> ACTIONS = Arrays.asList("create", "list", "show", "load", "update", "delete");
	private final SessionHandler sessions;
	private final MazeTemplateStore store;
	private final ToolHandler tools;
	private final Logger logger;

	public MazeTemplateCommand(SessionHandler sessions, MazeTemplateStore store, ToolHandler tools, Logger logger) {
		super("template");
		setPlayerRequired(true);
		this.sessions = sessions;
		this.store = store;
		this.tools = tools;
		this.logger = logger;
	}

	@Override
	protected void onCommand(CommandSender sender, String[] args) {
		Player player = (Player) sender;
		UUID owner = player.getUniqueId();
		String action = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
		if (!ACTIONS.contains(action) || (action.equals("list") ? args.length > 1 : args.length != 2)) {
			Message.COMMAND_TEMPLATE.sendTo(player);
			return;
		}
		try {
			if (action.equals("list")) {
				list(player, store.list(owner));
				return;
			}
			String name = MazeTemplateStore.normalizeName(args[1]);
			if (name == null) {
				Message.ERROR_TEMPLATE_NAME.sendTo(player);
				return;
			}
			Placeholder label = new Placeholder("name", name);
			switch (action) {
				case "create":
					if (store.create(owner, name, capture(owner))) {
						Message.INFO_TEMPLATE_CREATED.sendTo(player, label);
					} else {
						Message.ERROR_TEMPLATE_EXISTS.sendTo(player, label);
					}
					break;
				case "update":
					if (store.update(owner, name, capture(owner))) {
						Message.INFO_TEMPLATE_UPDATED.sendTo(player, label);
					} else {
						Message.ERROR_TEMPLATE_MISSING.sendTo(player, label);
					}
					break;
				case "delete":
					if (store.delete(owner, name)) {
						Message.INFO_TEMPLATE_DELETED.sendTo(player, label);
					} else {
						Message.ERROR_TEMPLATE_MISSING.sendTo(player, label);
					}
					break;
				default:
					MazeTemplate template = store.get(owner, name);
					if (template == null) {
						Message.ERROR_TEMPLATE_MISSING.sendTo(player, label);
					} else if (action.equals("show")) {
						show(player, name, template);
					} else {
						load(player, name, template);
					}
			}
		} catch (IOException ex) {
			logger.log(Level.WARNING, "Unable to complete maze template action " + action + " for " + owner, ex);
			Message.ERROR_TEMPLATE_IO.sendTo(player);
		}
	}

	private MazeTemplate capture(UUID owner) {
		Clip maze = sessions.getMazeClip(owner);
		MazeType type = maze == null ? sessions.getMazeType(owner) : maze.getMazeType();
		return MazeTemplate.capture(type, sessions.getSettings(owner), maze == null ? sessions.getClip(owner) : maze);
	}

	private void load(Player player, String name, MazeTemplate template) {
		UUID owner = player.getUniqueId();
		Clip maze = sessions.getMazeClip(owner);
		if (maze != null && !maze.isEditable()) {
			Message.INFO_MAZE_NOT_EDITABLE.sendTo(player);
			return;
		}
		MazeTemplateSelection selection = template.getSelection();
		Clip restored = null;
		if (selection != null) {
			World world = player.getWorld();
			if (!selection.getWorldId().equals(world.getUID())) {
				Message.ERROR_TEMPLATE_WORLD.sendTo(player, new Placeholder("world", selection.getWorldName()));
				return;
			}
			restored = selection.restore(owner, world);
			Clip builtMaze = sessions.findBuiltMazeAt(restored);
			if (builtMaze != null) {
				activateSelection(owner, builtMaze);
				Message.INFO_MAZE_NOT_EDITABLE.sendTo(player);
				return;
			}
			restored.updateHeights();
			restored.setMazeType(template.getType());
		}

		sessions.setSettings(owner, template.createSettings());
		if (restored != null) {
			activateSelection(owner, restored);
			maze = restored;
		}
		sessions.setMazeType(owner, template.getType());
		Placeholder label = new Placeholder("name", name);
		if (maze == null) {
			Message.INFO_TEMPLATE_LOADED_NO_MAZE.sendTo(player, label);
		} else if (maze.getExits().isEmpty()) {
			Message.INFO_TEMPLATE_LOADED_NO_EXITS.sendTo(player, label);
		} else {
			Message.INFO_TEMPLATE_LOADED.sendTo(player, label);
		}
	}

	private void activateSelection(UUID owner, Clip clip) {
		sessions.setMazeClip(owner, clip);
		tools.resetClipTool(owner);
		Bukkit.getPluginManager().callEvent(new MazeStartEvent(clip));
	}

	private void list(Player player, Set<String> names) {
		if (names.isEmpty()) {
			Message.INFO_TEMPLATE_EMPTY.sendTo(player);
			return;
		}
		Message.INFO_TEMPLATE_LIST.sendTo(player);
		for (String name : names) {
			sendTemplateLink(player, name);
		}
	}

	private void show(Player player, String name, MazeTemplate template) {
		Message.INFO_TEMPLATE_DETAILS.sendTo(player, new Placeholder("name", name),
				new Placeholder("type", template.getType().commandName()));
		MazeTemplateSelection selection = template.getSelection();
		if (selection != null) {
			Message.INFO_TEMPLATE_SAVED_SELECTION.sendTo(player, new Placeholder("world", selection.getWorldName()));
		}
		String settings = Arrays.stream(MazeProperty.values())
				.map(property -> property.commandName() + "=" + template.getValue(property))
				.collect(Collectors.joining(", "));
		player.sendMessage(org.bukkit.ChatColor.GRAY + settings);
		for (MazePart part : MazePart.values()) {
			String materials = template.describePalette(part);
			if (materials != null) {
				Message.INFO_TEMPLATE_PALETTE.sendTo(player,
						new Placeholder("part", part.name().toLowerCase(Locale.ROOT)),
						new Placeholder("materials", materials));
			}
		}
		sendTemplateLink(player, name);
	}

	private void sendTemplateLink(Player player, String name) {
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
		return args.length == 1 ? ACTIONS : Collections.emptyList();
	}
}