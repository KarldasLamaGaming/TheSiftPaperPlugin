package de.lamamc.sift.world.portal;

import de.lamamc.sift.block.CustomBlock;
import de.lamamc.sift.block.CustomBlockRegistry;
import de.lamamc.sift.core.portal.PortalFrame;
import de.lamamc.sift.core.portal.PortalState;
import de.lamamc.sift.core.portal.ConsoleSounds;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.NoteBlock;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.AsyncStructureGenerateEvent;
import org.bukkit.generator.structure.Structure;
import org.bukkit.plugin.Plugin;

/**
 * The portal in the centre of every new Ancient City, like the original: the datapack replaces the city
 * centre templates with the original's (frame of reinforced deepslate, 8 consoles). The consoles stand in
 * the templates as a rotation-proof placeholder (lodestone); while the city generates they become sleeping
 * sonorous deepslate. Once all of them and the frame exist, the portal is registered (kind ANCIENT_CITY,
 * LOCKED) and note blocks with random sounds are put on the consoles, like at the shrines.
 */
public final class AncientCityPortals implements Listener {

    static final String PLACEHOLDER = "minecraft:lodestone";
    private static final NamespacedKey TRANSFORMER = new NamespacedKey("the_sift", "ancient_city_consoles");
    private static final int CONSOLES = 8;
    /** Runs that wait for the chunks around the city; after that they are loaded (a pre-generator unloads them at once). */
    private static final int WAIT_TRIES = 5;
    /** Blocks around the consoles that can hold the frame: the search radius plus the largest frame. */
    private static final int FRAME_REACH = 36;
    /** Blocks around the given position searched for consoles by {@link #registerAt}. */
    private static final int CONSOLE_REACH = 24;

    private final Plugin plugin;
    private final CustomBlockRegistry blocks;
    private final PortalService portals;
    private final int frameRadius;
    private final Logger logger;
    private final BlockData hornConsole;
    /**
     * Consoles placed so far per world (worldgen threads add, the main thread registers). The structure box the
     * event reports is not the same in every chunk, so consoles are grouped by distance instead.
     */
    private final Map<String, List<int[]>> placed = new ConcurrentHashMap<>();
    private final Map<String, Integer> tries = new ConcurrentHashMap<>();
    /** The frame search of the last city that is waiting for its chunks: one city after the other. */
    private CompletableFuture<?> loading = CompletableFuture.completedFuture(null);

