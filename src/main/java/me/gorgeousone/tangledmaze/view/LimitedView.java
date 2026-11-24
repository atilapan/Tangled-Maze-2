package me.gorgeousone.tangledmaze.view;

import me.gorgeousone.tangledmaze.clip.Clip;
import me.gorgeousone.tangledmaze.generation.MazeMap;
import me.gorgeousone.tangledmaze.maze.MazeBackup;
import me.gorgeousone.tangledmaze.maze.MazeProperty;
import me.gorgeousone.tangledmaze.maze.MazeSettings;
import me.gorgeousone.tangledmaze.util.BlockVec;
import me.gorgeousone.tangledmaze.util.Vec2;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.logging.Level;

/** Owns persisted masks and refreshes chunks when a player moves into or out of range. */
public final class LimitedView implements Listener {
	private static final String BYPASS_PERMISSION = "tangledmaze.limitedview.bypass";
	private static final int REFRESHES_PER_TICK = 32;
	private static final int DISCOVERY_BATCH_SIZE = 128;
	private static final int DISCOVERY_BLOCKS_PER_TICK = 1024;
	private static final long REFRESH_BUDGET_NANOS = 2_000_000L;
	private static final int LEGACY_DISCOVERY_WALL_WIDTH = 3;
	private final JavaPlugin plugin;
	private final Path file;
	private final Map<String, LimitedViewRegion> regions = new LinkedHashMap<>();
	private final Map<UUID, LimitedViewPosition> viewers = new ConcurrentHashMap<>();
	private final ConcurrentLinkedQueue<PendingChunk> unknownWorldChunks = new ConcurrentLinkedQueue<>();
	private final Map<UUID, Set<Long>> refreshes = new LinkedHashMap<>();
	private final ArrayDeque<DiscoveryRefresh> discoveryRefreshes = new ArrayDeque<>();
	private final Set<UUID> discoveryReset = new HashSet<>();
	private volatile Map<UUID, List<LimitedViewRegion>> regionsByWorld = Collections.emptyMap();
	private BukkitTask refreshTask;
	private Transport transport;

	public LimitedView(JavaPlugin plugin) {
		this.plugin = plugin;
		this.file = plugin.getDataFolder().toPath().resolve("limited-view.yml");
	}

	public void enable() {
		try {
			load();
		} catch (IOException | InvalidConfigurationException | IllegalArgumentException ex) {
			plugin.getLogger().log(Level.SEVERE, "Could not load limited-view.yml. Limited-view builds are disabled.", ex);
			return;
		}
		if (Bukkit.getPluginManager().isPluginEnabled("packetevents")) {
			try {
				transport = LimitedViewPackets.register(this, plugin.getLogger());
				Bukkit.getPluginManager().registerEvents(this, plugin);
				refreshTask = Bukkit.getScheduler().runTaskTimer(plugin, this::refresh, 1L, 1L);
			} catch (RuntimeException | LinkageError ex) {
				plugin.getLogger().log(Level.WARNING, "Could not start limited view.", ex);
			}
		}
		if (!isAvailable() && !regions.isEmpty()) {
			plugin.getLogger().severe("Saved limited-view mazes are visible. Install a compatible PacketEvents build to restore masking.");
		}
	}

	public void disable() {
		if (refreshTask != null) {
			refreshTask.cancel();
		}
		if (regions.values().stream().anyMatch(region -> region.discovery != null && region.discovery.isDirty())) {
			try {
				save(regions);
			} catch (IOException ex) {
				plugin.getLogger().log(Level.WARNING, "Could not save maze discovery progress.", ex);
			}
		}
		if (transport != null) {
			transport.close();
			transport = null;
		}
	}

	public boolean isAvailable() {
		return transport != null && Bukkit.getPluginManager().isPluginEnabled("packetevents");
	}

	public boolean contains(MazeMap map) {
		return regions.containsKey(key(map));
	}

