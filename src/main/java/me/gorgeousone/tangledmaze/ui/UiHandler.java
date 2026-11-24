package me.gorgeousone.tangledmaze.ui;

import me.gorgeousone.tangledmaze.SessionHandler;
import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.command.BuildMazeCommand;
import me.gorgeousone.tangledmaze.data.Constants;
import me.gorgeousone.tangledmaze.data.Message;
import me.gorgeousone.tangledmaze.generation.building.BlockPalette;
import me.gorgeousone.tangledmaze.maze.MazeBackup;
import me.gorgeousone.tangledmaze.maze.MazePart;
import me.gorgeousone.tangledmaze.maze.MazeProperty;
import me.gorgeousone.tangledmaze.maze.MazeSettings;
import me.gorgeousone.tangledmaze.maze.MazeTemplate;
import me.gorgeousone.tangledmaze.maze.MazeTemplateStore;
import me.gorgeousone.tangledmaze.maze.MazeType;
import me.gorgeousone.tangledmaze.render.RenderHandler;
import me.gorgeousone.tangledmaze.tool.ToolHandler;
import me.gorgeousone.tangledmaze.util.ItemUtil;
import me.gorgeousone.tangledmaze.util.MaterialUtil;
import me.gorgeousone.tangledmaze.util.text.Placeholder;
import me.gorgeousone.tangledmaze.util.text.Text;
import me.gorgeousone.tangledmaze.util.text.TextException;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.conversations.ConversationContext;
import org.bukkit.conversations.ConversationFactory;
import org.bukkit.conversations.Prompt;
import org.bukkit.conversations.StringPrompt;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.stream.Collectors;

/** Inventory menus opened from the maze wand. */
public class UiHandler {
	private static final int TEMPLATES_PER_PAGE = 45;
	private final JavaPlugin plugin;
	private final ToolHandler tools;
	private final SessionHandler sessions;
	private final RenderHandler renders;
	private final MazeTemplateStore templates;
	private final Map<UUID, ChestUi> openMenus = new HashMap<>();

	public UiHandler(JavaPlugin plugin, ToolHandler tools, SessionHandler sessions, RenderHandler renders,
	                 MazeTemplateStore templates) {
		this.plugin = plugin;
		this.tools = tools;
		this.sessions = sessions;
		this.renders = renders;
		this.templates = templates;
	}

	public void openMenu(Player player) {
		UUID owner = player.getUniqueId();
		Clip maze = sessions.getMazeClip(owner);
		MazeBackup backup = maze == null ? null : sessions.getBackup(maze);
		ChestUi menu = new ChestUi(5, "Tangled Maze");
		header(menu);
		menu.setItem(4, ItemUtil.nameItem(Material.MAP, maze == null ? "No active maze" : title(maze.getMazeType().commandName()) + " maze",
				maze == null ? "Select an area with the wand or load a template" : maze.getWorld().getName(),
				backup == null ? "Mark an entrance and exit before building" : "Build seed " + backup.getResolvedSeed()));
		button(menu, 10, Material.COMPASS, "Maze settings", this::openSettings, "Layout, generation and limited view");
		button(menu, 12, Material.BOOK, "Shared templates", p -> openTemplates(p, 0), "Load presets or manage their builds");
		button(menu, 14, MaterialUtil.match("GOLDEN_PICKAXE", "GOLD_PICKAXE"), "Build and restore", this::openBuildMenu,
				"Walls, floor, roof and solution");
		button(menu, 16, Material.ENDER_PEARL, "Go to the maze", p -> closeAndRun(p, "tp"));

		command(menu, 19, Material.PAPER, Message.TOOL_RECT, "tool rectangle");
		command(menu, 20, Material.MAGMA_CREAM, Message.TOOL_CIRC, "tool circle");
		command(menu, 21, Material.PRISMARINE_SHARD, Message.TOOL_TRI, "tool triangle");
		command(menu, 23, MaterialUtil.match("DARK_OAK_DOOR_ITEM", "DARK_OAK_DOOR"), Message.TOOL_EXIT, "tool exit");
		command(menu, 24, MaterialUtil.match("BRUSH", "FEATHER"), Message.TOOL_BRUSH, "tool brush");
		menu.toggleHighlight(19 + tools.createClipTypeIfAbsent(owner).ordinal(), true);
		menu.toggleHighlight(23 + tools.createToolIfAbsent(owner).ordinal(), true);
		button(menu, 28, Material.EMERALD, "Start from selection", p -> closeAndRun(p, "start"));
		command(menu, 30, Material.IRON_PICKAXE, Message.COMMAND_ADD, "add");
		command(menu, 32, Material.SHEARS, Message.COMMAND_CUT, "cut");
		command(menu, 34, Material.REDSTONE, Message.COMMAND_UNDO, "undo");
		button(menu, 40, Material.BARRIER, "Close", Player::closeInventory);
		open(player, menu);
	}

