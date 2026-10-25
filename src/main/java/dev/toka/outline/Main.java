package dev.toka.outline;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.level.GlobalBlockPalette;
import cn.nukkit.math.BlockVector3;
import cn.nukkit.nbt.NBTIO;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.network.protocol.BlockEntityDataPacket;
import cn.nukkit.network.protocol.UpdateBlockPacket;
import cn.nukkit.plugin.PluginBase;
import java.io.IOException;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Test build: /outline N draws the frame of a structure block, N blocks on each side, starting just above the block under the player's feet.
 * Only the player's client is told about it; the world is not changed.
 */
public final class Main extends PluginBase {
    private final Map<UUID, BlockVector3> shown = new HashMap<>();

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        clear(player);
        if (args.length == 0 || args[0].equalsIgnoreCase("off")) { player.sendMessage("框已關閉"); return true; }
        int size;
        try { size = Integer.parseInt(args[0]); } catch (NumberFormatException bad) { player.sendMessage("用法：/outline <邊長 [here] | off>"); return true; }
        boolean here = args.length > 1 && args[1].equalsIgnoreCase("here");
        int bottom = player.getLevel().getDimensionData().getMinHeight();
        // hidden: the block sits at the very bottom of the world under the player and the offset carries the frame up to where it is wanted
        BlockVector3 at = here ? new BlockVector3(player.getFloorX(), player.getFloorY() - 1, player.getFloorZ()) : new BlockVector3(player.getFloorX(), bottom, player.getFloorZ());
        show(player, at, new int[]{0, player.getFloorY() - at.y, 0}, new int[]{size, size, size});
        shown.put(player.getUniqueId(), at);
        player.sendMessage("已畫出 " + size + " 格的框（起點在腳下方塊上方）。/outline off 關閉");
        return true;
    }

    private void show(Player player, BlockVector3 at, int[] offset, int[] size) {
        UpdateBlockPacket block = new UpdateBlockPacket();
        block.x = at.x; block.y = at.y; block.z = at.z;
        block.blockRuntimeId = GlobalBlockPalette.getOrCreateRuntimeId(cn.nukkit.block.BlockID.STRUCTURE_BLOCK, 0);
        block.flags = UpdateBlockPacket.FLAG_ALL_PRIORITY;
        player.dataPacket(block);
        CompoundTag tag = new CompoundTag()
                .putString("id", "StructureBlock").putInt("x", at.x).putInt("y", at.y).putInt("z", at.z)
                .putInt("data", 1).putString("structureName", "toka").putString("dataField", "")
                .putInt("xStructureOffset", offset[0]).putInt("yStructureOffset", offset[1]).putInt("zStructureOffset", offset[2])
                .putInt("xStructureSize", size[0]).putInt("yStructureSize", size[1]).putInt("zStructureSize", size[2])
                .putByte("showBoundingBox", 1).putByte("isPowered", 0).putByte("ignoreEntities", 0).putByte("includePlayers", 0)
                .putByte("removeBlocks", 0).putFloat("integrity", 100f).putLong("seed", 0).putByte("mirror", 0).putByte("rotation", 0)
                .putByte("animationMode", 0).putFloat("animationSeconds", 0f).putByte("redstoneSaveMode", 0).putByte("isWaterlogged", 0);
        try {
            BlockEntityDataPacket data = new BlockEntityDataPacket();
            data.x = at.x; data.y = at.y; data.z = at.z;
            data.namedTag = NBTIO.write(tag, ByteOrder.LITTLE_ENDIAN, true);
            player.dataPacket(data);
        } catch (IOException failed) { getLogger().warning("NBT: " + failed.getMessage()); }
    }

    private void clear(Player player) {
        BlockVector3 at = shown.remove(player.getUniqueId());
        if (at == null) return;
        UpdateBlockPacket block = new UpdateBlockPacket();
        block.x = at.x; block.y = at.y; block.z = at.z;
        block.blockRuntimeId = GlobalBlockPalette.getOrCreateRuntimeId(player.getLevel().getBlock(at.x, at.y, at.z).getFullId());
        block.flags = UpdateBlockPacket.FLAG_ALL_PRIORITY;
        player.dataPacket(block);
    }
}