    public AncientCityPortals(Plugin plugin, CustomBlockRegistry blocks, PortalService portals, int frameRadius, Logger logger) {
        this.plugin = plugin;
        this.blocks = blocks;
        this.portals = portals;
        this.frameRadius = frameRadius;
        this.logger = logger;
        CustomBlock state = blocks.state(SonorousConsoles.BLOCK_ID, Map.of("mode", "horn"));
        this.hornConsole = state == null ? null : state.data();
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::register, 100L, 40L);
    }

    @EventHandler
    public void onGenerate(AsyncStructureGenerateEvent event) {
        if (hornConsole == null || !Structure.ANCIENT_CITY.equals(event.getStructure())) {
            return;
        }
        String world = event.getWorld().getKey().toString();
        event.setBlockTransformer(TRANSFORMER, (region, x, y, z, current, state) -> {
            if (current.getType() != Material.LODESTONE) {
                return current;
            }
            placed.computeIfAbsent(world, k -> new CopyOnWriteArrayList<>()).add(new int[] {x, y, z});
            return hornConsole.createBlockState();
        });
    }

    /** Main thread: registers every city whose 8 consoles are placed and whose frame is generated. */
    private void register() {
        for (var entry : placed.entrySet()) {
            NamespacedKey worldKey = NamespacedKey.fromString(entry.getKey());
            World world = worldKey == null ? null : Bukkit.getWorld(worldKey);
            List<int[]> all = entry.getValue();
            if (world == null) {
                all.clear();
                continue;
            }
            List<int[]> left = new ArrayList<>(all);
            while (!left.isEmpty()) {
                int[] first = left.getFirst();
                List<int[]> city = new ArrayList<>();
                for (int[] c : left) {
                    if (Math.abs(c[0] - first[0]) <= 24 && Math.abs(c[1] - first[1]) <= 8 && Math.abs(c[2] - first[2]) <= 24) {
                        city.add(c);
                    }
                }
                left.removeAll(city);
                if (city.size() < CONSOLES) {
                    continue;
                }
                String key = entry.getKey() + " " + first[0] + " " + first[1] + " " + first[2];
                Optional<PortalFrame> frame = findFrame(world, city);
                if (frame.isEmpty()) {
                    if (tries.merge(key, 1, Integer::sum) > WAIT_TRIES) {
                        all.removeAll(city);
                        tries.remove(key);
                        loading = loading.handle((done, error) -> null).thenCompose(done -> registerLoaded(world, city));
                    }
                    continue;
                }
                all.removeAll(city);
                tries.remove(key);
                registerCity(world, frame.get(), city);
            }
        }
    }

    /** Loads the chunks around the consoles, then looks for the frame once more. */
    private CompletableFuture<Void> registerLoaded(World world, List<int[]> city) {
        int[] first = city.getFirst();
        return withChunks(world, first[0], first[2], CONSOLE_REACH + FRAME_REACH, () -> {
            Optional<PortalFrame> frame = findFrame(world, city);
            if (frame.isPresent()) {
                registerCity(world, frame.get(), city);
            } else {
                logger.warning("Ancient City at " + first[0] + " " + first[2] + ": no portal frame found, consoles left unregistered");
            }
            return null;
        });
    }

    public enum Repair { REGISTERED, KNOWN, NO_CONSOLES, NO_FRAME }

    /**
     * Registers the portal of a city that is already generated (missed while a pre-generator ran, or generated just
     * before a restart): finds the consoles around this position and their frame. Main thread.
     */
    public CompletableFuture<Repair> registerAt(World world, int x, int z) {
        return withChunks(world, x, z, CONSOLE_REACH + FRAME_REACH, () -> {
            List<int[]> consoles = findConsoles(world, x, z);
            if (consoles.size() < CONSOLES) {
                return Repair.NO_CONSOLES;
            }
            return findFrame(world, consoles).map(f -> registerCity(world, f, consoles) ? Repair.REGISTERED : Repair.KNOWN)
                    .orElse(Repair.NO_FRAME);
        });
    }

    /** Runs the task on the main thread while all chunks within reach are loaded. */
    private <T> CompletableFuture<T> withChunks(World world, int x, int z, int reach, Supplier<T> task) {
        List<int[]> chunks = new ArrayList<>();
        for (int cx = (x - reach) >> 4; cx <= (x + reach) >> 4; cx++) {
            for (int cz = (z - reach) >> 4; cz <= (z + reach) >> 4; cz++) {
                chunks.add(new int[] {cx, cz});
            }
        }
        // the ticket keeps the early chunks loaded until the last one is there
        CompletableFuture<?>[] loads = chunks.stream()
                .map(c -> world.getChunkAtAsync(c[0], c[1]).thenAccept(chunk -> chunk.addPluginChunkTicket(plugin)))
                .toArray(CompletableFuture[]::new);
        return CompletableFuture.allOf(loads).thenApply(done -> task.get())
                .whenComplete((result, error) -> chunks.forEach(c -> world.removePluginChunkTicket(c[0], c[1], plugin)));
    }

    private List<int[]> findConsoles(World world, int x0, int z0) {
        List<int[]> found = new ArrayList<>();
        // cities lie below 0; the material check keeps the registry lookup to a few blocks
        for (int x = x0 - CONSOLE_REACH; x <= x0 + CONSOLE_REACH; x++) {
            for (int z = z0 - CONSOLE_REACH; z <= z0 + CONSOLE_REACH; z++) {
                for (int y = world.getMinHeight(); y < 0; y++) {
                    if (world.getType(x, y, z) != hornConsole.getMaterial()) {
                        continue;
                    }
                    CustomBlock custom = blocks.at(world.getBlockAt(x, y, z));
                    if (custom != null && custom.id().equals(SonorousConsoles.BLOCK_ID)) {
                        found.add(new int[] {x, y, z});
                    }
                }
            }
        }
        return found;
    }

    /** False if this frame is a portal already. */
    private boolean registerCity(World world, PortalFrame f, List<int[]> consoles) {
        if (portals.registry().all(world).stream().anyMatch(p -> p.frame().equals(f))) {
            return false;
        }
        for (int[] c : consoles) {
            Block above = world.getBlockAt(c[0], c[1] + 1, c[2]);
            // the city's decoration (candles, carpets, sculk veins) makes room for the console's note block
            if (above.getType().isAir() || above.isPassable() || org.bukkit.Tag.CANDLES.isTagged(above.getType())
                    || org.bukkit.Tag.WOOL_CARPETS.isTagged(above.getType())) {
                above.setType(Material.NOTE_BLOCK, false);
                NoteBlock note = (NoteBlock) above.getBlockData();
                note.setNote(new org.bukkit.Note(ConsoleSounds.noteOf(1 + ThreadLocalRandom.current().nextInt(ConsoleSounds.COUNT))));
                above.setBlockData(note, false);
            }
        }
        int[] c = consoles.getFirst();
        SiftPortal portal = new SiftPortal(portals.registry().newId(world, "city"), SiftPortal.Kind.ANCIENT_CITY, f,
                PortalState.LOCKED, List.copyOf(consoles));
        portals.registry().put(world, portal);
        logger.info("Ancient City portal " + portal.id() + " registered at " + c[0] + " " + c[1] + " " + c[2]);
        return true;
    }

    private Optional<PortalFrame> findFrame(World world, List<int[]> consoles) {
        double cx = 0;
        double cy = 0;
        double cz = 0;
        for (int[] c : consoles) {
            cx += c[0];
            cy += c[1];
            cz += c[2];
        }
        int x0 = (int) Math.floor(cx / consoles.size());
        int y0 = (int) Math.floor(cy / consoles.size());
        int z0 = (int) Math.floor(cz / consoles.size());
        PortalFrame.Grid grid = new PortalFrame.Grid() {
            @Override
            public boolean isFrame(int x, int y, int z) {
                return world.isChunkLoaded(x >> 4, z >> 4) && world.getBlockAt(x, y, z).getType() == Material.REINFORCED_DEEPSLATE;
            }

            @Override
            public boolean isOpen(int x, int y, int z) {
                return world.isChunkLoaded(x >> 4, z >> 4) && PortalSurface.isOpenInterior(world.getBlockAt(x, y, z));
            }
        };
        PortalFrame best = null;
        double bestDistance = Double.MAX_VALUE;
        int r = frameRadius + 2;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (!world.isChunkLoaded((x0 + dx) >> 4, (z0 + dz) >> 4)) {
                    return Optional.empty(); // the centre is not generated completely yet
                }
                for (int dy = -4; dy <= 16; dy++) {
                    if (!grid.isFrame(x0 + dx, y0 + dy, z0 + dz)) {
                        continue;
                    }
                    Optional<PortalFrame> frame = PortalFrame.scan(grid, x0 + dx, y0 + dy, z0 + dz);
                    if (frame.isPresent()) {
                        double[] b = frame.get().bottomCenter();
                        double d = Math.pow(b[0] - x0, 2) + Math.pow(b[1] - y0, 2) + Math.pow(b[2] - z0, 2);
                        if (d < bestDistance) {
                            bestDistance = d;
                            best = frame.get();
                        }
                    }
                }
            }
        }
        return Optional.ofNullable(best);
    }
}
