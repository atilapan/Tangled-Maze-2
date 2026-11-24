package me.gorgeousone.tangledmaze.maze;

import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.util.BlockVec;
import me.gorgeousone.tangledmaze.util.blocktype.BlockLocType;
import me.gorgeousone.tangledmaze.util.blocktype.BlockType;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Stores the original blocks before the build task is allowed to write anything. */
public final class MazeBackupStore {
	private final Path directory;
	private final Logger logger;

	public MazeBackupStore(Path directory, Logger logger) {
		this.directory = directory;
		this.logger = logger;
	}

	public void save(MazeBackup backup) throws IOException {
		save(backup, null);
	}

	public void save(MazeBackup backup, MazePart omit) throws IOException {
		save(backup, omit, MazeTemplateSelection.capture(backup.getMaze()));
	}

	void save(MazeBackup backup, MazePart omit, MazeTemplateSelection selection) throws IOException {
		if (backup.getBuiltParts().stream().noneMatch(part -> part != omit)) {
			delete(backup);
			return;
		}
		YamlConfiguration data = new YamlConfiguration();
		Clip maze = backup.getMaze();
		data.set("owner", maze.getOwnerId().toString());
		data.set("template-name", backup.getTemplateName());
		data.set("seed", backup.getSettings().getValue(MazeProperty.SEED));
		data.set("requested-seed", backup.getRequestedSeed());
		data.set("prefer-separated-solutions", backup.prefersSeparatedSolutions());
		MazeSettings templateSettings = backup.createSessionSettings();
		templateSettings.setValue(MazeProperty.SEED, 0);
		new MazeTemplate(maze.getMazeType(), templateSettings, selection).writeTo(data.createSection("maze"));
		ConfigurationSection parts = data.createSection("parts");
		for (MazePart part : backup.getBuiltParts()) {
			if (part != omit) {
				parts.set(part.name(), encode(backup.getBlocks(part)));
			}
		}

		List<Map<String, Object>> loot = new ArrayList<>();
		backup.getLootLocations().forEach((name, pos) -> {
			Map<String, Object> chest = new LinkedHashMap<>();
			chest.put("name", name);
			chest.put("x", pos.getX());
			chest.put("y", pos.getY());
			chest.put("z", pos.getZ());
			loot.add(chest);
		});
		data.set("loot", loot);

		Files.createDirectories(directory);
		Path temp = Files.createTempFile(directory, "backup-", ".tmp");
		try {
			data.save(temp.toFile());
			Path target = file(backup.getId());
			try {
				Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException ex) {
				Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temp);
		}
	}

	public void delete(MazeBackup backup) throws IOException {
		Files.deleteIfExists(file(backup.getId()));
	}

	public List<MazeBackup> load(World world) throws IOException {
		return load(world.getUID(), world);
	}

	List<MazeBackup> load(UUID worldId, World world) throws IOException {
		List<MazeBackup> backups = new ArrayList<>();
		if (!Files.isDirectory(directory)) {
			return backups;
		}
		List<Path> files = new ArrayList<>();
		try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory, "*.yml")) {
			stream.forEach(files::add);
		}
		files.sort(Comparator.comparingLong((Path path) -> path.toFile().lastModified()).thenComparing(Path::getFileName));
		for (Path path : files) {
			try {
				MazeBackup backup = read(path, worldId, world);
				if (backup != null) {
					backups.add(backup);
				}
			} catch (IOException | InvalidConfigurationException | IllegalArgumentException ex) {
				logger.log(Level.WARNING, "Could not read built maze backup " + path, ex);
			}
		}
		return backups;
	}

	private Path file(UUID id) {
		return directory.resolve(id + ".yml");
	}

	private MazeBackup read(Path path, UUID worldId, World world) throws IOException, InvalidConfigurationException {
		YamlConfiguration data = new YamlConfiguration();
		data.load(path.toFile());
		if (!worldId.toString().equals(data.getString("maze.selection.world"))) {
			return null;
		}
		String name = path.getFileName().toString();
		UUID id = UUID.fromString(name.substring(0, name.length() - 4));
		UUID owner = UUID.fromString(data.getString("owner", ""));
		ConfigurationSection mazeData = data.getConfigurationSection("maze");
		ConfigurationSection parts = data.getConfigurationSection("parts");
		int seed = data.getInt("seed");
		if (mazeData == null || parts == null || parts.getKeys(false).isEmpty() || seed <= 0) {
			throw new IOException("Missing built maze settings or block states.");
		}
		MazeTemplate template = MazeTemplate.readFrom(mazeData);
		Clip maze = new Clip(owner, world);
		template.getSelection().copyInto(maze);
		maze.setMazeType(template.getType());
		MazeSettings settings = template.createSettings();
		settings.setValue(MazeProperty.SEED, seed);
		MazeBackup backup = new MazeBackup(id, maze, settings, data.getInt("requested-seed"),
				data.getBoolean("prefer-separated-solutions"));
		backup.setTemplateName(data.getString("template-name"));
		for (String part : parts.getKeys(false)) {
			backup.replaceBlocks(MazePart.valueOf(part), decode(parts.getString(part, ""), world));
		}
		Map<String, BlockVec> loot = new LinkedHashMap<>();
		for (Map<?, ?> chest : data.getMapList("loot")) {
			Object chestName = chest.get("name");
			Object x = chest.get("x");
			Object y = chest.get("y");
			Object z = chest.get("z");
			if (chestName instanceof String && x instanceof Integer && y instanceof Integer && z instanceof Integer) {
				loot.put((String) chestName, new BlockVec((Integer) x, (Integer) y, (Integer) z));
			}
		}
		backup.addLootLocations(loot);
		return backup;
	}

	private static String encode(Set<BlockLocType> blocks) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream data = new DataOutputStream(new GZIPOutputStream(bytes))) {
			data.writeByte(1);
			data.writeInt(blocks.size());
			for (BlockLocType block : blocks) {
				Location loc = block.getLocation();
				data.writeInt(loc.getBlockX());
				data.writeInt(loc.getBlockY());
				data.writeInt(loc.getBlockZ());
				data.writeUTF(block.getType().toString());
			}
		}
		return Base64.getEncoder().encodeToString(bytes.toByteArray());
	}

	private static Set<BlockLocType> decode(String encoded, World world) throws IOException {
		byte[] bytes = Base64.getDecoder().decode(encoded);
		Set<BlockLocType> result = new LinkedHashSet<>();
		try (DataInputStream data = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes)))) {
			if (data.readUnsignedByte() != 1) {
				throw new IOException("Unsupported block backup version.");
			}
			int size = data.readInt();
			if (size < 0) {
				throw new IOException("Invalid block backup size.");
			}
			for (int i = 0; i < size; i++) {
				Location loc = new Location(world, data.readInt(), data.readInt(), data.readInt());
				if (!result.add(new BlockLocType(loc, BlockType.get(data.readUTF())))) {
					throw new IOException("Duplicate block in maze backup.");
				}
			}
			if (data.read() != -1) {
				throw new IOException("Unexpected block backup data.");
			}
		}
		return result;
	}
}