	private void openBuildMenu(Player player) {
		Clip maze = sessions.getMazeClip(player.getUniqueId());
		MazeBackup backup = maze == null ? null : sessions.getBackup(maze);
		ChestUi menu = new ChestUi(4, "Build and Restore");
		header(menu);
		if (backup != null) {
			button(menu, 4, Material.PAPER, "Build seed " + backup.getResolvedSeed(), p -> closeAndRun(p, "seed"),
					"Click to show the seed in chat");
		} else {
			menu.setItem(4, ItemUtil.nameItem(Material.PAPER, maze == null ? "Start or load a maze first" : "Ready to configure"));
		}
		if (maze != null && backup == null) {
			button(menu, 11, Material.BRICK, "Build solid walls", p -> closeAndRun(p, "build"));
			button(menu, 15, Material.GLASS, "Build hollow walls", p -> closeAndRun(p, "build -hollow"));
		}
		if (backup != null) {
			partAction(menu, 11, Material.BRICK, MazePart.FLOOR, backup);
			partAction(menu, 13, Material.STONE, MazePart.ROOF, backup);
			button(menu, 15, Material.TNT, "Restore entire maze area", p ->
					confirm(p, "Restore the maze area?", "unbuild", this::openBuildMenu), "Restore the original blocks");
			button(menu, 21, Material.EMERALD_BLOCK, "Show solution", p -> closeAndRun(p, "solve"));
			button(menu, 23, Material.COAL, "Hide solution", p -> {
				renders.hideSolution(p.getUniqueId());
				openBuildMenu(p);
			});
		}
		button(menu, 31, Material.ARROW, "Back", this::openMenu);
		open(player, menu);
	}

	private void partAction(ChestUi menu, int slot, Material material, MazePart part, MazeBackup backup) {
		String name = part.name().toLowerCase(Locale.ROOT);
		if (backup.hasBlocks(part)) {
			button(menu, slot, material, "Restore " + name, p ->
					confirm(p, "Restore " + name + "?", "unbuild -" + name, this::openBuildMenu));
		} else {
			button(menu, slot, material, "Build " + name, p -> closeAndRun(p, "build -" + name));
		}
	}

	private static void header(ChestUi menu) {
		Material divider = MaterialUtil.match("GRAY_STAINED_GLASS_PANE", "STAINED_GLASS_PANE", "THIN_GLASS");
		for (int slot = 0; slot < 9; slot++) {
			menu.setItem(slot, ItemUtil.nameItem(divider, " "));
		}
	}

	private static String title(String name) {
		return Character.toUpperCase(name.charAt(0)) + name.substring(1);
	}
	public boolean ownsMenu(Player player, Inventory inventory) {
		ChestUi menu = openMenus.get(player.getUniqueId());
		return menu != null && menu.getInventory().equals(inventory);
	}

	public void handleClick(Player player, Inventory inventory, int slot) {
		// Bukkit applies the inventory transaction after calling listeners. Open or close menus on the next tick.
		plugin.getServer().getScheduler().runTask(plugin, () -> {
			if (canUse(player) && ownsMenu(player, inventory)) {
				openMenus.get(player.getUniqueId()).onClickSlot(player, slot);
			}
		});
	}