	public void protect(Clip maze, MazeMap map, MazeSettings settings, Collection<BlockVec> blocks, Vec2 entrance,
	                    boolean newBuild) throws IOException {
		World world = map.getWorld();
		Vec2 min = map.getMin();
		Vec2 max = map.getMax();
		LimitedViewRegion existing = regions.get(key(map));
		LimitedViewRegion previous = newBuild ? null : existing;
		int minY = previous == null ? world.getMaxHeight() : previous.minY;
		int maxY = previous == null ? world.getMinHeight() : previous.maxY;
		int floorMin = world.getMaxHeight();
		int floorMax = world.getMinHeight();
		BitSet footprint = previous == null ? null : previous.copyFootprint();
		boolean captureFootprint = footprint == null;
		boolean captureFloors = previous == null || !previous.hasFloorProfile();
		int[] columnMinY = captureFloors
				? LimitedViewRegion.captureFloorProfile(maze, min.getX(), min.getZ(), max.getX() - 1, max.getZ() - 1)
				: previous.columnMinY;
		if (captureFootprint) {
			footprint = new BitSet(columnMinY.length);
			int width = max.getX() - min.getX();
			for (int z = min.getZ(); z < max.getZ(); z++) {
				for (int x = min.getX(); x < max.getX(); x++) {
					int index = (z - min.getZ()) * width + x - min.getX();
					if (columnMinY[index] != Integer.MAX_VALUE && map.getType(x, z) != null) {
						footprint.set(index);
						floorMin = Math.min(floorMin, map.getY(x, z));
						floorMax = Math.max(floorMax, map.getY(x, z));
					}
				}
			}
		}
		if (previous == null) {
			minY = floorMin + 1;
			maxY = Math.max(floorMax + 2, maxY);
		}
		for (BlockVec block : blocks) {
			maxY = Math.max(maxY, block.getY());
		}
		int radius = previous == null ? settings.getValue(MazeProperty.LIMITED_VIEW) : previous.radius;
		Material maskBlock = previous == null ? settings.getLimitedViewMaskBlock() : previous.maskBlock;
		if (previous == null && (!MazeSettings.isValidMaskBlock(maskBlock) || transport.resolve(maskBlock) < 0)) {
			throw new IOException("The limited-view mask needs a supported solid, opaque block.");
		}
		DiscoveryLayout discovery = previous == null
				? (radius == DiscoveryLayout.MODE ? DiscoveryLayout.capture(map, entrance, settings.getValue(MazeProperty.WALL_WIDTH)) : null)
				: previous.discovery;
		// Keep the reveal band tied to the maze floor even when a roof is added later.
		int minPlayerY = previous == null ? floorMin - 1 : previous.minPlayerY;
		int maxPlayerY = previous == null ? Math.max(floorMax + 3, maxY) : previous.maxPlayerY;
		LimitedViewRegion region = new LimitedViewRegion(world.getUID(), min.getX(), Math.max(world.getMinHeight(), minY),
				min.getZ(), max.getX() - 1, Math.min(world.getMaxHeight() - 1, maxY), max.getZ() - 1,
				minPlayerY, maxPlayerY, radius, footprint, maskBlock, discovery, columnMinY);
		if (previous != null && !captureFootprint && !captureFloors && previous.minY == region.minY && previous.maxY == region.maxY) {
			return;
		}
		for (LimitedViewRegion other : regions.values()) {
			if (other != existing && region.overlaps(other)) {
				throw new IOException("The selected maze overlaps an existing limited-view maze.");
			}
		}
		Map<String, LimitedViewRegion> updated = new LinkedHashMap<>(regions);
		updated.put(region.key(), region);
		save(updated);
		publish(updated);
		queueRegion(region);
	}

	/** Upgrades existing masks from the saved build without resetting discovery progress. */
	public void restoreFloorProfiles(Collection<MazeBackup> backups) throws IOException {
		Map<String, LimitedViewRegion> upgraded = new LinkedHashMap<>();
		for (MazeBackup backup : backups) {
			Clip maze = backup.getMaze();
			LimitedViewRegion region = regions.get(key(maze));
			if (region == null || region.hasFloorProfile()) {
				continue;
			}
			int[] floors = LimitedViewRegion.captureFloorProfile(maze, region.minX, region.minZ, region.maxX, region.maxZ);
			upgraded.put(region.key(), region.withFloorProfile(floors));
		}
		if (!upgraded.isEmpty()) {
			Map<String, LimitedViewRegion> updated = new LinkedHashMap<>(regions);
			updated.putAll(upgraded);
			save(updated);
			publish(updated);
			upgraded.values().forEach(this::queueRegion);
		}
	}

