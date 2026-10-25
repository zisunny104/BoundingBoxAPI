package dev.toka.outline;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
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
 * Draws a box around a selection with the frame of a structure block. The client draws that frame itself from a block entity, so the
 * server only has to tell one player that a structure block is there: it is put on the lowest layer of the world, out of sight, and the
 * offset and size of the frame carry the frame to the selection. The world itself is never changed.
 * <p>
 * For other plugins: {@code show(player, level, x1, y1, z1, x2, y2, z2, tag, seconds)}, {@code clear(player, tag)} and {@code clearAll(player)},
 * all on this plugin ({@code getServer().getPluginManager().getPlugin("tokaOutline")}); plain parameters so that they can be reached by reflection.
 */
public final class Main extends PluginBase implements Listener {
    private record Frame(int x, int y, int z, int task) {}

    private final Map<UUID, Map<String, Frame>> shown = new HashMap<>();
    private int defaultSeconds = 30;
    private int maxFrames = 4;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        defaultSeconds = Math.max(0, getConfig().getInt("default-seconds", 30));
        maxFrames = Math.max(1, getConfig().getInt("max-frames-per-player", 4));
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        for (Player player : getServer().getOnlinePlayers().values()) clearAll(player);
    }

    /**
     * Shows a frame around the box between the two corners (any order, both included) to one player; the same tag replaces the frame it named.
     * @param seconds how long it stays; 0 or less takes the default from the config, which can itself be 0 for "until cleared"
     */
    public void show(Player player, Level level, int x1, int y1, int z1, int x2, int y2, int z2, String tag, int seconds) {
        if (player == null || !player.isOnline() || level == null || player.getLevel() != level) return;
        clear(player, tag);
        Map<String, Frame> own = shown.computeIfAbsent(player.getUniqueId(), id -> new LinkedHashMap<>());
        while (own.size() >= maxFrames) clear(player, own.keySet().iterator().next());
        int minX = Math.min(x1, x2), minY = Math.min(y1, y2), minZ = Math.min(z1, z2);
        int sizeX = Math.abs(x1 - x2) + 1, sizeY = Math.abs(y1 - y2) + 1, sizeZ = Math.abs(z1 - z2) + 1;
        // the hidden block stands under the part of the box that is nearest to the player, one column further for each frame already shown
        int bx = Math.max(minX, Math.min(player.getFloorX(), minX + sizeX - 1)) + own.size();
        int bz = Math.max(minZ, Math.min(player.getFloorZ(), minZ + sizeZ - 1));
        int by = level.getDimensionData().getMinHeight();
        send(player, bx, by, bz, GlobalBlockPalette.getOrCreateRuntimeId(cn.nukkit.block.BlockID.STRUCTURE_BLOCK, 0));
        send(player, bx, by, bz, minX - bx, minY - by, minZ - bz, sizeX, sizeY, sizeZ);
        int life = seconds > 0 ? seconds : defaultSeconds;
        int task = life <= 0 ? -1 : getServer().getScheduler().scheduleDelayedTask(this, () -> clear(player, tag), life * 20).getTaskId();
        own.put(tag, new Frame(bx, by, bz, task));
    }

    /** Takes one frame away from one player. */
    public void clear(Player player, String tag) {
        Map<String, Frame> own = shown.get(player.getUniqueId());
        Frame frame = own == null ? null : own.remove(tag);
        if (frame == null) return;
        if (frame.task() >= 0) getServer().getScheduler().cancelTask(frame.task());
        if (!player.isOnline()) return;
        send(player, frame.x(), frame.y(), frame.z(), GlobalBlockPalette.getOrCreateRuntimeId(player.getLevel().getBlock(frame.x(), frame.y(), frame.z()).getFullId()));
    }

    /** Takes every frame away from one player. */
    public void clearAll(Player player) {
        Map<String, Frame> own = shown.get(player.getUniqueId());
        if (own == null) return;
        for (String tag : new ArrayList<>(own.keySet())) clear(player, tag);
        shown.remove(player.getUniqueId());
    }

    /** The tags of the frames one player sees now. */
    public List<String> tags(Player player) {
        Map<String, Frame> own = shown.get(player.getUniqueId());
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
                .putInt("data", 1).putString("structureName", "toka").putString("dataField", "")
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

    @EventHandler public void quit(PlayerQuitEvent event) { shown.remove(event.getPlayer().getUniqueId()); }

    /** The block is only known to the world the frame was shown in */
    @EventHandler public void teleport(PlayerTeleportEvent event) {
        if (event.getFrom().getLevel() != event.getTo().getLevel()) shown.remove(event.getPlayer().getUniqueId());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        if (args.length == 0 || args[0].equalsIgnoreCase("off")) { clearAll(player); player.sendMessage("框已關閉"); return true; }
        try {
            int size = Integer.parseInt(args[0]);
            int x = player.getFloorX(), y = player.getFloorY(), z = player.getFloorZ();
            show(player, player.getLevel(), x, y, z, x + size - 1, y + size - 1, z + size - 1, "test", 0);
            player.sendMessage("已畫出 " + size + " 格的框。/outline off 關閉");
        } catch (NumberFormatException bad) { player.sendMessage("用法：/outline <邊長 | off>"); }
        return true;
    }
}
