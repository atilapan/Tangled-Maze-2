package me.gorgeousone.tangledmaze.ui;

import me.gorgeousone.tangledmaze.SessionHandler;
import me.gorgeousone.tangledmaze.command.BuildMazeCommand;
import me.gorgeousone.tangledmaze.data.Constants;
import me.gorgeousone.tangledmaze.data.Message;
import me.gorgeousone.tangledmaze.generation.building.BlockPalette;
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
import org.bukkit.ChatColor;
import org.bukkit.Material;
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
		ChestUi menu = new ChestUi(3, Constants.UI_TITLE);
		command(menu, 0, Material.PAPER, Message.TOOL_RECT, "tool rectangle");
		command(menu, 1, Material.MAGMA_CREAM, Message.TOOL_CIRC, "tool circle");
		command(menu, 2, Material.PRISMARINE_SHARD, Message.TOOL_TRI, "tool triangle");
		command(menu, 4, MaterialUtil.match("DARK_OAK_DOOR_ITEM", "DARK_OAK_DOOR"), Message.TOOL_EXIT, "tool exit");
		command(menu, 5, MaterialUtil.match("BRUSH", "FEATHER"), Message.TOOL_BRUSH, "tool brush");
		command(menu, 8, Material.ENDER_PEARL, Message.COMMAND_TELEPORT, "tp");

		button(menu, 12, Material.COMPASS, "Maze settings", this::openSettings);
		button(menu, 14, Material.BOOK, "Maze templates", p -> openTemplates(p, 0));
		button(menu, 17, Material.GLASS, "Build hollow walls", p -> closeAndRun(p, "build -hollow"));
		command(menu, 18, Material.REDSTONE_BLOCK, Message.COMMAND_START, "start");
		button(menu, 19, MaterialUtil.match("GOLDEN_PICKAXE", "GOLD_PICKAXE"), "Build walls", p -> closeAndRun(p, "build"));
		command(menu, 20, Material.TNT, Message.COMMAND_UNBUILD, "unbuild");
		button(menu, 21, Material.EMERALD_BLOCK, "Show solution", p -> closeAndRun(p, "solve"));
		button(menu, 22, Material.COAL, "Hide solution", p -> {
			p.closeInventory();
			renders.hideSolution(p.getUniqueId());
		});
		button(menu, 23, Material.BRICK, "Build floor", p -> closeAndRun(p, "build -floor"));
		button(menu, 24, Material.STONE, "Build roof", p -> closeAndRun(p, "build -roof"));
		command(menu, 25, Material.IRON_PICKAXE, Message.COMMAND_ADD, "add");
		command(menu, 26, Material.SHEARS, Message.COMMAND_CUT, "cut");
		menu.toggleHighlight(tools.createClipTypeIfAbsent(owner).ordinal(), true);
		menu.toggleHighlight(tools.createToolIfAbsent(owner).ordinal() + 4, true);
		open(player, menu);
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
		ChestUi menu = new ChestUi(4, "Maze Settings");
		for (MazeType type : MazeType.values()) {
			int slot = type.ordinal();
			button(menu, slot, Material.MAP, type.commandName(), p -> {
				run(p, "type " + type.commandName());
				openSettings(p);
			});
			if (type == current) {
				menu.toggleHighlight(slot, true);
			}
		}
		for (MazeProperty property : MazeProperty.values()) {
			button(menu, 9 + property.ordinal(), Material.PAPER, property.textName(), p -> openSetting(p, property),
					"Current: " + settings.getValue(property), settingHint(property));
		}
		for (MazePart part : MazePart.values()) {
			BlockPalette palette = settings.getPalette(part);
			String label = part.name().toLowerCase(Locale.ROOT);
			String materials = palette == null ? "Uses wall palette" : palette.getAllBlocks().stream()
					.map(entry -> entry.getValue() + "*" + entry.getKey()).collect(Collectors.joining(" "));
			button(menu, 22 + part.ordinal(), Material.STONE, label + " palette", p ->
					prompt(p, "Enter blocks separated by spaces. Example: 3*stone cobblestone", input -> {
						try {
							BlockPalette updated = BuildMazeCommand.parseBlockPalette(Arrays.asList(input.split("\\s+")));
							sessions.getSettings(p.getUniqueId()).setPalette(part, updated);
							p.sendMessage(ChatColor.GREEN + "Updated " + label + " palette.");
						} catch (TextException ex) {
							ex.sendTextTo(p);
						}
					}, this::openSettings), materials, "Click to edit");
		}
		Material mask = settings.getLimitedViewMaskBlock();
		button(menu, 25, Material.STONE, "Limited view mask block", p ->
				prompt(p, "Enter a solid, opaque block name. Example: deepslate", input -> {
					Material material = MazeSettings.matchMaskBlock(input);
					if (!MazeSettings.isValidMaskBlock(material)) {
						p.sendMessage(ChatColor.RED + "Enter a solid, opaque block such as stone, bricks or deepslate.");
						return;
					}
					sessions.getSettings(p.getUniqueId()).setLimitedViewMaskBlock(material);
					p.sendMessage(ChatColor.GREEN + "Limited view will use " + material.name().toLowerCase(Locale.ROOT) + " on the next build.");
				}, this::openSettings), "Current: " + mask.name().toLowerCase(Locale.ROOT), "Applies when you build the maze");
		button(menu, 31, Material.ARROW, "Back", this::openMenu);
		open(player, menu);
	}

	private static String settingHint(MazeProperty property) {
		if (property == MazeProperty.SEED) {
			return "0 means random";
		}
		if (property == MazeProperty.LIMITED_VIEW) {
			return "0 off, 1 or 2 chunks, 3 discovery";
		}
		return "Click to edit";
	}

	private void openSetting(Player player, MazeProperty property) {
		int value = sessions.getSettings(player.getUniqueId()).getValue(property);
		int step = property == MazeProperty.ROOM_SIZE ? 2 : 1;
		ChestUi menu = new ChestUi(1, "Edit Maze Setting");
		button(menu, 0, Material.ARROW, "Back", this::openSettings);
		button(menu, 1, Material.REDSTONE, "−" + step * 5, p -> setAndRefresh(p, property, (long) value - step * 5));
		button(menu, 2, Material.REDSTONE, "−" + step, p -> setAndRefresh(p, property, (long) value - step));
		button(menu, 4, Material.PAPER, property.textName() + "  " + value, p ->
				prompt(p, "Enter " + property.textName() + " (" + property.getMin() + " to " + property.getMax() + ").", input -> {
					try {
						int entered = Integer.parseInt(input);
						if (entered < property.getMin() || entered > property.getMax()) {
							throw new NumberFormatException();
						}
						setValue(p, property, entered);
					} catch (NumberFormatException ex) {
						p.sendMessage(ChatColor.RED + "Enter a whole number from " + property.getMin() + " to " + property.getMax() + ".");
					}
				}, online -> openSetting(online, property)), property == MazeProperty.LIMITED_VIEW ? settingHint(property) : "Click to enter an exact value");
		button(menu, 6, Material.GLOWSTONE_DUST, "+" + step, p -> setAndRefresh(p, property, (long) value + step));
		button(menu, 7, Material.GLOWSTONE_DUST, "+" + step * 5, p -> setAndRefresh(p, property, (long) value + step * 5));
		button(menu, 8, MaterialUtil.match("CLOCK", "WATCH"), "Reset to " + property.getDefault(), p -> setAndRefresh(p, property, property.getDefault()));
		open(player, menu);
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
		List<String> names;
		try {
			names = new ArrayList<>(templates.list(player.getUniqueId()));
		} catch (IOException ex) {
			templateError(player, ex);
			return;
		}
		int page = Math.max(0, Math.min(requestedPage, (names.size() - 1) / TEMPLATES_PER_PAGE));
		int first = page * TEMPLATES_PER_PAGE;
		ChestUi menu = new ChestUi(6, "Maze Templates");
		for (int index = first; index < Math.min(names.size(), first + TEMPLATES_PER_PAGE); index++) {
			String name = names.get(index);
			button(menu, index - first, Material.BOOK, name, p -> openTemplate(p, name, page), "View, load, overwrite or delete");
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
			template = templates.get(player.getUniqueId(), name);
		} catch (IOException ex) {
			templateError(player, ex);
			return;
		}
		if (template == null) {
			Message.ERROR_TEMPLATE_MISSING.sendTo(player, new Placeholder("name", name));
			openTemplates(player, page);
			return;
		}

		ChestUi menu = new ChestUi(3, "Maze Template");
		List<String> details = new ArrayList<>();
		details.add("Type: " + template.getType().commandName());
		details.add(template.getSelection() == null ? "Settings only" : "Selection in " + template.getSelection().getWorldName());
		menu.setItem(4, ItemUtil.nameItem(Material.BOOK, name, details));
		button(menu, 10, Material.EMERALD, "Load template", p -> {
			run(p, "template load " + name);
			openMenu(p);
		});
		button(menu, 12, Material.PAPER, "View settings", p -> openTemplateSettings(p, name, page, template));
		button(menu, 14, MaterialUtil.match("WRITABLE_BOOK", "BOOK_AND_QUILL"), "Overwrite template", p ->
				confirm(p, "Overwrite " + name + "?", "template update " + name, back -> openTemplate(back, name, page)),
				"Save current settings, palettes and selection");
		button(menu, 16, Material.TNT, "Delete template", p ->
				confirm(p, "Delete " + name + "?", "template delete " + name, back -> openTemplates(back, page)));
		button(menu, 22, Material.ARROW, "Back", p -> openTemplates(p, page));
		open(player, menu);
	}

	private void openTemplateSettings(Player player, String name, int page, MazeTemplate template) {
		ChestUi menu = new ChestUi(3, "Saved Maze Settings");
		for (MazeProperty property : MazeProperty.values()) {
			menu.setItem(property.ordinal(), ItemUtil.nameItem(Material.PAPER, property.textName(),
					property == MazeProperty.SEED ? "Random on each build" : String.valueOf(template.getValue(property))));
		}
		for (MazePart part : MazePart.values()) {
			String palette = template.describePalette(part);
			menu.setItem(13 + part.ordinal(), ItemUtil.nameItem(Material.STONE, part.name().toLowerCase(Locale.ROOT),
					palette == null ? "Uses wall palette" : palette));
		}
		menu.setItem(16, ItemUtil.nameItem(Material.STONE, "Limited view mask block",
				template.getLimitedViewMaskBlock().name().toLowerCase(Locale.ROOT)));
		button(menu, 22, Material.ARROW, "Back", p -> openTemplate(p, name, page));
		open(player, menu);
	}

	private void confirm(Player player, String label, String action, Consumer<Player> back) {
		ChestUi menu = new ChestUi(1, "Confirm Template Change");
		button(menu, 3, Material.TNT, label, p -> {
			run(p, action);
			back.accept(p);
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