	private static String key(Clip clip) {
		int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (Vec2 point : clip.getFill().keySet()) {
			minX = Math.min(minX, point.getX());
			minZ = Math.min(minZ, point.getZ());
			maxX = Math.max(maxX, point.getX());
			maxZ = Math.max(maxZ, point.getZ());
		}
		return clip.getWorld().getUID() + "_" + minX + "_" + minZ + "_" + maxX + "_" + maxZ;
	}

	public void remove(Clip clip) throws IOException {
		String key = key(clip);
		LimitedViewRegion removed = regions.get(key);
		if (removed == null) {
			return;
		}
		Map<String, LimitedViewRegion> updated = new LinkedHashMap<>(regions);
		updated.remove(key);
		save(updated);
		publish(updated);
		queueRegion(removed);
	}


	private static String key(MazeMap map) {
		Vec2 min = map.getMin();
		Vec2 max = map.getMax();
		return map.getWorld().getUID() + "_" + min.getX() + "_" + min.getZ() + "_" + (max.getX() - 1) + "_" + (max.getZ() - 1);
	}

	private void load() throws IOException, InvalidConfigurationException {
		if (Files.notExists(file)) {
			return;
		}
		YamlConfiguration config = new YamlConfiguration();
		config.load(file.toFile());
		Map<String, LimitedViewRegion> loaded = new LinkedHashMap<>();
		for (String key : config.getKeys(false)) {
			ConfigurationSection entry = config.getConfigurationSection(key);
			if (entry == null || !entry.isString("world")) {
				throw new IllegalArgumentException("Invalid limited-view record " + key);
			}
			int minX = number(entry, "min-x");
			int minZ = number(entry, "min-z");
			int maxX = number(entry, "max-x");
			int maxZ = number(entry, "max-z");
			int mode = number(entry, "radius");
			DiscoveryLayout discovery = null;
			if (mode == DiscoveryLayout.MODE) {
				String geometry = entry.getString("discovery-layout");
				if (geometry == null) {
					throw new IOException("Missing discovery geometry for " + key);
				}
				int wallWidth = entry.getInt("wall-width", LEGACY_DISCOVERY_WALL_WIDTH);
				if (wallWidth < 1 || wallWidth > MazeProperty.WALL_WIDTH.getMax()) {
					throw new IOException("Invalid discovery wall width for " + key);
				}
				discovery = DiscoveryLayout.decode(geometry, minX, minZ, maxX - minX + 1, maxZ - minZ + 1, wallWidth);
				ConfigurationSection progress = entry.getConfigurationSection("discovery-progress");
				if (progress != null) {
					for (String id : progress.getKeys(false)) {
						discovery.loadProgress(UUID.fromString(id), progress.getString(id, ""));
					}
				}
			}
			LimitedViewRegion region = new LimitedViewRegion(UUID.fromString(entry.getString("world")),
					minX, number(entry, "min-y"), minZ, maxX, number(entry, "max-y"), maxZ,
					number(entry, "min-player-y"), number(entry, "max-player-y"), mode,
					LimitedViewRegion.decodeFootprint(entry.getString("footprint")), readMaskBlock(entry), discovery,
					LimitedViewRegion.decodeFloorProfile(entry.getString("column-min-y"), maxX - minX + 1, maxZ - minZ + 1));
			if (discovery != null && !entry.contains("wall-width")) {
				discovery.expandSavedWalls(region);
			}
			loaded.put(region.key(), region);
		}
		publish(loaded);
	}

	private Material readMaskBlock(ConfigurationSection entry) {
		if (!entry.contains("mask-block")) {
			return MazeSettings.DEFAULT_MASK_BLOCK;
		}
		Material material = MazeSettings.matchMaskBlock(entry.getString("mask-block"));
		if (MazeSettings.isValidMaskBlock(material)) {
			return material;
		}
		plugin.getLogger().warning("Invalid mask block for " + entry.getName() + ". Using stone.");
		return MazeSettings.DEFAULT_MASK_BLOCK;
	}