	public void handleClose(Player player, Inventory inventory) {
		if (ownsMenu(player, inventory)) {
			remove(player.getUniqueId());
		}
	}

	public void remove(UUID playerId) {
		openMenus.remove(playerId);
	}

	private void openSettings(Player player) {
		MazeSettings settings = sessions.getSettings(player.getUniqueId());
		MazeType current = sessions.getMazeType(player.getUniqueId());
		ChestUi menu = new ChestUi(6, "Maze Settings");
		header(menu);
		menu.setItem(4, ItemUtil.nameItem(Material.COMPASS, "Generation settings", "Changes apply when you build"));
		for (MazeType type : MazeType.values()) {
			int slot = type == MazeType.GRID ? 11 : 15;
			button(menu, slot, type == MazeType.GRID ? Material.MAP : Material.COMPASS,
					type == MazeType.GRID ? "Grid layout" : "Theta layout", p -> {
						run(p, "type " + type.commandName());
						openSettings(p);
					}, type == MazeType.GRID ? "Rectangular junctions and corridors" : "Circular rings and radial corridors");
			if (type == current) {
				menu.toggleHighlight(slot, true);
			}
		}
		setting(menu, 19, Material.BRICK, MazeProperty.WALL_HEIGHT, settings);
		setting(menu, 20, Material.BRICK, MazeProperty.WALL_WIDTH, settings);
		setting(menu, 21, Material.SANDSTONE, MazeProperty.PATH_WIDTH, settings);
		setting(menu, 22, Material.STONE, MazeProperty.ROOF_WIDTH, settings);
		setting(menu, 23, Material.COMPASS, MazeProperty.CURLINESS, settings);
		setting(menu, 24, MaterialUtil.match("OAK_DOOR", "WOOD_DOOR"), MazeProperty.ROOM_COUNT, settings);
		setting(menu, 25, Material.MAP, MazeProperty.ROOM_SIZE, settings);
		setting(menu, 28, Material.EMERALD, MazeProperty.SOLUTIONS, settings);
		setting(menu, 29, Material.PAPER, MazeProperty.SEED, settings);
		setting(menu, 30, Material.COMPASS, MazeProperty.LIMITED_VIEW, settings);
		if (current == MazeType.THETA) {
			setting(menu, 32, Material.BRICK, MazeProperty.RADIAL_CROSSING, settings);
			setting(menu, 33, Material.ARROW, MazeProperty.CROSSING_PRIORITY, settings);
			setting(menu, 34, Material.PAPER, MazeProperty.E, settings);
			setting(menu, 43, Material.PAPER, MazeProperty.R, settings);
		}
		button(menu, 40, Material.STONE, "Block palettes and mask", this::openMaterials, "Wall, floor, roof and mask materials");
		button(menu, 49, Material.ARROW, "Back", this::openMenu);
		open(player, menu);
	}

	private void setting(ChestUi menu, int slot, Material icon, MazeProperty property, MazeSettings settings) {
		button(menu, slot, icon, settingName(property), p -> openSetting(p, property),
				property.valueLabel(settings.getValue(property)), settingHint(property));
	}

