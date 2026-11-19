package me.gorgeousone.tangledmaze.maze;

import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.generation.building.BlockPalette;
import me.gorgeousone.tangledmaze.util.blocktype.BlockType;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** A snapshot of generation settings and weighted material palettes. */
public final class MazeTemplate {
	private static final String MASK_BLOCK = "limited-view-mask-block";
	private final MazeType type;
	private final MazeSettings settings;
	private final MazeTemplateSelection selection;

	MazeTemplate(MazeType type, MazeSettings settings, MazeTemplateSelection selection) {
		this.type = type;
		this.settings = settings;
		this.selection = selection;
	}

	public static MazeTemplate capture(MazeType type, MazeSettings settings) {
		return capture(type, settings, null);
	}

	public static MazeTemplate capture(MazeType type, MazeSettings settings, Clip clip) {
		return new MazeTemplate(type, copy(settings), MazeTemplateSelection.capture(clip));
	}

	public MazeTemplateSelection getSelection() {
		return selection;
	}

	public MazeType getType() {
		return type;
	}

	public int getValue(MazeProperty property) {
		return settings.getValue(property);
	}

	public Material getLimitedViewMaskBlock() {
		return settings.getLimitedViewMaskBlock();
	}


	public String describePalette(MazePart part) {
		BlockPalette palette = settings.getPalette(part);
		return palette == null ? null : palette.getAllBlocks().stream()
				.map(entry -> entry.getValue() + "*" + entry.getKey())
				.collect(Collectors.joining(", "));
	}

	public MazeSettings createSettings() {
		return copy(settings);
	}

	private static MazeSettings copy(MazeSettings source) {
		MazeSettings copied = new MazeSettings();
		copied.setLimitedViewMaskBlock(source.getLimitedViewMaskBlock());
		for (MazeProperty property : MazeProperty.values()) {
			copied.setValue(property, property == MazeProperty.SEED ? 0 : source.getValue(property));
		}
		for (MazePart part : MazePart.values()) {
			BlockPalette palette = source.getPalette(part);
			if (palette != null && palette.size() > 0) {
				BlockPalette blocks = new BlockPalette();
				palette.getAllBlocks().forEach(entry -> blocks.addBlock(entry.getKey().clone(), entry.getValue()));
				copied.setPalette(part, blocks);
			}
		}
		return copied;
	}

	void writeTo(ConfigurationSection section) throws IOException {
		if (selection != null) {
			selection.writeTo(section.createSection("selection"));
		}
		section.set("type", type.commandName());
		ConfigurationSection values = section.createSection("settings");
		values.set(MASK_BLOCK, getLimitedViewMaskBlock().name());
		for (MazeProperty property : MazeProperty.values()) {
			values.set(property.commandName(), getValue(property));
		}
		ConfigurationSection palettes = section.createSection("palettes");
		for (MazePart part : MazePart.values()) {
			BlockPalette palette = settings.getPalette(part);
			if (palette == null) {
				continue;
			}
			List<Map<String, Object>> entries = new ArrayList<>();
			for (Map.Entry<BlockType, Integer> material : palette.getAllBlocks()) {
				Map<String, Object> entry = new LinkedHashMap<>();
				entry.put("block", material.getKey().toString());
				entry.put("weight", material.getValue());
				entry.put("random-orientation", material.getKey().hasRandomOrientation());
				entries.add(entry);
			}
			palettes.set(partKey(part), entries);
		}
	}

	static MazeTemplate readFrom(ConfigurationSection section) throws IOException {
		MazeType type = MazeType.match(section.getString("type"));
		ConfigurationSection values = section.getConfigurationSection("settings");
		ConfigurationSection palettes = section.getConfigurationSection("palettes");
		if (type == null || values == null || palettes == null) {
			throw new IllegalArgumentException("Missing maze template type, settings, or palettes.");
		}
		MazeSettings settings = new MazeSettings();
		if (values.contains(MASK_BLOCK)) {
			Material material = MazeSettings.matchMaskBlock(values.getString(MASK_BLOCK));
			if (material == null) {
				throw new IllegalArgumentException("Invalid limited-view mask block in maze template.");
			}
			settings.setLimitedViewMaskBlock(material);
		}
		for (MazeProperty property : MazeProperty.values()) {
			String key = property.commandName();
			if (property != MazeProperty.SEED && values.contains(key)) {
				settings.setValue(property, integer(values.get(key), property.getMin(), property.getMax()));
			}
		}
		for (MazePart part : MazePart.values()) {
			String key = partKey(part);
			if (palettes.contains(key)) {
				settings.setPalette(part, readPalette(palettes.getList(key)));
			}
		}
		ConfigurationSection footprint = section.getConfigurationSection("selection");
		if (section.contains("selection") && footprint == null) {
			throw new IllegalArgumentException("Invalid maze template selection section.");
		}
		return new MazeTemplate(type, settings, footprint == null ? null : MazeTemplateSelection.readFrom(footprint));
	}

	private static BlockPalette readPalette(List<?> entries) {
		if (entries == null || entries.isEmpty()) {
			throw new IllegalArgumentException("Empty or invalid maze template palette.");
		}
		BlockPalette palette = new BlockPalette();
		for (Object entry : entries) {
			if (!(entry instanceof Map)) {
				throw new IllegalArgumentException("Invalid maze template palette entry.");
			}
			Map<?, ?> raw = (Map<?, ?>) entry;
			Object block = raw.get("block");
			Object orientation = raw.get("random-orientation");
			if (!(block instanceof String) || !(orientation instanceof Boolean)) {
				throw new IllegalArgumentException("Invalid maze template block data.");
			}
			int weight = integer(raw.get("weight"), 1, Integer.MAX_VALUE - palette.size());
			palette.addBlock(BlockType.get((String) block, (Boolean) orientation), weight);
		}
		return palette;
	}

	private static int integer(Object raw, int min, int max) {
		if (!(raw instanceof Integer) || (Integer) raw < min || (Integer) raw > max) {
			throw new IllegalArgumentException("Invalid integer in maze template.");
		}
		return (Integer) raw;
	}

	private static String partKey(MazePart part) {
		return part.name().toLowerCase(Locale.ROOT);
	}
}