	private static int number(ConfigurationSection entry, String key) {
		if (!entry.isInt(key)) {
			throw new IllegalArgumentException("Missing limited-view bound " + key);
		}
		return entry.getInt(key);
	}

	private void save(Map<String, LimitedViewRegion> updated) throws IOException {
		YamlConfiguration config = new YamlConfiguration();
		for (LimitedViewRegion region : updated.values()) {
			ConfigurationSection entry = config.createSection(region.key());
			entry.set("world", region.world.toString());
			entry.set("min-x", region.minX);
			entry.set("min-y", region.minY);
			entry.set("min-z", region.minZ);
			entry.set("max-x", region.maxX);
			entry.set("max-y", region.maxY);
			entry.set("max-z", region.maxZ);
			entry.set("min-player-y", region.minPlayerY);
			entry.set("max-player-y", region.maxPlayerY);
			entry.set("radius", region.radius);
			entry.set("footprint", region.encodeFootprint());
			entry.set("column-min-y", region.encodeFloorProfile());
			entry.set("mask-block", region.maskBlock.name());
			if (region.discovery != null) {
				entry.set("wall-width", region.discovery.wallWidth);
				entry.set("discovery-layout", region.discovery.encode());
				ConfigurationSection progress = entry.createSection("discovery-progress");
				region.discovery.encodeProgress().forEach((id, state) -> progress.set(id.toString(), state));
			}
		}
		Files.createDirectories(file.getParent());
		Path temp = Files.createTempFile(file.getParent(), "limited-view-", ".tmp");
		try {
			config.save(temp.toFile());
			try {
				Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException ex) {
				Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temp);
		}
	}

	private void publish(Map<String, LimitedViewRegion> updated) {
		Map<UUID, List<LimitedViewRegion>> index = new HashMap<>();
		for (LimitedViewRegion region : updated.values()) {
			index.computeIfAbsent(region.world, world -> new ArrayList<>()).add(region);
		}
		regions.clear();
		regions.putAll(updated);
		regionsByWorld = index;
		discoveryReset.addAll(viewers.keySet());
	}

	boolean hasRegions(UUID world) {
		return world == null ? !regionsByWorld.isEmpty() : regionsByWorld.containsKey(world);
	}

	List<LimitedViewRegion.Mask> hidden(UUID world, UUID player, int chunkX, int chunkZ) {
		Map<UUID, List<LimitedViewRegion>> snapshot = regionsByWorld;
		LimitedViewPosition viewer = player == null ? null : viewers.get(player);
		Collection<List<LimitedViewRegion>> candidates = world == null ? snapshot.values()
				: Collections.singletonList(snapshot.getOrDefault(world, Collections.emptyList()));
		List<LimitedViewRegion.Mask> result = Collections.emptyList();
		for (List<LimitedViewRegion> list : candidates) {
			for (LimitedViewRegion region : list) {
				if (!region.intersects(chunkX, chunkZ) || (world != null && region.reveals(viewer, chunkX, chunkZ))) {
					continue;
				}
				BitSet visible = region.discovery != null && viewer != null && world != null
						&& world.equals(viewer.world) && !viewer.spectator ? region.discovery.visible(player) : null;
				LimitedViewRegion.Mask mask = new LimitedViewRegion.Mask(region, visible);
				if (mask.hasHiddenColumns(chunkX, chunkZ)) {
					if (result.isEmpty()) {
						result = new ArrayList<>();
					}
					result.add(mask);
				}
			}
		}
		return result;
	}

