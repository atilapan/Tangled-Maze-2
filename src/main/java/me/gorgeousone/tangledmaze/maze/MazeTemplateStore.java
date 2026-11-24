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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/** Stores shared templates in a server-wide namespace. */
public final class MazeTemplateStore {
	private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9_-]{0,31}");
	private final Path directory;
	private final Logger logger;

	public MazeTemplateStore(Path directory) {
		this(directory, Logger.getLogger(MazeTemplateStore.class.getName()));
	}

	public MazeTemplateStore(Path directory, Logger logger) {
		this.directory = directory;
		this.logger = logger;
	}

	public static String normalizeName(String name) {
		String key = name.toLowerCase(Locale.ROOT);
		return NAME.matcher(key).matches() ? key : null;
	}

	public synchronized Set<String> list() throws IOException {
		YamlConfiguration saved = read();
		Set<String> names = new TreeSet<>();
		for (String key : saved.getKeys(false)) {
			if (key.equals(normalizeName(key)) && saved.isConfigurationSection(key)) {
				names.add(key);
			}
		}
		return names;
	}

	public synchronized Map<String, MazeTemplate> listTemplates() throws IOException {
		YamlConfiguration saved = read();
		Map<String, MazeTemplate> templates = new TreeMap<>();
		for (String name : saved.getKeys(false)) {
			ConfigurationSection section = saved.getConfigurationSection(name);
			if (name.equals(normalizeName(name)) && section != null) {
				try {
					templates.put(name, MazeTemplate.readFrom(section));
				} catch (IllegalArgumentException | IOException ex) {
					logger.log(Level.WARNING, "Skipping invalid maze template " + name, ex);
				}
			}
		}
		return templates;
	}


	public synchronized MazeTemplate get(String name) throws IOException {
		name = requireName(name);
		YamlConfiguration saved = read();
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
			throw new IOException("Invalid maze template " + name, ex);
		}
	}

	public synchronized boolean create(String name, MazeTemplate template) throws IOException {
		return save(name, template, false);
	}

	public synchronized boolean update(String name, MazeTemplate template) throws IOException {
		return save(name, template, true);
	}

	public synchronized boolean delete(String name) throws IOException {
		name = requireName(name);
		YamlConfiguration saved = read();
		if (!saved.contains(name)) {
			return false;
		}
		saved.set(name, null);
		write(saved);
		return true;
	}

	private boolean save(String name, MazeTemplate template, boolean replace) throws IOException {
		name = requireName(name);
		YamlConfiguration saved = read();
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
		write(saved);
		return true;
	}

	private static String requireName(String name) {
		String key = normalizeName(name);
		if (key == null) {
			throw new IllegalArgumentException("Invalid maze template name.");
		}
		return key;
	}

	private YamlConfiguration read() throws IOException {
		Path file = directory.resolve("global.yml");
		if (Files.exists(file)) {
			return readFile(file);
		}
		YamlConfiguration shared = new YamlConfiguration();
		List<Path> legacy = new ArrayList<>();
		if (Files.isDirectory(directory)) {
			try (java.nio.file.DirectoryStream<Path> files = Files.newDirectoryStream(directory, "*.yml")) {
				for (Path candidate : files) {
					String name = candidate.getFileName().toString();
					try {
						UUID.fromString(name.substring(0, name.length() - 4));
						legacy.add(candidate);
					} catch (IllegalArgumentException ex) {
						// Only the player-named files were written by the private template store.
					}
				}
			}
		}
		legacy.sort(Comparator.comparing(Path::getFileName));
		for (Path candidate : legacy) {
			try {
				YamlConfiguration old = readFile(candidate);
				for (String name : old.getKeys(false)) {
					ConfigurationSection template = old.getConfigurationSection(name);
					if (template != null && name.equals(normalizeName(name))) {
						String target = name;
						for (int copy = 2; shared.contains(target); copy++) {
							String suffix = "-" + copy;
							target = name.substring(0, Math.min(name.length(), 32 - suffix.length())) + suffix;
						}
						MazeTemplate.readFrom(template).writeTo(shared.createSection(target));
					}
				}
			} catch (IllegalArgumentException | IOException ex) {
				logger.log(Level.WARNING, "Some legacy templates could not be imported from " + candidate, ex);
			}
		}
		write(shared);
		return shared;
	}

	private static YamlConfiguration readFile(Path file) throws IOException {
		YamlConfiguration saved = new YamlConfiguration();
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			saved.load(reader);
		} catch (InvalidConfigurationException ex) {
			throw new IOException("Invalid maze template file " + file, ex);
		}
		return saved;
	}

	private void write(YamlConfiguration saved) throws IOException {
		Files.createDirectories(directory);
		Path file = directory.resolve("global.yml");
		Path staging = Files.createTempFile(directory, "global-", ".tmp");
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