	private void openMaterials(Player player) {
		MazeSettings settings = sessions.getSettings(player.getUniqueId());
		ChestUi menu = new ChestUi(4, "Block Palettes and Mask");
		header(menu);
		menu.setItem(4, ItemUtil.nameItem(Material.STONE, "Build materials", "Use space-separated blocks and optional weights"));
		for (MazePart part : MazePart.values()) {
			BlockPalette palette = settings.getPalette(part);
			String label = part.name().toLowerCase(Locale.ROOT);
			String materials = palette == null ? "Uses wall palette" : palette.getAllBlocks().stream()
					.map(entry -> entry.getValue() + "*" + entry.getKey()).collect(Collectors.joining(" "));
			button(menu, 10 + part.ordinal() * 2, Material.STONE, title(label) + " palette", p ->
					prompt(p, "Enter blocks separated by spaces, such as 3*stone cobblestone.", input -> {
						try {
							BlockPalette updated = BuildMazeCommand.parseBlockPalette(Arrays.asList(input.split("\\s+")));
							sessions.getSettings(p.getUniqueId()).setPalette(part, updated);
							p.sendMessage(ChatColor.GREEN + "Updated " + label + " palette.");
						} catch (TextException ex) {
							ex.sendTextTo(p);
						}
					}, this::openMaterials), materials, "Click to edit");
			if (part != MazePart.WALLS && palette != null) {
				button(menu, 19 + part.ordinal() * 2, Material.PAPER, "Use wall palette for " + label, p -> {
					sessions.getSettings(p.getUniqueId()).setPalette(part, null);
					openMaterials(p);
				});
			}
		}
		Material mask = settings.getLimitedViewMaskBlock();
		button(menu, 16, mask, "Limited-view mask block", p ->
				prompt(p, "Enter a solid, opaque block, such as deepslate.", input -> {
					Material material = MazeSettings.matchMaskBlock(input);
					if (!MazeSettings.isValidMaskBlock(material)) {
						p.sendMessage(ChatColor.RED + "Choose a solid, opaque block such as stone, bricks or deepslate.");
						return;
					}
					sessions.getSettings(p.getUniqueId()).setLimitedViewMaskBlock(material);
					p.sendMessage(ChatColor.GREEN + "The next build will use " + material.name().toLowerCase(Locale.ROOT) + " for the mask.");
				}, this::openMaterials), mask.name().toLowerCase(Locale.ROOT));
		button(menu, 31, Material.ARROW, "Back", this::openSettings);
		open(player, menu);
	}

	private static String settingName(MazeProperty property) {
		if (property == MazeProperty.E) {
			return "Elitism (E)";
		}
		if (property == MazeProperty.R) {
			return "River factor (R)";
		}
		return title(property.textName());
	}
	private static String settingHint(MazeProperty property) {
		switch (property) {
			case SOLUTIONS: return "Use two marked openings for multiple routes";
			case SEED: return "Random or replay a specific seed";
			case LIMITED_VIEW: return "Choose what nearby players can see";
			case RADIAL_CROSSING: return "Choose the walls along multi-ring crossings";
			case CROSSING_PRIORITY: return "Higher values favor links between rings";
			case CURLINESS: return "Higher theta values favor shorter sectors";
			case E: return "Lower values favor longer theta solutions";
			case R: return "Higher values favor fewer, longer dead ends";
			default: return "Click to edit";
		}
	}

	private void openSetting(Player player, MazeProperty property) {
		int value = sessions.getSettings(player.getUniqueId()).getValue(property);
		if (property == MazeProperty.LIMITED_VIEW || property == MazeProperty.RADIAL_CROSSING || property == MazeProperty.SEED) {
			openChoices(player, property, value);
			return;
		}
		int step = property == MazeProperty.ROOM_SIZE ? 2 : 1;
		ChestUi menu = new ChestUi(3, settingName(property));
		header(menu);
		menu.setItem(4, ItemUtil.nameItem(Material.PAPER, "Current value " + value, settingHint(property)));
		button(menu, 10, Material.REDSTONE, "-" + step * 5, p -> setAndRefresh(p, property, (long) value - step * 5));
		button(menu, 11, Material.REDSTONE, "-" + step, p -> setAndRefresh(p, property, (long) value - step));
		button(menu, 13, Material.PAPER, "Enter exact value", p -> promptForNumber(p, property, property.getMin()));
		button(menu, 15, Material.GLOWSTONE_DUST, "+" + step, p -> setAndRefresh(p, property, (long) value + step));
		button(menu, 16, Material.GLOWSTONE_DUST, "+" + step * 5, p -> setAndRefresh(p, property, (long) value + step * 5));
		button(menu, 20, MaterialUtil.match("CLOCK", "WATCH"), "Reset to " + property.getDefault(),
				p -> setAndRefresh(p, property, property.getDefault()));
		button(menu, 22, Material.ARROW, "Back", this::openSettings);
		open(player, menu);
	}

