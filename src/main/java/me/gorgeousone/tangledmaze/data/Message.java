package me.gorgeousone.tangledmaze.data;

import me.gorgeousone.tangledmaze.util.text.Text;
import org.bukkit.ChatColor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * A class that stores all messages and help pages of the plugin read from the language.yml.
 */
public class Message {

	public static Text
			COMMAND_ADD,
			COMMAND_BUILD,
			COMMAND_CUT,
			COMMAND_LOOT,
			COMMAND_SETTING,
			COMMAND_SEED,
			COMMAND_TEMPLATE,
			COMMAND_SOLVE,
			COMMAND_START,
			COMMAND_TELEPORT,
			COMMAND_TOOL,
			COMMAND_UNBUILD,
			COMMAND_UNDO,
			COMMAND_WAND,
			COMMAND_TYPE,
			TOOL_RECT,
			TOOL_CIRC,
			TOOL_TRI,
			TOOL_EXIT,
			TOOL_BRUSH,
			INFO_LOOT_PLUGIN_NOT_FOUND,
			INFO_LOOT_REMOVE,
			INFO_LOOT_RESPAWN,
			INFO_LOOT_SPAWN,
			INFO_MAZE_BUILD,
			INFO_MAZE_NOT_EDITABLE,
			INFO_MAZE_NOT_BUILT,
			INFO_MAZE_SINGLE_EXIT,
			INFO_MAZE_UNBUILD,
			INFO_MAZE_TYPE,
			INFO_MAZE_WAND_USAGE,
			INFO_PLUGIN_RELOAD,
			INFO_SETTING_CHANGE,
			INFO_SETTING_INFO,
			INFO_SETTING_SEED_INFO,
			INFO_SETTING_RADIAL_CROSSING_INFO,
			INFO_SETTING_CROSSING_PRIORITY_INFO,
			INFO_SETTING_E_INFO,
			INFO_SETTING_R_INFO,
			INFO_THETA_NO_RADIAL_CROSSINGS,
			INFO_THETA_ONE_SIDE_CROSSINGS,
			INFO_THETA_CLOSED_CROSSINGS,
			INFO_TOOL_SWITCH,
			INFO_TEMPLATE_LIST,
			INFO_TEMPLATE_EMPTY,
			INFO_TEMPLATE_CREATED,
			INFO_TEMPLATE_UPDATED,
			INFO_TEMPLATE_DELETED,
			INFO_TEMPLATE_LOADED,
			INFO_TEMPLATE_LOADED_NO_MAZE,
			INFO_TEMPLATE_LOADED_NO_EXITS,
			INFO_TEMPLATE_SAVED_SELECTION,
			INFO_TEMPLATE_DETAILS,
			INFO_TEMPLATE_PALETTE,
			ERROR_TEMPLATE_NAME,
			ERROR_TEMPLATE_EXISTS,
			ERROR_TEMPLATE_MISSING,
			ERROR_TEMPLATE_IO,
			ERROR_TEMPLATE_WORLD,
			ERROR_CLIPBOARD_MISSING,
			ERROR_EXIT_MISSING,
			ERROR_INVALID_BLOCK_NAME,
			ERROR_LOOT_CHEST_NAME_NOT_FOUND,
			ERROR_MISSING_PERMISSION,
			ERROR_INVALID_BLOCK_PROPERTY,
			ERROR_INVALID_SETTING,
			ERROR_INVALID_TOOL,
			ERROR_MAZE_MISSING,
			ERROR_MAZE_WRONG_WORLD,
			ERROR_INVALID_MAZE_TYPE,
			INFO_MAZE_SEED,
			INFO_MAZE_PART_BUILT,
			INFO_MAZE_PART_UNBUILT,
			INFO_TEMPLATE_ACTIVE,
			INFO_TEMPLATE_NOT_BUILT,
			INFO_TEMPLATE_BUILT,
			INFO_TEMPLATE_BUILT_PARTS,
			INFO_TEMPLATE_UNBUILT,
			INFO_TEMPLATE_PARTIAL,
			INFO_TEMPLATE_SETTINGS_ONLY,
			ERROR_MAZE_BUSY,
			ERROR_TEMPLATE_PART,
			ERROR_TEMPLATE_RESTORE,
			ERROR_TEMPLATE_SELECTION_REQUIRED,
			ERROR_TEMPLATE_PLAYER_SELECTION,
			ERROR_INVALID_LAYOUT;

	public static Text[] helpPages() {
		return new Text[]{
				COMMAND_WAND,
			COMMAND_TYPE,
				COMMAND_START,
				COMMAND_ADD,
				COMMAND_CUT,
				COMMAND_TOOL,
				COMMAND_SETTING,
				COMMAND_SEED,
			COMMAND_TEMPLATE,
				COMMAND_UNDO,
				COMMAND_BUILD,
				COMMAND_UNBUILD,
				COMMAND_TELEPORT,
				COMMAND_SOLVE,
				COMMAND_LOOT,
				COMMAND_TYPE
		};
	}

