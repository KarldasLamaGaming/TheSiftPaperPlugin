package de.lamamc.sift.block;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.plugin.Plugin;

/**
 * Lets fluids next to custom blocks flow on or drain. {@link PhysicsGuard} suppresses the block updates there, so vanilla
 * does not schedule their fluid tick; this does it with the delay of vanilla, at most one pending tick per block (several
 * neighbors usually change at once). Without the delay ichor would flow a block per tick.
 */
public final class FluidTicker {

    /** Ticks per block of vanilla. */
    private static final int WATER_DELAY = 5;
    private static final int LAVA_DELAY = 30;

    private static final List<BlockFace> FACES = List.of(BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
            BlockFace.EAST, BlockFace.WEST);

    private final Plugin plugin;
    private final Set<Block> pending = new HashSet<>();

    public FluidTicker(Plugin plugin) {
        this.plugin = plugin;
    }

    /** Schedules the fluids around a block that changed. */
    public void scheduleAround(Block block) {
        for (BlockFace face : FACES) {
            schedule(block.getRelative(face));
        }
    }

    /** Schedules the fluid of this block, if it holds one. */
    public void schedule(Block block) {
        if (!holdsFluid(block) || !pending.add(block)) {
            return;
        }
        int delay = block.getType() == Material.LAVA ? LAVA_DELAY : WATER_DELAY;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            pending.remove(block);
            // the chunk may be gone by now; its fluids are not worth loading it again
            if (block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4) && holdsFluid(block)) {
                block.fluidTick();
            }
        }, delay);
    }

    private static boolean holdsFluid(Block block) {
        return block.isLiquid() || block.getBlockData() instanceof Waterlogged waterlogged && waterlogged.isWaterlogged();
    }
}