	private void openChoices(Player player, MazeProperty property, int value) {
		ChestUi menu = new ChestUi(3, settingName(property));
		header(menu);
		menu.setItem(4, ItemUtil.nameItem(Material.PAPER, property.valueLabel(value), settingHint(property)));
		if (property == MazeProperty.LIMITED_VIEW) {
			choice(menu, 10, Material.BARRIER, property, 0, value, "Show the full maze");
			choice(menu, 12, Material.MAP, property, 1, value, "Reveal the current chunk and one chunk around it");
			choice(menu, 14, Material.COMPASS, property, 2, value, "Reveal the current chunk and two chunks around it");
			choice(menu, 16, MaterialUtil.match("ENDER_EYE", "EYE_OF_ENDER"), property, 3, value, "Reveal sectors within two open connections and remember progress");
		} else if (property == MazeProperty.RADIAL_CROSSING) {
			choice(menu, 11, Material.BRICK, property, 0, value, "Keep both sides closed along a crossing");
			choice(menu, 15, MaterialUtil.match("OAK_DOOR", "WOOD_DOOR"), property, 1, value, "Allow a doorway into an adjacent sector");
		} else {
			choice(menu, 11, Material.COMPASS, property, 0, value, "Generate a fresh seed when the walls are built");
			button(menu, 15, Material.PAPER, "Use a specific seed", p -> promptForNumber(p, property, 1),
					"Enter a positive seed to repeat a layout");
			if (value > 0) {
				menu.toggleHighlight(15, true);
			}
		}
		button(menu, 22, Material.ARROW, "Back", this::openSettings);
		open(player, menu);
	}

	private void choice(ChestUi menu, int slot, Material icon, MazeProperty property, int option, int selected, String hint) {
		button(menu, slot, icon, property.valueLabel(option), p -> setAndRefresh(p, property, option), hint);
		if (option == selected) {
			menu.toggleHighlight(slot, true);
		}
	}

	private void promptForNumber(Player player, MazeProperty property, int minimum) {
		prompt(player, "Enter " + property.textName() + " (" + minimum + " to " + property.getMax() + ").", input -> {
			try {
				int entered = Integer.parseInt(input);
				if (entered < minimum || entered > property.getMax()) {
					throw new NumberFormatException();
				}
				setValue(player, property, entered);
			} catch (NumberFormatException ex) {
				player.sendMessage(ChatColor.RED + "Enter a whole number from " + minimum + " to " + property.getMax() + ".");
			}
		}, p -> openSetting(p, property));
	}
	private void setAndRefresh(Player player, MazeProperty property, long value) {
		int bounded = (int) Math.max(property.getMin(), Math.min(property.getMax(), value));
		setValue(player, property, bounded);
		openSetting(player, property);
	}

	private static void setValue(Player player, MazeProperty property, int value) {
		run(player, "setting " + property.commandName() + " " + value);
	}

