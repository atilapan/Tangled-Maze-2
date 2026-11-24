package me.gorgeousone.tangledmaze.maze;

import me.gorgeousone.tangledmaze.generation.building.BlockPalette;
import org.bukkit.Material;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Objects;

/**
 * A class to store build settings of a maze, like the dimensions of the maze parts and the block palettes for each maze part.
 */
public class MazeSettings {
	public static final Material DEFAULT_MASK_BLOCK = Material.STONE;
	
	private final HashMap<MazeProperty, Integer> properties;
	private final HashMap<MazePart, BlockPalette> blockPalettes;
	private Material limitedViewMaskBlock = DEFAULT_MASK_BLOCK;
	
	public MazeSettings() {
		properties = new HashMap<>();
		Arrays.stream(MazeProperty.values()).forEach(property -> properties.put(property, property.getDefault()));
		blockPalettes = new HashMap<>();
		blockPalettes.put(MazePart.WALLS, BlockPalette.getDefault());
	}
	
	public MazeSettings copy() {
		MazeSettings copied = new MazeSettings();
		copied.properties.putAll(properties);
		copied.limitedViewMaskBlock = limitedViewMaskBlock;
		for (MazePart part : blockPalettes.keySet()) {
			BlockPalette blocks = new BlockPalette();
			blockPalettes.get(part).getAllBlocks().forEach(entry -> blocks.addBlock(entry.getKey().clone(), entry.getValue()));
			copied.setPalette(part, blocks);
		}
		return copied;
	}


	public int getValue(MazeProperty property) {
		return properties.get(property);
	}
	
	public int setValue(MazeProperty property, int newValue) {
		newValue = Math.max(property.getMin(), Math.min(property.getMax(), newValue));

		//TODO replace with maze property increment value? :D
		if (property == MazeProperty.ROOM_SIZE) {
			newValue = newValue % 2 == 0 ? newValue + 1 : newValue;
		}
		properties.put(property, newValue);
		return newValue;
	}
	
	public Material getLimitedViewMaskBlock() {
		return limitedViewMaskBlock;
	}

	public void setLimitedViewMaskBlock(Material material) {
		limitedViewMaskBlock = Objects.requireNonNull(material);
	}

	public static Material matchMaskBlock(String input) {
		if (input == null) {
			return null;
		}
		String name = input.trim().toUpperCase(Locale.ROOT);
		if (name.startsWith("MINECRAFT:")) {
			name = name.substring("MINECRAFT:".length());
		}
		return name.startsWith("LEGACY_") ? null : Material.getMaterial(name);
	}

	public static boolean isValidMaskBlock(Material material) {
		return material != null && material.isBlock() && material.isSolid() && material.isOccluding();
	}


	public void setPalette(MazePart mazePart, BlockPalette palette) {
		if (palette == null && mazePart != MazePart.WALLS) {
			blockPalettes.remove(mazePart);
		} else {
			blockPalettes.put(mazePart, Objects.requireNonNull(palette));
		}
	}
	
	public BlockPalette getPalette(MazePart mazePart) {
		return blockPalettes.get(mazePart);
	}
	
	public void computePaletteIfAbsent(MazePart mazePart) {
		if (!blockPalettes.containsKey(mazePart)) {
			blockPalettes.put(mazePart, blockPalettes.get(MazePart.WALLS));
		}
	}
}
