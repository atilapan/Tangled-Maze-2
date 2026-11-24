package me.gorgeousone.tangledmaze.view;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.world.chunk.BaseChunk;
import com.github.retrooper.packetevents.protocol.world.chunk.Column;
import com.github.retrooper.packetevents.protocol.world.chunk.TileEntity;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.protocol.world.states.type.StateType;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockEntityData;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerChunkData;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerMultiBlockChange;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Optional transport adapter. Packet callbacks use the published region and viewer snapshots. */
final class LimitedViewPackets extends PacketListenerAbstract implements LimitedView.Transport {
	private final LimitedView view;
	private final Logger logger;
	private final ClientVersion version;
	private final int stone;
	private final Map<Material, Integer> blockIds = new ConcurrentHashMap<>();
	private final AtomicBoolean reported = new AtomicBoolean();

	private LimitedViewPackets(LimitedView view, Logger logger, ClientVersion version) {
		super(PacketListenerPriority.HIGHEST);
		this.view = view;
		this.logger = logger;
		this.version = version;
		this.stone = WrappedBlockState.getDefaultState(version, StateTypes.STONE).getGlobalId();
		blockIds.put(Material.STONE, stone);
	}

	static LimitedView.Transport register(LimitedView view, Logger logger) {
		ServerVersion version = PacketEvents.getAPI().getServerManager().getVersion();
		if (version.isOlderThan(ServerVersion.V_1_21_5)) {
			throw new IllegalStateException("Limited view requires Minecraft 1.21.5 or newer.");
		}
		LimitedViewPackets listener = new LimitedViewPackets(view, logger, version.toClientVersion());
		PacketEvents.getAPI().getEventManager().registerListener(listener);
		return listener;
	}

	@Override
	public void close() {
		PacketEvents.getAPI().getEventManager().unregisterListener(this);
	}

	@Override
	public int resolve(Material material) {
		return blockIds.computeIfAbsent(material, this::findBlockId);
	}

	private int findBlockId(Material material) {
		StateType type = StateTypes.getByName(material.getKey().toString());
		if (type != null) {
			try {
				int id = WrappedBlockState.getDefaultState(version, type).getGlobalId();
				if (id > 0) {
					return id;
				}
			} catch (IllegalArgumentException ex) {
				// The registry can contain materials that this packet version does not support.
			}
		}
		logger.warning("PacketEvents has no mask state for " + material + ". Existing masks will use stone.");
		return -1;
	}

	private int maskId(LimitedViewRegion region) {
		int id = resolve(region.maskBlock);
		return id < 0 ? stone : id;
	}

	@Override
	public void onPacketSend(PacketSendEvent event) {
		PacketTypeCommon type = event.getPacketType();
		if (type != PacketType.Play.Server.CHUNK_DATA && type != PacketType.Play.Server.BLOCK_CHANGE
				&& type != PacketType.Play.Server.MULTI_BLOCK_CHANGE && type != PacketType.Play.Server.BLOCK_ENTITY_DATA) {
			return;
		}
		Player player = event.getPlayer();
		UUID world = player == null ? null : player.getWorld().getUID();
		if (!view.hasRegions(world)) {
			return;
		}
		UUID viewer = event.getUser().getUUID();

		try {
			if (type == PacketType.Play.Server.CHUNK_DATA) {
				maskChunk(event, world, viewer);
			} else if (type == PacketType.Play.Server.BLOCK_CHANGE) {
				maskBlock(event, world, viewer);
			} else if (type == PacketType.Play.Server.MULTI_BLOCK_CHANGE) {
				maskSectionUpdate(event, world, viewer);
			} else {
				Vector3i pos = new WrapperPlayServerBlockEntityData(event).getPosition();
				if (findHiddenRegion(view.hidden(world, viewer, pos.getX() >> 4, pos.getZ() >> 4), pos.getX(), pos.getY(), pos.getZ()) != null) {
					event.setCancelled(true);
				}
			}
		} catch (RuntimeException | LinkageError ex) {
			event.setCancelled(true);
			if (reported.compareAndSet(false, true)) {
				logger.log(Level.SEVERE, "Limited view could not rewrite a packet. Affected packets are being withheld.", ex);
			}
		}
	}

	private void maskChunk(PacketSendEvent event, UUID world, UUID viewer) {
		WrapperPlayServerChunkData packet = new WrapperPlayServerChunkData(event);
		Column column = packet.getColumn();
		List<LimitedViewRegion.Mask> hidden = view.hidden(world, viewer, column.getX(), column.getZ());
		if (hidden.isEmpty()) {
			return;
		}
		if (world == null) {
			view.refreshWhenWorldKnown(viewer, column.getX(), column.getZ());
		}
		int startX = column.getX() << 4;
		int startZ = column.getZ() << 4;
		int startY = event.getUser().getMinWorldHeight();
		BaseChunk[] sections = column.getChunks();
		for (LimitedViewRegion.Mask mask : hidden) {
			maskBlocks(sections, mask, startX, startY, startZ, maskId(mask.region));
		}
		TileEntity[] tiles = Arrays.stream(column.getTileEntities())
				.filter(tile -> findHiddenRegion(hidden, startX + (tile.getX() & 15), tile.getY(), startZ + (tile.getZ() & 15)) == null)
				.toArray(TileEntity[]::new);
		packet.setColumn(new Column(column.getX(), column.getZ(), column.isFullChunk(), sections, tiles,
				maskHeightmaps(column.getHeightmaps(), hidden, startX, startY, startZ, sections.length * 16)));
		event.markForReEncode(true);
	}