	private void openTemplates(Player player, int requestedPage) {
		Map<String, MazeTemplate> entries;
		try {
			entries = templates.listTemplates();
		} catch (IOException ex) {
			templateError(player, ex);
			return;
		}
		List<String> names = new ArrayList<>(entries.keySet());
		int page = Math.max(0, Math.min(requestedPage, (names.size() - 1) / TEMPLATES_PER_PAGE));
		int first = page * TEMPLATES_PER_PAGE;
		ChestUi menu = new ChestUi(6, "Maze Templates");
		for (int index = first; index < Math.min(names.size(), first + TEMPLATES_PER_PAGE); index++) {
			String name = names.get(index);
			menu.setItem(index - first, ItemUtil.nameItem(Material.BOOK, name, templateLore(entries.get(name))), p -> openTemplate(p, name, page));
		}
		if (names.isEmpty()) {
			menu.setItem(22, ItemUtil.nameItem(Material.PAPER, "No saved templates", "Save your current settings and selection below"));
		}
		if (page > 0) {
			button(menu, 45, Material.ARROW, "Previous page", p -> openTemplates(p, page - 1));
		}
		button(menu, 48, MaterialUtil.match("WRITABLE_BOOK", "BOOK_AND_QUILL"), "Save new template", p ->
				prompt(p, "Enter a template name (letters, digits, hyphens and underscores, up to 32 characters).", input -> {
					String name = MazeTemplateStore.normalizeName(input);
					if (name == null) {
						Message.ERROR_TEMPLATE_NAME.sendTo(p);
					} else {
						run(p, "template create " + name);
					}
				}, online -> openTemplates(online, page)), "Save current settings, palettes and selection");
		button(menu, 50, Material.ARROW, "Back", this::openMenu);
		if (first + TEMPLATES_PER_PAGE < names.size()) {
			button(menu, 53, Material.ARROW, "Next page", p -> openTemplates(p, page + 1));
		}
		open(player, menu);
	}

	private void openTemplate(Player player, String name, int page) {
		MazeTemplate template;
		try {
			template = templates.get(name);
		} catch (IOException ex) {
			templateError(player, ex);
			return;
		}
		if (template == null) {
			Message.ERROR_TEMPLATE_MISSING.sendTo(player, new Placeholder("name", name));
			openTemplates(player, page);
			return;
		}

		MazeBackup backup = sessions.findTemplateBuild(name);
		if (backup == null && template.getSelection() != null) {
			World world = Bukkit.getWorld(template.getSelection().getWorldId());
			if (world != null) {
				backup = sessions.findSharedBuildAt(template.getSelection().restore(player.getUniqueId(), world));
			}
		}
		ChestUi menu = new ChestUi(4, "Saved Template");
		header(menu);
		menu.setItem(4, ItemUtil.nameItem(Material.BOOK, name, templateLore(template)));
		button(menu, 10, Material.EMERALD, backup == null ? "Load template" : "Load built maze", p -> {
			run(p, "template load " + name);
			openMenu(p);
		});
		button(menu, 12, Material.PAPER, "Saved settings", p -> openTemplateSettings(p, name, page, template));
		if (backup == null && template.getSelection() != null) {
			button(menu, 14, Material.BRICK, "Build walls here", p -> closeAndRun(p, "template build " + name));
			button(menu, 16, Material.STONE, "Build walls, floor and roof", p -> closeAndRun(p, "template build " + name + " all"));
		} else if (backup != null) {
			button(menu, 14, Material.PAPER, "Build seed " + backup.getResolvedSeed(),
					p -> closeAndRun(p, "template seed " + name));
			if (!backup.hasBlocks(MazePart.FLOOR) || !backup.hasBlocks(MazePart.ROOF)) {
				button(menu, 22, Material.STONE, "Build missing floor or roof", p -> closeAndRun(p, "template build " + name + " all"));
			}
			button(menu, 16, Material.TNT, "Restore built maze area", p ->
					confirm(p, "Restore the maze area?", "template unbuild " + name, back -> openTemplate(back, name, page)),
					"Restore the original blocks");
		}
		button(menu, 20, MaterialUtil.match("WRITABLE_BOOK", "BOOK_AND_QUILL"), "Overwrite template", p ->
				confirm(p, "Overwrite " + name + "?", "template update " + name, back -> openTemplate(back, name, page)),
				"Use your current settings, palettes and selection");
		button(menu, 24, Material.TNT, "Delete template", p ->
				confirm(p, "Delete " + name + "?", "template delete " + name, back -> openTemplates(back, page)));
		button(menu, 31, Material.ARROW, "Back", p -> openTemplates(p, page));
		open(player, menu);
	}
	private static List<String> templateLore(MazeTemplate template) {
		List<String> details = new ArrayList<>();
		details.add("Type " + template.getType().commandName());
		if (template.getSelection() == null) {
			details.add("Settings only");
		} else {
			details.addAll(template.getSelection().coordinateLore());
		}
		return details;
	}


