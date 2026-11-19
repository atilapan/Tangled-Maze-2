package me.gorgeousone.tangledmaze.maze;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;

/** Stores independently named templates for each player. */
public final class MazeTemplateStore {
	private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9_-]{0,31}");
	private final Path directory;

	public MazeTemplateStore(Path directory) {
		this.directory = directory;
	}

	public static String normalizeName(String name) {
		String key = name.toLowerCase(Locale.ROOT);
		return NAME.matcher(key).matches() ? key : null;
	}

	public synchronized Set<String> list(UUID owner) throws IOException {
		YamlConfiguration saved = read(owner);
		Set<String> names = new TreeSet<>();
		for (String key : saved.getKeys(false)) {
			if (key.equals(normalizeName(key)) && saved.isConfigurationSection(key)) {
				names.add(key);
			}
		}
		return names;
	}

	public synchronized MazeTemplate get(UUID owner, String name) throws IOException {
		name = requireName(name);
		YamlConfiguration saved = read(owner);
		if (!saved.contains(name)) {
			return null;
		}
		ConfigurationSection section = saved.getConfigurationSection(name);
		try {
			if (section == null) {
				throw new IllegalArgumentException("Expected a maze template section.");
			}
			return MazeTemplate.readFrom(section);
		} catch (IllegalArgumentException | IOException ex) {
			throw new IOException("Invalid maze template " + name + " for " + owner, ex);
		}
	}

	public synchronized boolean create(UUID owner, String name, MazeTemplate template) throws IOException {
		return save(owner, name, template, false);
	}

	public synchronized boolean update(UUID owner, String name, MazeTemplate template) throws IOException {
		return save(owner, name, template, true);
	}

	public synchronized boolean delete(UUID owner, String name) throws IOException {
		name = requireName(name);
		YamlConfiguration saved = read(owner);
		if (!saved.contains(name)) {
			return false;
		}
		saved.set(name, null);
		write(owner, saved);
		return true;
	}

	private boolean save(UUID owner, String name, MazeTemplate template, boolean replace) throws IOException {
		name = requireName(name);
		YamlConfiguration saved = read(owner);
		if (saved.contains(name) != replace) {
			return false;
		}
		ConfigurationSection previousSelection = saved.getConfigurationSection(name + ".selection");
		Map<String, Object> retained = template.getSelection() == null && previousSelection != null
				? previousSelection.getValues(false) : null;
		saved.set(name, null);
		ConfigurationSection section = saved.createSection(name);
		template.writeTo(section);
		if (retained != null) {
			section.createSection("selection", retained);
		}
		write(owner, saved);
		return true;
	}

	private static String requireName(String name) {
		String key = normalizeName(name);
		if (key == null) {
			throw new IllegalArgumentException("Invalid maze template name.");
		}
		return key;
	}

	private Path ownerFile(UUID owner) {
		return directory.resolve(owner + ".yml");
	}

	private YamlConfiguration read(UUID owner) throws IOException {
		YamlConfiguration saved = new YamlConfiguration();
		Path file = ownerFile(owner);
		if (Files.notExists(file)) {
			return saved;
		}
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			saved.load(reader);
		} catch (InvalidConfigurationException ex) {
			throw new IOException("Invalid maze template file " + file, ex);
		}
		return saved;
	}

	private void write(UUID owner, YamlConfiguration saved) throws IOException {
		Files.createDirectories(directory);
		Path file = ownerFile(owner);
		Path staging = Files.createTempFile(directory, owner + "-", ".tmp");
		try {
			Files.write(staging, saved.saveToString().getBytes(StandardCharsets.UTF_8));
			try {
				Files.move(staging, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException ex) {
				Files.move(staging, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(staging);
		}
	}
}