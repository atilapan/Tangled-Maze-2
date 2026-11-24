package me.gorgeousone.tangledmaze.maze;

import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.util.Vec2;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** The saved footprint and ordered openings of a template, independent of the generated maze. */
public final class MazeTemplateSelection {
	private final UUID worldId;
	private final String worldName;
	private final Map<Vec2, Integer> columns = new LinkedHashMap<>();
	private final Set<Vec2> border = new LinkedHashSet<>();
	private final List<Vec2> exits = new ArrayList<>();

	private MazeTemplateSelection(UUID worldId, String worldName) {
		this.worldId = worldId;
		this.worldName = worldName;
	}

	static MazeTemplateSelection capture(Clip clip) {
		if (clip == null || clip.getFill().isEmpty()) {
			return null;
		}
		World world = clip.getWorld();
		return capture(clip, world.getUID(), world.getName());
	}

	static MazeTemplateSelection capture(Clip clip, UUID worldId, String worldName) {
		MazeTemplateSelection selection = new MazeTemplateSelection(worldId, worldName);
		clip.getFill().forEach((point, height) -> selection.columns.put(point.clone(), height));
		clip.getBorder().forEach(point -> selection.border.add(point.clone()));
		clip.getExits().forEach(point -> selection.exits.add(point.clone()));
		return selection;
	}

	public UUID getWorldId() {
		return worldId;
	}

	public String getWorldName() {
		return worldName;
	}

	public List<String> coordinateLore() {
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (Map.Entry<Vec2, Integer> column : columns.entrySet()) {
			Vec2 point = column.getKey();
			minX = Math.min(minX, point.getX());
			minY = Math.min(minY, column.getValue());
			minZ = Math.min(minZ, point.getZ());
			maxX = Math.max(maxX, point.getX());
			maxY = Math.max(maxY, column.getValue());
			maxZ = Math.max(maxZ, point.getZ());
		}
		List<String> lore = new ArrayList<>();
		lore.add("World " + worldName);
		lore.add("X " + minX + " to " + maxX);
		lore.add("Y " + minY + " to " + maxY);
		lore.add("Z " + minZ + " to " + maxZ);
		return lore;
	}


	public Clip restore(UUID owner, World world) {
		if (!worldId.equals(world.getUID())) {
			throw new IllegalArgumentException("World does not match the saved maze selection.");
		}
		Clip clip = new Clip(owner, world);
		copyInto(clip);
		return clip;
	}

	void copyInto(Clip clip) {
		columns.forEach((point, height) -> clip.add(point.getX(), point.getZ(), height));
		border.forEach(point -> clip.addBorder(point.clone()));
		exits.forEach(point -> clip.getExits().add(point.clone()));
	}

	void writeTo(ConfigurationSection section) throws IOException {
		section.set("world", worldId.toString());
		section.set("world-name", worldName);
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream data = new DataOutputStream(new GZIPOutputStream(bytes))) {
			data.writeByte(1);
			data.writeInt(columns.size());
			for (Map.Entry<Vec2, Integer> column : columns.entrySet()) {
				writePoint(data, column.getKey());
				data.writeInt(column.getValue());
				data.writeBoolean(border.contains(column.getKey()));
			}
			data.writeInt(exits.size());
			for (Vec2 exit : exits) {
				writePoint(data, exit);
			}
		}
		section.set("footprint", Base64.getEncoder().encodeToString(bytes.toByteArray()));
	}

	static MazeTemplateSelection readFrom(ConfigurationSection section) throws IOException {
		String world = section.getString("world");
		String name = section.getString("world-name");
		String footprint = section.getString("footprint");
		if (world == null || name == null || footprint == null) {
			throw new IllegalArgumentException("Missing saved maze selection data.");
		}
		MazeTemplateSelection selection = new MazeTemplateSelection(UUID.fromString(world), name);
		byte[] bytes = Base64.getDecoder().decode(footprint);
		try (DataInputStream data = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes)))) {
			if (data.readUnsignedByte() != 1) {
				throw new IllegalArgumentException("Unsupported maze selection version.");
			}
			int columnCount = data.readInt();
			if (columnCount <= 0) {
				throw new IllegalArgumentException("Empty maze selection.");
			}
			for (int i = 0; i < columnCount; i++) {
				Vec2 point = readPoint(data);
				if (selection.columns.put(point, data.readInt()) != null) {
					throw new IllegalArgumentException("Duplicate maze selection column.");
				}
				if (data.readBoolean()) {
					selection.border.add(point);
				}
			}
			int exitCount = data.readInt();
			if (exitCount < 0 || exitCount > selection.border.size()) {
				throw new IllegalArgumentException("Invalid maze selection exit count.");
			}
			Set<Vec2> unique = new LinkedHashSet<>();
			for (int i = 0; i < exitCount; i++) {
				Vec2 exit = readPoint(data);
				if (!selection.border.contains(exit) || !unique.add(exit)) {
					throw new IllegalArgumentException("Invalid maze selection exit.");
				}
				selection.exits.add(exit);
			}
			if (data.read() != -1) {
				throw new IllegalArgumentException("Unexpected data after maze selection.");
			}
		}
		return selection;
	}

	private static void writePoint(DataOutputStream data, Vec2 point) throws IOException {
		data.writeInt(point.getX());
		data.writeInt(point.getZ());
	}

	private static Vec2 readPoint(DataInputStream data) throws IOException {
		return new Vec2(data.readInt(), data.readInt());
	}
}