	private void openTemplateSettings(Player player, String name, int page, MazeTemplate template) {
		ChestUi menu = new ChestUi(4, "Saved Maze Settings");
		header(menu);
		menu.setItem(4, ItemUtil.nameItem(Material.BOOK, name, templateLore(template)));
		for (MazeProperty property : MazeProperty.values()) {
			menu.setItem(9 + property.ordinal(), ItemUtil.nameItem(Material.PAPER, settingName(property),
					property.valueLabel(template.getValue(property))));
		}
		for (MazePart part : MazePart.values()) {
			String palette = template.describePalette(part);
			menu.setItem(24 + part.ordinal(), ItemUtil.nameItem(Material.STONE, part.name().toLowerCase(Locale.ROOT),
					palette == null ? "Uses wall palette" : palette));
		}
		menu.setItem(27, ItemUtil.nameItem(template.getLimitedViewMaskBlock(), "Limited-view mask block",
				template.getLimitedViewMaskBlock().name().toLowerCase(Locale.ROOT)));
		button(menu, 31, Material.ARROW, "Back", p -> openTemplate(p, name, page));
		open(player, menu);
	}

	private void confirm(Player player, String label, String action, Consumer<Player> back) {
		ChestUi menu = new ChestUi(1, "Confirm Maze Action");
		button(menu, 3, Material.TNT, label, p -> {
			run(p, action);
			if (action.startsWith("unbuild") || action.startsWith("template unbuild")) {
				p.closeInventory();
			} else {
				back.accept(p);
			}
		});
		button(menu, 5, Material.ARROW, "Cancel", back);
		open(player, menu);
	}

	private void prompt(Player player, String message, Consumer<String> submit, Consumer<Player> back) {
		player.closeInventory();
		new ConversationFactory(plugin)
				.withLocalEcho(false)
				.withTimeout(60)
				.withFirstPrompt(new StringPrompt() {
					@Override
					public String getPromptText(ConversationContext context) {
						return message + " Type cancel to go back.";
					}

					@Override
					public Prompt acceptInput(ConversationContext context, String value) {
						plugin.getServer().getScheduler().runTask(plugin, () -> {
							if (canUse(player)) {
								String input = value.trim();
								if (!input.equalsIgnoreCase("cancel")) {
									submit.accept(input);
								}
								back.accept(player);
							}
						});
						return END_OF_CONVERSATION;
					}
				}).buildConversation(player).begin();
	}

	private void templateError(Player player, IOException ex) {
		plugin.getLogger().log(Level.WARNING, "Unable to open maze templates for " + player.getUniqueId(), ex);
		Message.ERROR_TEMPLATE_IO.sendTo(player);
	}

	private void open(Player player, ChestUi menu) {
		openMenus.put(player.getUniqueId(), menu);
		if (player.openInventory(menu.getInventory()) == null) {
			handleClose(player, menu.getInventory());
		}
	}

	private static boolean canUse(Player player) {
		return player.isOnline() && player.hasPermission(Constants.BUILD_PERM);
	}

	private static void button(ChestUi menu, int slot, Material material, String name, Consumer<Player> action, String... lore) {
		menu.setItem(slot, ItemUtil.nameItem(material, name, lore), action);
	}

	private static void command(ChestUi menu, int slot, Material material, Text description, String action) {
		List<String> lines = description.getParagraphs();
		menu.setItem(slot, ItemUtil.nameItem(material, lines.get(0), lines.subList(1, lines.size())),
				p -> closeAndRun(p, action));
	}

	private static void closeAndRun(Player player, String command) {
		player.closeInventory();
		run(player, command);
	}

	private static void run(Player player, String command) {
		player.performCommand("tangledmaze " + command);
	}
}
