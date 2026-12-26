package de.lamamc.sift.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.lamamc.sift.core.portal.PortalFrame;
import de.lamamc.sift.core.portal.PortalState;
import de.lamamc.sift.world.SiftWorlds;
import de.lamamc.sift.world.portal.AncientCityPortals;
import de.lamamc.sift.world.portal.PortalService;
import de.lamamc.sift.world.portal.PortalUnlocks;
import de.lamamc.sift.world.portal.PortalSurface;
import de.lamamc.sift.world.portal.SiftPortal;
import de.lamamc.sift.world.portal.SonorousConsoles;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.BlockPositionResolver;
import io.papermc.paper.math.BlockPosition;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;

/**
 * /sift portal: register a frame as portal (create), wake its consoles (unlock), open or close it, list and
 * inspect portals. Portals exist only where an admin or (step 7b) a structure registered them.
 */
final class PortalCommand {

    private final PortalService portals;
    private final SonorousConsoles consoles;
    private final int frameRadius;
    private final java.util.function.Function<World, de.lamamc.sift.core.portal.PortalSites> sites;
    /** Null while portals.ancient-city is off. */
    private final AncientCityPortals cities;

    PortalCommand(PortalService portals, SonorousConsoles consoles, int frameRadius,
                  java.util.function.Function<World, de.lamamc.sift.core.portal.PortalSites> sites, AncientCityPortals cities) {
        this.portals = portals;
        this.consoles = consoles;
        this.frameRadius = frameRadius;
        this.sites = sites;
        this.cities = cities;
    }

    LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("portal")
                .then(Commands.literal("create")
                        .then(Commands.argument("pos", ArgumentTypes.blockPosition()).executes(this::create)))
                .then(Commands.literal("register-cities")
                        .then(Commands.argument("positions", StringArgumentType.greedyString()).executes(this::registerCities)))
                .then(byId("lock", this::lock))
                .then(byId("activate", this::activate))
                .then(byId("deactivate", this::deactivate))
                .then(byId("info", this::info))
                .then(Commands.literal("remove").then(idArgument().executes(ctx -> run(ctx, this::remove))))
                .then(Commands.literal("list").executes(this::list))
                .then(Commands.literal("locate").executes(this::locate))
                .then(schedule());
    }

    // ---- unlock schedule (alpha.42a.2) -----------------------------------------------------------------------

    private LiteralArgumentBuilder<CommandSourceStack> schedule() {
        return Commands.literal("schedule").executes(ctx -> showSchedule(ctx.getSource().getSender()))
                .then(Commands.literal("set-open")
                        .then(Commands.argument("when", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                                .suggests((c, b) -> {
                                    b.suggest("now");
                                    b.suggest("clear");
                                    return b.buildFuture();
                                })
                                .executes(this::setOpen)))
                .then(Commands.literal("shift")
                        .then(Commands.argument("days", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(-365, 365))
                                .executes(this::shift)))
                .then(groupOverride("unlock", de.lamamc.sift.core.portal.PortalSchedule.Override.UNLOCKED))
                .then(groupOverride("lock", de.lamamc.sift.core.portal.PortalSchedule.Override.LOCKED))
                .then(groupOverride("auto", de.lamamc.sift.core.portal.PortalSchedule.Override.NONE));
    }

    private LiteralArgumentBuilder<CommandSourceStack> groupOverride(String name, de.lamamc.sift.core.portal.PortalSchedule.Override override) {
        return Commands.literal(name).then(Commands.argument("group", com.mojang.brigadier.arguments.StringArgumentType.word())
                .suggests((c, b) -> {
                    for (var g : de.lamamc.sift.core.portal.PortalSchedule.Group.values()) {
                        b.suggest(g.key());
                    }
                    return b.buildFuture();
                })
                .executes(ctx -> {
                    var unlocks = portals.unlocks();
                    var sender = ctx.getSource().getSender();
                    var group = de.lamamc.sift.core.portal.PortalSchedule.Group.of(
                            com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "group"));
                    if (unlocks == null || group == null) {
                        sender.sendRichMessage(unlocks == null ? "<red>Die Staffel ist aus (portals.unlock-schedule.enabled)."
                                : "<red>Unbekannte Gruppe (end, ancient-city, nether, overworld).");
                        return 0;
                    }
                    unlocks.override(group, override);
                    return showSchedule(sender);
                }));
    }

    private int setOpen(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        var unlocks = portals.unlocks();
        var sender = ctx.getSource().getSender();
        if (unlocks == null) {
            sender.sendRichMessage("<red>Die Staffel ist aus (portals.unlock-schedule.enabled).");
            return 0;
        }
        String when = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "when").trim();
        if (when.equalsIgnoreCase("clear")) {
            unlocks.setOpenedAt(null);
        } else {
            Long at = when.equalsIgnoreCase("now") ? Long.valueOf(System.currentTimeMillis())
                    : de.lamamc.sift.core.access.SiftAccess.parseDate(when, unlocks.zone());
            if (at == null) {
                sender.sendRichMessage("<red>Datum nicht lesbar. Beispiel: 2026-12-01T18:00, now oder clear.");
                return 0;
            }
            unlocks.setOpenedAt(at);
        }
        return showSchedule(sender);
    }

    private int shift(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        var unlocks = portals.unlocks();
        var sender = ctx.getSource().getSender();
        Long opened = unlocks == null ? null : unlocks.openedAt();
        if (opened == null) {
            sender.sendRichMessage("<red>" + (unlocks == null ? "Die Staffel ist aus." : "Tag 0 ist noch unbekannt; zuerst set-open."));
            return 0;
        }
        double days = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "days");
        unlocks.setOpenedAt(opened + Math.round(days * 86_400_000L));
        return showSchedule(sender);
    }

    private int showSchedule(CommandSender sender) {
        var unlocks = portals.unlocks();
        if (unlocks == null) {
            sender.sendRichMessage("<gray>Gestaffelte Freischaltung: aus (portals.unlock-schedule.enabled).");
            return 1;
        }
        Long opened = unlocks.openedAt();
        sender.sendRichMessage("<gold>Freischaltung der Portale</gold> <gray>(Tag 0: " + (opened == null ? "noch unbekannt, die Sift ist nicht offen"
                : de.lamamc.sift.core.access.SiftAccess.format(opened, unlocks.zone())) + ")");
        var overrides = unlocks.overrides();
        for (var g : de.lamamc.sift.core.portal.PortalSchedule.Group.values()) {
            var status = unlocks.status(g);
            String when = status.at() != null ? de.lamamc.sift.core.access.SiftAccess.format(status.at(), unlocks.zone()) : "–";
            var o = overrides.getOrDefault(g, de.lamamc.sift.core.portal.PortalSchedule.Override.NONE);
            sender.sendRichMessage("<gray>  <white>" + g.key() + "</white>: Tag " + trim(unlocks.settings().days(g)) + ", ab " + when + " – "
                    + (status.unlocked() ? "<green>frei</green>" : "<red>versiegelt</red>")
                    + (o != de.lamamc.sift.core.portal.PortalSchedule.Override.NONE ? " <yellow>(per Befehl: " + o + ")</yellow>" : ""));
        }
        sender.sendRichMessage("<gray>  sift_exit (Haupt-Portal in der Sift): nie versiegelt");
        return 1;
    }

    private static String trim(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    /** "name" acts on the nearest portal (64 blocks), "name <id>" on that one. */
    private LiteralArgumentBuilder<CommandSourceStack> byId(String name, BiFunction<CommandSender, Target, Integer> action) {
        return Commands.literal(name)
                .executes(ctx -> nearest(ctx).map(t -> action.apply(ctx.getSource().getSender(), t)).orElseGet(() -> none(ctx)))
                .then(idArgument().executes(ctx -> run(ctx, action)));
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> idArgument() {
        return Commands.argument("id", StringArgumentType.word()).suggests((ctx, builder) -> {
            portals.registry().all(world(ctx)).forEach(p -> builder.suggest(p.id()));
            return builder.buildFuture();
        });
    }

    private record Target(World world, SiftPortal portal) {
    }

    private int run(CommandContext<CommandSourceStack> ctx, BiFunction<CommandSender, Target, Integer> action) {
        World world = world(ctx);
        String id = StringArgumentType.getString(ctx, "id");
        Optional<SiftPortal> portal = portals.registry().get(world, id);
        if (portal.isEmpty()) {
            ctx.getSource().getSender().sendRichMessage("<red>Kein Portal „" + id + "“ in " + world.getKey() + ".");
            return 0;
        }
        return action.apply(ctx.getSource().getSender(), new Target(world, portal.get()));
    }

    private static World world(CommandContext<CommandSourceStack> ctx) {
        return ctx.getSource().getLocation().getWorld();
    }

    private Optional<Target> nearest(CommandContext<CommandSourceStack> ctx) {
        Location here = ctx.getSource().getLocation();
        return portals.registry().all(here.getWorld()).stream()
                .filter(p -> distance(p, here) <= 64)
                .min(Comparator.comparingDouble(p -> distance(p, here)))
                .map(p -> new Target(here.getWorld(), p));
    }

    private static double distance(SiftPortal portal, Location here) {
        double[] c = portal.frame().bottomCenter();
        return Math.sqrt(Math.pow(c[0] - here.getX(), 2) + Math.pow(c[1] - here.getY(), 2) + Math.pow(c[2] - here.getZ(), 2));
    }

    private static int none(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().getSender().sendRichMessage("<red>Kein Portal im Umkreis von 64 Blöcken. <gray>/sift portal list");
        return 0;
    }

    private int create(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CommandSender sender = ctx.getSource().getSender();
        World world = world(ctx);
        if (SiftWorlds.isSift(world)) {
            sender.sendRichMessage("<red>In der Sift gibt es nur das Haupt-Portal als Ausgang.");
            return 0;
        }
        BlockPosition pos = ctx.getArgument("pos", BlockPositionResolver.class).resolve(ctx.getSource());
        Optional<PortalFrame> frame = scanAround(world, pos.blockX(), pos.blockY(), pos.blockZ());
        if (frame.isEmpty()) {
            sender.sendRichMessage("<red>Dort ist kein Rahmen aus Verstärktem Tiefenschiefer (3–23 Blöcke, Innenraum frei).");
            return 0;
        }
        PortalFrame f = frame.get();
        if (portals.registry().all(world).stream().anyMatch(p -> p.frame().equals(f))) {
            sender.sendRichMessage("<red>Dieser Rahmen ist schon ein Portal.");
            return 0;
        }
        List<int[]> found = consolesNear(world, f);
        boolean awake = !found.isEmpty() && found.stream().allMatch(c ->
                consoles.mode(world.getBlockAt(c[0], c[1], c[2])) == SonorousConsoles.Mode.NOTE);
        SiftPortal portal = new SiftPortal(portals.registry().newId(world, "portal"), SiftPortal.Kind.ENTRANCE, f,
                awake ? PortalState.UNLOCKED : PortalState.LOCKED, found);
        portals.registry().put(world, portal);
        sender.sendRichMessage("<green>Portal <white>" + portal.id() + "</white> angelegt: " + f.width() + " × " + f.height()
                + ", " + found.size() + " Konsolen, Zustand " + portal.state() + ".");
        return Command.SINGLE_SUCCESS;
    }

    /** "x z x z …": registers the portals of generated Ancient Cities that are missing in the list, one after the other. */
    private int registerCities(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        if (cities == null) {
            sender.sendRichMessage("<red>Portale in Antiken Städten sind aus (portals.ancient-city.enabled).");
            return 0;
        }
        List<Integer> numbers = new ArrayList<>();
        try {
            for (String part : StringArgumentType.getString(ctx, "positions").trim().split("[ ,]+")) {
                numbers.add(Integer.parseInt(part));
            }
        } catch (NumberFormatException e) {
            numbers.clear();
        }
        if (numbers.isEmpty() || numbers.size() % 2 != 0) {
            sender.sendRichMessage("<red>Bitte Paare aus X und Z angeben, zum Beispiel: <gray>-1137 379 3239 2052");
            return 0;
        }
        World world = Bukkit.getWorlds().getFirst();
        CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
        for (int i = 0; i < numbers.size(); i += 2) {
            int x = numbers.get(i);
            int z = numbers.get(i + 1);
            chain = chain.thenCompose(done -> cities.registerAt(world, x, z)).handle((result, error) -> {
                sender.sendRichMessage("<gray>Antike Stadt bei <white>" + x + " " + z + "</white>: " + (error != null
                        ? "<red>Fehler (" + error.getMessage() + ")" : switch (result) {
                            case REGISTERED -> "<green>Portal angemeldet";
                            case KNOWN -> "<green>war schon angemeldet";
                            case NO_CONSOLES -> "<red>keine 8 Konsolen im Umkreis von 24 Blöcken";
                            case NO_FRAME -> "<red>Konsolen da, aber kein Rahmen gefunden";
                        }));
                return null;
            });
        }
        return numbers.size() / 2;
    }

    /** The frame through this block or one of the frame blocks next to it (the scan starts low and at the sides). */
    private static Optional<PortalFrame> scanAround(World world, int x, int y, int z) {
        PortalFrame.Grid grid = new PortalFrame.Grid() {
            @Override
            public boolean isFrame(int bx, int by, int bz) {
                return world.getBlockAt(bx, by, bz).getType() == Material.REINFORCED_DEEPSLATE;
            }

            @Override
            public boolean isOpen(int bx, int by, int bz) {
                return PortalSurface.isOpenInterior(world.getBlockAt(bx, by, bz));
            }
        };
        for (int dy = 0; dy >= -24; dy--) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (grid.isFrame(x + dx, y + dy, z + dz)) {
                        Optional<PortalFrame> frame = PortalFrame.scan(grid, x + dx, y + dy, z + dz);
                        if (frame.isPresent()) {
                            return frame;
                        }
                    }
                }
            }
        }
        return Optional.empty();
    }

    /** Sonorous deepslate within the frame radius of the frame. */
    private List<int[]> consolesNear(World world, PortalFrame f) {
        int maxX = f.minX() + (f.axis() == PortalFrame.Axis.X ? f.width() - 1 : 0);
        int maxZ = f.minZ() + (f.axis() == PortalFrame.Axis.Z ? f.width() - 1 : 0);
        List<int[]> found = new ArrayList<>();
        for (int x = f.minX() - frameRadius; x <= maxX + frameRadius; x++) {
            for (int y = f.minY() - frameRadius; y <= f.minY() + f.height() - 1 + frameRadius; y++) {
                for (int z = f.minZ() - frameRadius; z <= maxZ + frameRadius; z++) {
                    if (y >= world.getMinHeight() && y < world.getMaxHeight()
                            && consoles.mode(world.getBlockAt(x, y, z)) != SonorousConsoles.Mode.NONE) {
                        found.add(new int[] {x, y, z});
                    }
                }
            }
        }
        return found;
    }

    /** Back to sleep (consoles in horn mode, surface closed): for portals woken or opened in play tests. */
    private int lock(CommandSender sender, Target target) {
        if (target.portal().kind() == SiftPortal.Kind.SIFT_EXIT) {
            sender.sendRichMessage("<red>Das Haupt-Portal der Sift bleibt immer offen (sonst kommt niemand zurück).");
            return 0;
        }
        PortalState before = target.portal().state();
        if (before == PortalState.OPEN) {
            portals.surface().close(target.world(), target.portal());
        }
        consoles.lock(target.world(), target.portal());
        sender.sendRichMessage("<green>Portal <white>" + target.portal().id() + "</white> schläft wieder (vorher " + before
                + "). Der passende Schlüssel öffnet es.");
        return Command.SINGLE_SUCCESS;
    }

    private int activate(CommandSender sender, Target target) {
        if (target.portal().state() == PortalState.OPEN) {
            portals.surface().repair(target.world(), target.portal());
            sender.sendRichMessage("<gray>Portal <white>" + target.portal().id() + "</white> war schon offen; Fläche erneuert.");
            return Command.SINGLE_SUCCESS;
        }
        consoles.activate(target.world(), target.portal(), null);
        sender.sendRichMessage("<green>Portal <white>" + target.portal().id() + "</white> öffnet sich (wie mit dem Schlüssel).");
        return Command.SINGLE_SUCCESS;
    }

    private int deactivate(CommandSender sender, Target target) {
        if (target.portal().kind() == SiftPortal.Kind.SIFT_EXIT) {
            sender.sendRichMessage("<red>Das Haupt-Portal der Sift bleibt immer offen (sonst kommt niemand zurück).");
            return 0;
        }
        portals.close(target.world(), target.portal());
        sender.sendRichMessage("<green>Portal <white>" + target.portal().id() + "</white> geschlossen.");
        return Command.SINGLE_SUCCESS;
    }

    private int remove(CommandSender sender, Target target) {
        if (target.portal().kind() == SiftPortal.Kind.SIFT_EXIT) {
            sender.sendRichMessage("<red>Das Haupt-Portal der Sift lässt sich nicht entfernen.");
            return 0;
        }
        if (target.portal().state() == PortalState.OPEN) {
            portals.surface().close(target.world(), target.portal());
        }
        portals.registry().remove(target.world(), target.portal().id());
        sender.sendRichMessage("<green>Portal <white>" + target.portal().id() + "</white> entfernt (Blöcke bleiben stehen).");
        return Command.SINGLE_SUCCESS;
    }

    private int info(CommandSender sender, Target target) {
        SiftPortal p = target.portal();
        double[] c = p.frame().bottomCenter();
        long awake = p.consoles().stream()
                .filter(k -> consoles.mode(target.world().getBlockAt(k[0], k[1], k[2])) == SonorousConsoles.Mode.NOTE).count();
        sender.sendRichMessage("<gray>Portal <white>" + p.id() + "</white> in " + target.world().getKey() + ": "
                + (p.kind() == SiftPortal.Kind.SIFT_EXIT ? "Ausgang der Sift"
                : p.kind() == SiftPortal.Kind.ANCIENT_CITY ? "Eingang in die Sift (Antike Stadt)" : "Eingang in die Sift") + ", Zustand <white>"
                + p.state() + "</white>, Rahmen " + p.frame().width() + " × " + p.frame().height() + " (" + p.frame().axis()
                + ") bei " + (int) Math.floor(c[0]) + " " + (int) c[1] + " " + (int) Math.floor(c[2]) + ", Konsolen "
                + awake + "/" + p.consoles().size() + " wach.");
        var unlocks = portals.unlocks();
        var group = PortalUnlocks.group(p, target.world());
        if (unlocks != null && group != null) {
            var status = unlocks.status(group);
            sender.sendRichMessage("<gray>  Gruppe <white>" + group.key() + "</white>: " + (status.unlocked() ? "<green>frei</green>"
                    : "<red>" + unlocks.sealedText(status) + "</red>"));
        }
        // sound numbers of the note blocks on the consoles, in the stored order (for tests)
        StringBuilder sounds = new StringBuilder();
        for (int[] k : p.consoles()) {
            Block note = target.world().getBlockAt(k[0], k[1] + 1, k[2]);
            sounds.append(sounds.isEmpty() ? "" : "  ").append(k[0]).append(' ').append(k[1] + 1).append(' ').append(k[2]).append(": ")
                    .append(note.getType() == Material.NOTE_BLOCK ? "<white>" + SonorousConsoles.sound(note) + "</white>" : "<red>kein Notenblock</red>");
        }
        if (!p.consoles().isEmpty()) {
            sender.sendRichMessage("<gray>Klänge der Konsolen: " + sounds);
        }
        if (p.kind() != SiftPortal.Kind.SIFT_EXIT) {
            String key = consoles.keyFor(target.world(), p);
            sender.sendRichMessage("<gray>Schlüssel: <white>" + (key == null ? "keiner eingestellt" : key) + "</white>");
        }
        return Command.SINGLE_SUCCESS;
    }

    /** The nearest shrine site of this world (computed, also where nothing is generated yet); the main portal in the Sift. */
    private int locate(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        Location here = ctx.getSource().getLocation();
        World world = here.getWorld();
        Location target;
        if (SiftWorlds.isSift(world)) {
            target = de.lamamc.sift.world.MainPortalBuilder.anchor(world);
        } else {
            de.lamamc.sift.core.portal.PortalSites worldSites = sites.apply(world);
            var site = worldSites == null ? null : worldSites.nearest(world.getSeed(), here.getX(), here.getZ(), 64);
            // the height is known once the shrine is generated; before that the teleport keeps the current height
            Optional<SiftPortal> built = site == null ? Optional.empty()
                    : portals.registry().get(world, "shrine-" + site.chunkX() + "-" + site.chunkZ());
            target = site == null ? null : built.map(p -> {
                double[] c = p.frame().bottomCenter();
                return new Location(world, c[0], c[1], c[2] - 3);
            }).orElse(new Location(world, site.blockX(), Double.NaN, site.blockZ()));
        }
        if (target == null) {
            sender.sendRichMessage("<red>In dieser Welt gibt es keine Portal-Schreine.");
            return 0;
        }
        int distance = (int) Math.round(Math.hypot(target.getX() - here.getX(), target.getZ() - here.getZ()));
        String y = Double.isNaN(target.getY()) ? "~" : String.valueOf(target.getBlockY());
        String pos = target.getBlockX() + " " + y + " " + target.getBlockZ();
        sender.sendRichMessage("<gray>Nächstes Portal: <click:run_command:'/execute in " + world.getKey() + " run tp @s " + pos
                + "'><aqua>[" + pos + "]</aqua></click> <gray>(" + distance + " Blöcke" + (y.equals("~") ? ", noch nicht generiert" : "")
                + ")");
        return Command.SINGLE_SUCCESS;
    }

    private int list(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        int count = 0;
        for (World world : Bukkit.getWorlds()) {
            for (SiftPortal p : portals.registry().all(world)) {
                double[] c = p.frame().bottomCenter();
                String pos = (int) Math.floor(c[0]) + " " + (int) c[1] + " " + (int) Math.floor(c[2]);
                sender.sendRichMessage("  <white>" + p.id() + "</white> <gray>" + world.getKey() + " " + p.state() + "</gray> "
                        + "<click:run_command:'/execute in " + world.getKey() + " run tp @s " + pos + "'><aqua>[" + pos + "]</aqua></click>");
                count++;
            }
        }
        sender.sendRichMessage("<gray>" + count + " Portale.");
        return Command.SINGLE_SUCCESS;
    }
}