	void refreshWhenWorldKnown(UUID player, int chunkX, int chunkZ) {
		if (player != null) {
			unknownWorldChunks.add(new PendingChunk(player, chunkX, chunkZ));
		}
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onTeleport(PlayerTeleportEvent event) {
		Location from = event.getFrom();
		Location to = event.getTo();
		if (to == null || !from.getWorld().equals(to.getWorld()) || from.getBlockX() != to.getBlockX()
				|| from.getBlockY() != to.getBlockY() || from.getBlockZ() != to.getBlockZ()) {
			forgetDiscoveryPosition(event.getPlayer().getUniqueId());
		}
	}

	@EventHandler
	public void onRespawn(PlayerRespawnEvent event) {
		forgetDiscoveryPosition(event.getPlayer().getUniqueId());
	}

	private void forgetDiscoveryPosition(UUID player) {
		discoveryReset.add(player);
		for (LimitedViewRegion region : regions.values()) {
			if (region.discovery != null) {
				region.discovery.forgetPosition(player);
			}
		}
	}

	private void updateDiscovery(UUID player, LimitedViewPosition current, LimitedViewPosition previous) {
		if (!discoveryReset.remove(player) && current.sameBlock(previous)) {
			return;
		}
		for (LimitedViewRegion region : regionsByWorld.getOrDefault(current.world, Collections.emptyList())) {
			DiscoveryLayout layout = region.discovery;
			if (layout == null) {
				continue;
			}
			if (previous != null && previous.world.equals(current.world) && previous.spectator != current.spectator) {
				queueRegion(region);
			}
			if (current.spectator || current.bypass) {
				layout.forgetPosition(player);
				continue;
			}
			BitSet found = layout.discover(region, player, current.x, current.y, current.z);
			if (found != null) {
				discoveryRefreshes.addLast(new DiscoveryRefresh(player, region, found, current.chunkX, current.chunkZ));
			}
		}
	}

	private void refresh() {
		if (regionsByWorld.isEmpty() && refreshes.isEmpty() && discoveryRefreshes.isEmpty() && unknownWorldChunks.isEmpty()) {
			viewers.clear();
			return;
		}
		Set<UUID> online = new LinkedHashSet<>();
		for (Player player : Bukkit.getOnlinePlayers()) {
			UUID id = player.getUniqueId();
			online.add(id);
			Location loc = player.getLocation();
			LimitedViewPosition current = new LimitedViewPosition(player.getWorld().getUID(), loc.getBlockX(),
					loc.getBlockY(), loc.getBlockZ(), player.getGameMode() == GameMode.SPECTATOR,
					player.hasPermission(BYPASS_PERMISSION));
			LimitedViewPosition previous = viewers.put(id, current);
			updateDiscovery(id, current, previous);
			boolean sameWorld = previous != null && current.world.equals(previous.world);
			boolean wasBypassing = sameWorld && previous.bypass;
			if (current.bypass != wasBypassing) {
				for (LimitedViewRegion region : regionsByWorld.getOrDefault(current.world, Collections.emptyList())) {
					queueRegion(region);
				}
			} else if (!current.matches(previous) && !current.bypass) {
				queueVisibilityChanges(current, previous);
				if (previous != null) {
					queueVisibilityChanges(previous, current);
				}
			}
		}
		viewers.keySet().retainAll(online);
		discoveryReset.retainAll(online);
		for (PendingChunk chunk; (chunk = unknownWorldChunks.poll()) != null; ) {
			LimitedViewPosition viewer = viewers.get(chunk.player);
			if (viewer != null) {
				queue(viewer.world, chunk.x, chunk.z);
			}
		}

		long deadline = System.nanoTime() + REFRESH_BUDGET_NANOS;
		// Process one full refresh first when a maze changes or needs a visibility reset.
		int remaining = refreshes.isEmpty() ? REFRESHES_PER_TICK
				: REFRESHES_PER_TICK - 1 + refreshChunks(refreshes, 1, deadline);
		sendDiscoveryChanges(deadline);
		refreshChunks(refreshes, remaining, deadline);
	}

	private int refreshChunks(Map<UUID, Set<Long>> pending, int budget, long deadline) {
		Iterator<Map.Entry<UUID, Set<Long>>> worlds = pending.entrySet().iterator();
		while (worlds.hasNext() && budget > 0 && System.nanoTime() - deadline < 0) {
			Map.Entry<UUID, Set<Long>> entry = worlds.next();
			World world = Bukkit.getWorld(entry.getKey());
			Iterator<Long> chunks = entry.getValue().iterator();
			while (chunks.hasNext() && budget > 0 && System.nanoTime() - deadline < 0) {
				long key = chunks.next();
				chunks.remove();
				int x = (int) (key >> 32);
				int z = (int) key;
				if (world != null && world.isChunkLoaded(x, z)) {
					world.refreshChunk(x, z);
					budget--;
				}
			}
			if (entry.getValue().isEmpty()) {
				worlds.remove();
			}
		}
		return budget;
	}

	private void queueVisibilityChanges(LimitedViewPosition current, LimitedViewPosition other) {
		for (LimitedViewRegion region : regionsByWorld.getOrDefault(current.world, Collections.emptyList())) {
			if (region.discovery != null || !region.reveals(current, current.chunkX, current.chunkZ)) {
				continue;
			}
			for (int x = current.chunkX - region.radius; x <= current.chunkX + region.radius; x++) {
				for (int z = current.chunkZ - region.radius; z <= current.chunkZ + region.radius; z++) {
					if (region.intersects(x, z) && region.reveals(current, x, z) && !region.reveals(other, x, z)) {
						queue(current.world, x, z);
					}
				}
			}
		}
	}

	private void queueRegion(LimitedViewRegion region) {
		World world = Bukkit.getWorld(region.world);
		if (world != null) {
			for (Chunk chunk : world.getLoadedChunks()) {
				if (region.intersects(chunk.getX(), chunk.getZ())) {
					queue(region.world, chunk.getX(), chunk.getZ());
				}
			}
		}
	}

	private void sendDiscoveryChanges(long deadline) {
		int blocksRemaining = DISCOVERY_BLOCKS_PER_TICK;
		while (!discoveryRefreshes.isEmpty() && blocksRemaining > 0 && System.nanoTime() - deadline < 0) {
			DiscoveryRefresh change = discoveryRefreshes.removeFirst();
			Player player = Bukkit.getPlayer(change.player);
			LimitedViewPosition viewer = viewers.get(change.player);
			if (player == null || viewer == null || viewer.spectator || viewer.bypass
					|| !change.region.world.equals(viewer.world) || regions.get(change.region.key()) != change.region) {
				continue;
			}

			World world = player.getWorld();
			if (!change.region.world.equals(world.getUID())) {
				continue;
			}
			int distance = player.getClientViewDistance() + 1;
			long lastChunk = Long.MIN_VALUE;
			Chunk chunk = null;
			List<BlockState> blocks = new ArrayList<>(DISCOVERY_BATCH_SIZE);
			while (change.hasMore() && blocksRemaining > 0 && blocks.size() < DISCOVERY_BATCH_SIZE
					&& System.nanoTime() - deadline < 0) {
				int x = change.x();
				int z = change.z();
				int chunkX = x >> 4;
				int chunkZ = z >> 4;
				long key = chunkKey(chunkX, chunkZ);
				if (key != lastChunk) {
					lastChunk = key;
					chunk = Math.abs(chunkX - viewer.chunkX) <= distance && Math.abs(chunkZ - viewer.chunkZ) <= distance
							&& world.isChunkLoaded(chunkX, chunkZ) ? world.getChunkAt(chunkX, chunkZ) : null;
				}
				if (chunk == null) {
					// A later chunk packet already uses the published discovery state.
					change.nextColumn();
					continue;
				}
				BlockState state = chunk.getBlock(x & 15, change.y(), z & 15).getState();
				blocks.add(state);
				if (state instanceof TileState) {
					// A full refresh also resends the block entity data.
					queue(viewer.world, chunkX, chunkZ);
				}
				blocksRemaining--;
				change.advance();
			}
			if (!blocks.isEmpty()) {
				player.sendBlockChanges(blocks, false);
			}
			if (change.hasMore()) {
				discoveryRefreshes.addLast(change);
			}
		}
	}

	private void queue(UUID world, int x, int z) {
		refreshes.computeIfAbsent(world, id -> new LinkedHashSet<>()).add(chunkKey(x, z));
	}
	private static long chunkKey(int x, int z) {
		return ((long) x << 32) | (z & 0xffffffffL);
	}

	interface Transport {
		int resolve(Material material);
		void close();
	}


	private static final class PendingChunk {
		final UUID player;
		final int x, z;

		PendingChunk(UUID player, int x, int z) {
			this.player = player;
			this.x = x;
			this.z = z;
		}
	}
}