	static <K> Map<K, long[]> maskHeightmaps(Map<K, long[]> originals, List<LimitedViewRegion.Mask> hidden,
	                                        int startX, int startY, int startZ, int height) {
		Map<K, long[]> adjusted = new LinkedHashMap<>();
		int bits = Integer.SIZE - Integer.numberOfLeadingZeros(height);
		int entriesPerLong = Long.SIZE / bits;
		int expectedLength = (256 + entriesPerLong - 1) / entriesPerLong;
		long valueMask = (1L << bits) - 1;
		for (Map.Entry<K, long[]> entry : originals.entrySet()) {
			if (entry.getValue().length != expectedLength) {
				continue;
			}
			long[] values = entry.getValue().clone();
			for (LimitedViewRegion.Mask mask : hidden) {
				LimitedViewRegion region = mask.region;
				int maskedHeight = Math.min(height, region.maxY - startY + 1);
				if (maskedHeight <= 0 || region.minY >= startY + height) {
					continue;
				}
				for (int z = Math.max(startZ, region.minZ); z <= Math.min(startZ + 15, region.maxZ); z++) {
					for (int x = Math.max(startX, region.minX); x <= Math.min(startX + 15, region.maxX); x++) {
						if (!mask.containsColumn(x, z) || region.lowestMaskedY(x, z) >= startY + maskedHeight) {
							continue;
						}
						// Heightmaps store the first free Y, relative to the bottom of the world.
						int index = (z - startZ) * 16 + x - startX;
						int word = index / entriesPerLong;
						int shift = index % entriesPerLong * bits;
						long original = (values[word] >>> shift) & valueMask;
						long updated = Math.max(original, maskedHeight);
						if (original != updated) {
							values[word] = (values[word] & ~(valueMask << shift)) | (updated << shift);
						}
					}
				}
			}
			adjusted.put(entry.getKey(), values);
		}
		return adjusted;
	}


	static void maskBlocks(BaseChunk[] sections, LimitedViewRegion.Mask mask, int startX, int startY, int startZ, int blockId) {
		LimitedViewRegion region = mask.region;
		int endX = Math.min(startX + 15, region.maxX);
		int endY = Math.min(startY + sections.length * 16 - 1, region.maxY);
		int endZ = Math.min(startZ + 15, region.maxZ);
		int highY = endY - startY;
		for (int z = Math.max(startZ, region.minZ); z <= endZ; z++) {
			for (int x = Math.max(startX, region.minX); x <= endX; x++) {
				if (!mask.containsColumn(x, z)) {
					continue;
				}
				int firstY = region.lowestMaskedY(x, z);
				if (firstY > endY) {
					continue;
				}
				int lowY = Math.max(startY, firstY) - startY;
				for (int y = lowY; y <= highY; y++) {
					int sectionIndex = y >> 4;
					BaseChunk section = sections[sectionIndex];
					if (section == null) {
						sections[sectionIndex] = section = BaseChunk.create();
					}
					section.set(x - startX, y & 15, z - startZ, blockId);
				}
			}
		}
	}

	private void maskBlock(PacketSendEvent event, UUID world, UUID viewer) {
		WrapperPlayServerBlockChange packet = new WrapperPlayServerBlockChange(event);
		Vector3i pos = packet.getBlockPosition();
		LimitedViewRegion region = findHiddenRegion(view.hidden(world, viewer, pos.getX() >> 4, pos.getZ() >> 4),
				pos.getX(), pos.getY(), pos.getZ());
		if (region != null) {
			packet.setBlockID(maskId(region));
			event.markForReEncode(true);
		}
	}

	private void maskSectionUpdate(PacketSendEvent event, UUID world, UUID viewer) {
		WrapperPlayServerMultiBlockChange packet = new WrapperPlayServerMultiBlockChange(event);
		WrapperPlayServerMultiBlockChange.EncodedBlock[] blocks = packet.getBlocks();
		if (blocks.length == 0) {
			return;
		}
		List<LimitedViewRegion.Mask> hidden = view.hidden(world, viewer, blocks[0].getX() >> 4, blocks[0].getZ() >> 4);
		boolean changed = false;
		for (WrapperPlayServerMultiBlockChange.EncodedBlock block : blocks) {
			LimitedViewRegion region = findHiddenRegion(hidden, block.getX(), block.getY(), block.getZ());
			if (region != null) {
				block.setBlockId(maskId(region));
				changed = true;
			}
		}
		if (changed) {
			event.markForReEncode(true);
		}
	}

	private static LimitedViewRegion findHiddenRegion(List<LimitedViewRegion.Mask> hidden, int x, int y, int z) {
		for (LimitedViewRegion.Mask mask : hidden) {
			if (mask.contains(x, y, z)) {
				return mask.region;
			}
		}
		return null;
	}
}
