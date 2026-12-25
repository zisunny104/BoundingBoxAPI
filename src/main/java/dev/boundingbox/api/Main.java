package dev.boundingbox.api;

import cn.nukkit.Player;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.event.player.PlayerTeleportEvent;
import cn.nukkit.level.GlobalBlockPalette;
import cn.nukkit.level.Level;
import cn.nukkit.nbt.NBTIO;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.network.protocol.BlockEntityDataPacket;
import cn.nukkit.network.protocol.UpdateBlockPacket;
import cn.nukkit.plugin.PluginBase;
import java.io.IOException;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Shows a bounding box around any block area to a player, drawn with the bounding box of a structure block. The client draws that box
 * itself from a block entity, so the server only tells one player that a structure block is there: it is put on the lowest layer of the
 * world, out of sight, and the offset and size of the box carry the box to the area. The world itself is never changed.
 * <p>
 * This plugin has no commands and does nothing by itself. Other plugins reach it with
 * {@code getServer().getPluginManager().getPlugin("BoundingBoxAPI")}; every method takes plain parameters, so it can also be called by reflection.
 */
public final class Main extends PluginBase implements Listener {
    private record Box(int x, int y, int z, int task) {}

    private final Map<UUID, Map<String, Box>> shown = new HashMap<>();
    private int defaultSeconds = 30;
    private int maxBoxes = 4;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        defaultSeconds = Math.max(0, getConfig().getInt("default-seconds", 30));
        maxBoxes = Math.max(1, getConfig().getInt("max-boxes-per-player", 4));
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        for (Player player : getServer().getOnlinePlayers().values()) clearAllBoxes(player);
    }

    /**
     * Shows a box around the area between the two corners (any order, both included) to one player; the same tag replaces the box it named.
     * @param tag    names the box, so that its owner can take it away again
     * @param seconds how long it stays; 0 or less takes the default from the config, which can itself be 0 for "until cleared"
     */
    public void showBox(Player player, Level level, int x1, int y1, int z1, int x2, int y2, int z2, String tag, int seconds) {
        if (player == null || !player.isOnline() || level == null || player.getLevel() != level) return;
        clearBox(player, tag);
        Map<String, Box> own = shown.computeIfAbsent(player.getUniqueId(), id -> new LinkedHashMap<>());
        while (own.size() >= maxBoxes) clearBox(player, own.keySet().iterator().next());
        int minX = Math.min(x1, x2), minY = Math.min(y1, y2), minZ = Math.min(z1, z2);
        int sizeX = Math.abs(x1 - x2) + 1, sizeY = Math.abs(y1 - y2) + 1, sizeZ = Math.abs(z1 - z2) + 1;
        // the hidden block stands under the part of the area that is nearest to the player, or in the next column no shown box uses
        int bz = Math.max(minZ, Math.min(player.getFloorZ(), minZ + sizeZ - 1));
        int bx = freeColumn(Math.max(minX, Math.min(player.getFloorX(), minX + sizeX - 1)), bz,
                own.values().stream().map(box -> new int[]{box.x(), box.z()}).toList());
        int by = level.getDimensionData().getMinHeight();
        send(player, bx, by, bz, GlobalBlockPalette.getOrCreateRuntimeId(cn.nukkit.block.BlockID.STRUCTURE_BLOCK, 0));
        send(player, bx, by, bz, minX - bx, minY - by, minZ - bz, sizeX, sizeY, sizeZ);
        int life = seconds > 0 ? seconds : defaultSeconds;
        int task = life <= 0 ? -1 : getServer().getScheduler().scheduleDelayedTask(this, () -> clearBox(player, tag), life * 20).getTaskId();
        own.put(tag, new Box(bx, by, bz, task));
    }

    /** The first x from the given one where no shown box has its hidden block; two boxes in one column would overwrite each other. */
    static int freeColumn(int x, int z, List<int[]> used) {
        for (int at = x; ; at++) {
            int column = at;
            if (used.stream().noneMatch(taken -> taken[0] == column && taken[1] == z)) return at;
        }
    }

    /** Takes one box away from one player. */
    public void clearBox(Player player, String tag) {
        Map<String, Box> own = shown.get(player.getUniqueId());
        Box box = own == null ? null : own.remove(tag);
        if (box == null) return;
        if (box.task() >= 0) getServer().getScheduler().cancelTask(box.task());
        if (!player.isOnline()) return;
        send(player, box.x(), box.y(), box.z(), GlobalBlockPalette.getOrCreateRuntimeId(player.getLevel().getBlock(box.x(), box.y(), box.z()).getFullId()));
    }

    /** Takes every box away from one player. */
    public void clearAllBoxes(Player player) {
        Map<String, Box> own = shown.get(player.getUniqueId());
        if (own == null) return;
        for (String tag : new ArrayList<>(own.keySet())) clearBox(player, tag);
        shown.remove(player.getUniqueId());
    }

    /** The tags of the boxes one player sees now. */
    public List<String> boxTags(Player player) {
        Map<String, Box> own = shown.get(player.getUniqueId());
        return own == null ? List.of() : new ArrayList<>(own.keySet());
    }

    private void send(Player player, int x, int y, int z, int runtimeId) {
        UpdateBlockPacket block = new UpdateBlockPacket();
        block.x = x; block.y = y; block.z = z;
        block.blockRuntimeId = runtimeId;
        block.flags = UpdateBlockPacket.FLAG_ALL_PRIORITY;
        player.dataPacket(block);
    }

    private void send(Player player, int x, int y, int z, int ox, int oy, int oz, int sx, int sy, int sz) {
        CompoundTag tag = new CompoundTag()
                .putString("id", "StructureBlock").putInt("x", x).putInt("y", y).putInt("z", z)
                .putInt("data", 1).putString("structureName", "boundingbox").putString("dataField", "")
                .putInt("xStructureOffset", ox).putInt("yStructureOffset", oy).putInt("zStructureOffset", oz)
                .putInt("xStructureSize", sx).putInt("yStructureSize", sy).putInt("zStructureSize", sz)
                .putByte("showBoundingBox", 1).putByte("isPowered", 0).putByte("ignoreEntities", 0).putByte("includePlayers", 0)
                .putByte("removeBlocks", 0).putFloat("integrity", 100f).putLong("seed", 0).putByte("mirror", 0).putByte("rotation", 0)
                .putByte("animationMode", 0).putFloat("animationSeconds", 0f).putByte("redstoneSaveMode", 0).putByte("isWaterlogged", 0);
        try {
            BlockEntityDataPacket data = new BlockEntityDataPacket();
            data.x = x; data.y = y; data.z = z;
            data.namedTag = NBTIO.write(tag, ByteOrder.LITTLE_ENDIAN, true);
            player.dataPacket(data);
        } catch (IOException failed) { getLogger().warning("NBT: " + failed.getMessage()); }
    }

    @EventHandler public void quit(PlayerQuitEvent event) { forget(event.getPlayer()); }

    /** The block is only known to the world the box was shown in */
    @EventHandler public void teleport(PlayerTeleportEvent event) {
        if (event.getFrom().getLevel() != event.getTo().getLevel()) forget(event.getPlayer());
    }

    /** Drops what was shown without sending anything, and its timers: a left-over timer would take away a newer box of the same tag. */
    private void forget(Player player) {
        Map<String, Box> own = shown.remove(player.getUniqueId());
        if (own != null) for (Box box : own.values()) if (box.task() >= 0) getServer().getScheduler().cancelTask(box.task());
    }
}