	public static void loadLanguage(FileConfiguration langConfig) {
		ConfigurationSection helps = langConfig.getConfigurationSection("help-pages");
		COMMAND_WAND = createHelpText("/maze wand", helps, "wand-command");
		COMMAND_TYPE = createHelpText("/maze type <grid|theta>", helps, "type-command");
		COMMAND_START = createHelpText("/maze start", helps, "start-command");
		COMMAND_ADD = createHelpText("/maze add", helps, "add-command");
		COMMAND_CUT = createHelpText("/maze cut", helps, "cut-command");

		TOOL_RECT = createHelpText(ChatColor.YELLOW + "rectangle", helps, "tools.rectangle");
		TOOL_CIRC = createHelpText(ChatColor.YELLOW + "circle", helps, "tools.circle");
		TOOL_TRI = createHelpText(ChatColor.YELLOW + "triangle", helps, "tools.triangle");
		TOOL_EXIT = createHelpText(ChatColor.YELLOW + "exit", helps, "tools.exit");
		TOOL_BRUSH = createHelpText(ChatColor.YELLOW + "brush", helps, "tools.brush");
		COMMAND_TOOL = createHelpText("/maze tool <tool>", helps, "tool-command");
		COMMAND_TOOL.add(TOOL_RECT);
		COMMAND_TOOL.add(TOOL_CIRC);
		COMMAND_TOOL.add(TOOL_TRI);
		COMMAND_TOOL.add(TOOL_EXIT);
		COMMAND_TOOL.add(TOOL_BRUSH);

		COMMAND_SETTING = createHelpText("/maze setting <setting> <integer>", helps, "settings-command");
		COMMAND_SETTING.add(createHelpText(ChatColor.YELLOW + "wallheight", helps, "settings.wall-height"));
		COMMAND_SETTING.add(createHelpText(ChatColor.YELLOW + "pathwidth", helps, "settings.path-width"));
		COMMAND_SETTING.add(createHelpText(ChatColor.YELLOW + "wallwidth", helps, "settings.wall-width"));
		COMMAND_SETTING.add(createHelpText(ChatColor.YELLOW + "roofwidth", helps, "settings.roof-width"));
		COMMAND_SETTING.add(createHelpText(ChatColor.YELLOW + "curliness", helps, "settings.curliness"));
		COMMAND_SETTING.add(createHelpText(ChatColor.YELLOW + "roomcount", helps, "settings.room-count"));
		COMMAND_SETTING.add(createHelpText(ChatColor.YELLOW + "roomsize", helps, "settings.room-size"));

		COMMAND_SEED = createHelpText("/maze seed", helps, "seed-command");
		COMMAND_TEMPLATE = createHelpText("/maze template", helps, "template-command");
		COMMAND_UNDO = createHelpText("/maze undo", helps, "undo-command");
		COMMAND_BUILD = createHelpText("/maze build [maze part] <blocks>...", helps, "build-command");
		COMMAND_UNBUILD = createHelpText("/maze unbuild [maze part]", helps, "unbuild-command");
		COMMAND_TELEPORT = createHelpText("/maze teleport", helps, "teleport-command");
		COMMAND_SOLVE = createHelpText("/maze solve", helps, "solve-command");
		COMMAND_LOOT = createHelpText("/maze loot <spawn/respawn/remove>", helps, "loot-command");


		ConfigurationSection infos = langConfig.getConfigurationSection("infos");
		INFO_PLUGIN_RELOAD = createInfo("plugin-reload", infos);
		INFO_MAZE_WAND_USAGE = createInfo("maze-wand-usage", infos);
		INFO_TOOL_SWITCH = createInfo("tool-switch", infos);
		INFO_TEMPLATE_LIST = createInfo("template-list", infos);
		INFO_TEMPLATE_EMPTY = createInfo("template-empty", infos);
		INFO_TEMPLATE_CREATED = createInfo("template-created", infos);
		INFO_TEMPLATE_UPDATED = createInfo("template-updated", infos);
		INFO_TEMPLATE_DELETED = createInfo("template-deleted", infos);
		INFO_TEMPLATE_LOADED = createInfo("template-loaded", infos);
		INFO_TEMPLATE_LOADED_NO_MAZE = createInfo("template-loaded-no-maze", infos);
		INFO_TEMPLATE_LOADED_NO_EXITS = createInfo("template-loaded-no-exits", infos);
		INFO_TEMPLATE_SAVED_SELECTION = createInfo("template-saved-selection", infos);
		INFO_TEMPLATE_DETAILS = createInfo("template-details", infos);
		INFO_TEMPLATE_PALETTE = createInfo("template-palette", infos);
		INFO_SETTING_CHANGE = createInfo("setting-change", infos);
		INFO_SETTING_INFO = createInfo("setting-info", infos);
		INFO_SETTING_SEED_INFO = createInfo("setting-seed-info", infos);
		INFO_SETTING_RADIAL_CROSSING_INFO = createInfo("setting-radial-crossing-info", infos);
		INFO_SETTING_CROSSING_PRIORITY_INFO = createInfo("setting-crossing-priority-info", infos);
		INFO_SETTING_E_INFO = createInfo("setting-e-info", infos);
		INFO_SETTING_R_INFO = createInfo("setting-r-info", infos);
		INFO_THETA_NO_RADIAL_CROSSINGS = createInfo("theta-no-radial-crossings", infos);
		INFO_THETA_ONE_SIDE_CROSSINGS = createInfo("theta-one-side-crossings", infos);
		INFO_THETA_CLOSED_CROSSINGS = createInfo("theta-closed-crossings", infos);
		INFO_MAZE_NOT_BUILT = createInfo("maze-not-built", infos);
		INFO_MAZE_NOT_EDITABLE = createInfo("maze-not-editable", infos);
		INFO_MAZE_TYPE = createInfo("maze-type", infos);
		INFO_MAZE_BUILD = createInfo("maze-build", infos);
		INFO_MAZE_UNBUILD = createInfo("maze-unbuild", infos);
		INFO_MAZE_SINGLE_EXIT = createInfo("maze-single-exit", infos);
		INFO_LOOT_PLUGIN_NOT_FOUND = createInfo("loot-plugin-not-found", infos);
		INFO_LOOT_SPAWN = createInfo("loot-spawn", infos);
		INFO_LOOT_RESPAWN = createInfo("loot-respawn", infos);
		INFO_LOOT_REMOVE = createInfo("loot-remove", infos);

		ConfigurationSection errors = langConfig.getConfigurationSection("errors");
		ERROR_MISSING_PERMISSION = createError("missing-permission", errors);
		ERROR_CLIPBOARD_MISSING = createError("clipboard-missing", errors);
		ERROR_INVALID_MAZE_TYPE = createError("invalid-maze-type", errors);
		ERROR_TEMPLATE_NAME = createError("template-name", errors);
		ERROR_TEMPLATE_EXISTS = createError("template-exists", errors);
		ERROR_TEMPLATE_MISSING = createError("template-missing", errors);
		ERROR_TEMPLATE_IO = createError("template-io", errors);
		ERROR_TEMPLATE_WORLD = createError("template-world", errors);
		ERROR_INVALID_LAYOUT = createError("invalid-layout", errors);
		ERROR_MAZE_MISSING = createError("maze-missing", errors);
		ERROR_MAZE_WRONG_WORLD = createError("maze-wrong-world", errors);
		ERROR_EXIT_MISSING = createError("no-exit-missing", errors);
		ERROR_LOOT_CHEST_NAME_NOT_FOUND = createError("loot-chest-name-not-found", errors);
		ERROR_INVALID_TOOL = createError("invalid-tool", errors);
		ERROR_INVALID_SETTING = createError("invalid-setting", errors);
		ERROR_INVALID_BLOCK_NAME = createError("invalid-block-name", errors);
		ERROR_INVALID_BLOCK_PROPERTY = createError("invalid-block-property", errors);
		INFO_MAZE_SEED = createInfo("maze-seed", infos);
		INFO_MAZE_PART_BUILT = createInfo("maze-part-built", infos);
		INFO_MAZE_PART_UNBUILT = createInfo("maze-part-unbuilt", infos);
		INFO_TEMPLATE_ACTIVE = createInfo("template-active", infos);
		INFO_TEMPLATE_NOT_BUILT = createInfo("template-not-built", infos);
		INFO_TEMPLATE_BUILT = createInfo("template-built", infos);
		INFO_TEMPLATE_BUILT_PARTS = createInfo("template-built-parts", infos);
		INFO_TEMPLATE_UNBUILT = createInfo("template-unbuilt", infos);
		INFO_TEMPLATE_PARTIAL = createInfo("template-partial", infos);
		INFO_TEMPLATE_SETTINGS_ONLY = createInfo("template-settings-only", infos);
		ERROR_MAZE_BUSY = createError("maze-busy", errors);
		ERROR_TEMPLATE_PART = createError("template-part", errors);
		ERROR_TEMPLATE_RESTORE = createError("template-restore", errors);
		ERROR_TEMPLATE_SELECTION_REQUIRED = createError("template-selection-required", errors);
		ERROR_TEMPLATE_PLAYER_SELECTION = createError("template-player-selection", errors);

	}

	private static Text createHelpText(String header, ConfigurationSection section, String path) {
		return new Text(ChatColor.DARK_GREEN + header + "\\n" + ChatColor.GREEN + section.get(path));
	}

	public static Text createInfo(String path, ConfigurationSection section) {
		return new Text(Constants.prefix + section.getString(path));
	}

	private static Text createError(String path, ConfigurationSection section) {
		return new Text(ChatColor.RED + section.getString(path));
	}
}
