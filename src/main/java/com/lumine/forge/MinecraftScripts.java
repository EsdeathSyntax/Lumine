package com.lumine.forge;

import com.lumine.api.BindingRegistry;
import com.lumine.bindings.HazardBindings;
import com.lumine.bindings.ItemBindings;
import com.lumine.bindings.PlatformBindings;
import com.lumine.compat.CompatibilityLoader;
import com.lumine.compat.view.RecipeViewerBindings;
import com.lumine.content.ContentProperties;
import com.lumine.content.ContentRegistry;
import com.lumine.content.LanguageGenerator;
import com.lumine.content.VanillaRecipes;
import com.lumine.events.ItemEvents;
import com.lumine.runtime.ScriptDebugger;
import com.lumine.runtime.ScriptFiles;
import com.lumine.runtime.VM;
import com.mojang.brigadier.Command;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

// Loads all scripts.

public final class MinecraftScripts {

    private final ScriptFiles files;
    private final BindingRegistry bindings;

    private final ContentRegistry content = new ContentRegistry();

    private List<Script> serverScripts = List.of();

    private MinecraftServer server;

    private long tick;
    private long sequence;

    private boolean dispatching;
    private boolean reloading;

    MinecraftScripts(Path root, BindingRegistry bindings) {
        this.bindings = bindings;

        try {
            files = new ScriptFiles(root);
        } catch (IOException e) {
            throw new IllegalStateException(
                "Cannot initialize Lumine directories",
                e
            );
        }

        MinecraftForge.EVENT_BUS.register(new ItemEvents(this::emit));
    }

    private record Script(String name, Host host, VM vm) {}

    private record Context(
        String token,
        ServerPlayer player,
        Consumer<Boolean> cancel
    ) {}

    void loadStartupScripts() {
        try (
            var debug = ScriptDebugger.begin(
                "Startup",
                "Loading startup scripts"
            )
        ) {
            try {
                var paths = files.entries("startup");

                debug.info("Discovered " + paths.size() + " startup scripts");

                for (Path path : paths) {
                    String name = path.getFileName().toString();

                    try (var execution = debug.script(name)) {
                        try {
                            Host host = new Host(name, true);

                            try (VM vm = new VM(host, "startup")) {
                                vm.run("@" + name, files.read(path));

                                if (host.pendingContent != null) {
                                    throw new IllegalStateException(
                                        "Unfinished content registration"
                                    );
                                }
                            }

                            execution.success();
                        } catch (Exception | LinkageError e) {
                            execution.failure(e);
                            throw e;
                        }
                    }
                }

                content.freeze();
                if (FMLEnvironment.dist == Dist.CLIENT) {
                    LanguageGenerator.generate();
                }
                debug.info("Registered items: " + content.getItems().size());

                debug.info("Registered blocks: " + content.getBlocks().size());

                debug.info("Registered fluids: " + content.getFluids().size());

                debug.complete();
            } catch (Exception | LinkageError e) {
                debug.abort(e);

                throw new IllegalStateException("startup scripts failed", e);
            }
        }
    }

    void registerContent(RegisterEvent event) {
        content.register(event);
    }

    public ContentRegistry getContentRegistry() {
        return content;
    }

    @SubscribeEvent
    public void started(ServerStartedEvent event) {
        server = event.getServer();
        tick = 0;

        reload().whenComplete((count, error) -> {
            if (error != null) {
                Lumine.LOGGER.error(
                    "Could not load Lumine server scripts",
                    error
                );
                return;
            }

            Lumine.LOGGER.info("Loaded {} server scripts", count);
        });
    }

    @SubscribeEvent
    public void stopping(ServerStoppingEvent event) {
        CompatibilityLoader.clearEvents();
        CompatibilityLoader.clearRuntime();
        VanillaRecipes.clear();

        closeScripts(serverScripts);

        serverScripts = List.of();
        server = null;
    }

    @SubscribeEvent
    public void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
            Commands.literal("lumine")
                .requires(source -> source.hasPermission(2))
                .then(
                    Commands.literal("reload").executes(context -> {
                        var source = context.getSource();

                        source.sendSuccess(
                            () ->
                                Component.literal(
                                    "[Lumine] Reloading scripts and recipes..."
                                ),
                            false
                        );

                        reload().whenComplete((count, error) -> {
                            if (error != null) {
                                Lumine.LOGGER.error(
                                    "Lumine reload failed",
                                    error
                                );

                                Throwable cause = error;

                                while (
                                    cause.getCause() != null &&
                                    cause.getCause() != cause
                                ) {
                                    cause = cause.getCause();
                                }

                                source.sendFailure(
                                    Component.literal(
                                        "[Lumine] " +
                                            cause.getClass().getSimpleName() +
                                            ": " +
                                            cause.getMessage()
                                    )
                                );

                                return;
                            }

                            source.sendSuccess(
                                () ->
                                    Component.literal(
                                        "[Lumine] Reloaded " +
                                            count +
                                            " scripts and recipes"
                                    ),
                                false
                            );
                        });

                        return Command.SINGLE_SUCCESS;
                    })
                )
        );
    }

    private CompletableFuture<Integer> reload() {
        if (server == null) {
            return CompletableFuture.failedFuture(
                new IllegalStateException("Server unavailable")
            );
        }

        if (!server.isSameThread()) {
            return CompletableFuture.failedFuture(
                new IllegalStateException(
                    "Reload must run on the server thread"
                )
            );
        }

        if (dispatching || reloading) {
            return CompletableFuture.failedFuture(
                new IllegalStateException("Lumine runtime is busy")
            );
        }

        reloading = true;

        MinecraftServer currentServer = server;
        List<Script> next = new ArrayList<>();

        try {
            CompatibilityLoader.beginReload();
            VanillaRecipes.begin();

            for (Path path : files.entries("server")) {
                String name = path.getFileName().toString();

                Host host = new Host(name, false);
                VM vm = new VM(host, "server");

                next.add(new Script(name, host, vm));

                vm.run("@" + name, files.read(path));
            }

            CompatibilityLoader.prepareReload();
            VanillaRecipes.prepare();

            var repository = currentServer.getPackRepository();

            repository.reload();

            var selectedPacks = new LinkedHashSet<>(
                repository.getSelectedIds()
            );

            if (
                repository
                    .getAvailableIds()
                    .contains("lumine_generated_recipes")
            ) {
                selectedPacks.add("lumine_generated_recipes");
            }

            selectedPacks.add(VanillaRecipes.PACK_ID);
            CompletableFuture<Integer> result = new CompletableFuture<>();

            currentServer
                .reloadResources(selectedPacks)
                .whenCompleteAsync((unused, error) -> {
                    try {
                        if (error != null) {
                            VanillaRecipes.abort();
                            CompatibilityLoader.abortReload();
                            closeScripts(next);

                            result.completeExceptionally(error);
                            return;
                        }

                        CompatibilityLoader.commitReload();
                        VanillaRecipes.commit();

                        List<Script> old = serverScripts;

                        serverScripts = List.copyOf(next);

                        closeScripts(old);

                        emit("server.loaded", null, Map.of(), null);

                        result.complete(next.size());
                    } catch (RuntimeException | LinkageError e) {
                        result.completeExceptionally(e);
                    } finally {
                        reloading = false;
                    }
                }, currentServer);

            return result;
        } catch (IOException | RuntimeException | LinkageError e) {
            VanillaRecipes.abort();
            CompatibilityLoader.abortReload();

            closeScripts(next);

            reloading = false;

            return CompletableFuture.failedFuture(e);
        }
    }

    private void closeScripts(List<Script> scripts) {
        for (Script script : scripts) script.vm().close();
    }

    @SubscribeEvent
    public void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || server == null) return;
        tick++;

        CompatibilityLoader.drain((e, f) -> emit(e, null, f, null));
        emit("server.tick", null, Map.of(), null);
    }

    @SubscribeEvent
    public void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) emit(
            "player.loggedIn",
            player,
            Map.of(),
            null
        );
    }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) emit(
            "player.loggedOut",
            player,
            Map.of(),
            null
        );
    }

    @SubscribeEvent
    public void blockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) return;
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(
            event.getState().getBlock()
        );
        if (id == null) return;
        var pos = event.getPos();
        emit(
            "block.broken",
            player,
            Map.of(
                "blockId",
                id.toString(),
                "x",
                Integer.toString(pos.getX()),
                "y",
                Integer.toString(pos.getY()),
                "z",
                Integer.toString(pos.getZ())
            ),
            event::setCanceled
        );
    }

    private void emit(
        String event,
        ServerPlayer player,
        Map<String, String> extra,
        Consumer<Boolean> cancel
    ) {
        if (server == null || !server.isSameThread() || dispatching) return;
        dispatching = true;
        try {
            Map<String, String> data = new HashMap<>(extra);
            data.put("token", Long.toString(++sequence));
            data.put("tick", Long.toString(tick));
            if (player != null) {
                data.put("playerName", player.getGameProfile().getName());
                data.put("playerUuid", player.getUUID().toString());
                data.put(
                    "dimension",
                    player.level().dimension().location().toString()
                );
            }
            for (Script script : serverScripts) {
                if (script.host().disabled) continue;
                script.host().active = new Context(
                    data.get("token"),
                    player,
                    cancel
                );
                try {
                    script.vm().emit(event, data);
                } catch (RuntimeException e) {
                    script.host().disabled = true;
                    Lumine.LOGGER.error(
                        "[{}] {} failed; script disabled until reload: {}",
                        script.name(),
                        event,
                        e.getMessage()
                    );
                } finally {
                    script.host().active = null;
                }
            }
        } finally {
            dispatching = false;
        }
    }

    private final class Host implements VM.Host {

        private final String name;
        private final boolean startup;

        private ContentRegistry.Definition pendingContent;

        private Context active;
        private boolean disabled;

        Host(String name, boolean startup) {
            this.name = name;
            this.startup = startup;
        }

        private void requireStartup() {
            if (!startup) {
                throw new IllegalStateException(
                    "Content registration is only available " +
                        "in startup scripts"
                );
            }
        }

        private ContentRegistry.Definition requirePending(
            String kind,
            String id
        ) {
            requireStartup();

            if (pendingContent == null) {
                throw new IllegalStateException(
                    "No active content registration"
                );
            }

            if (
                !pendingContent.kind().equals(kind) ||
                !pendingContent.id().toString().equals(id)
            ) {
                throw new IllegalStateException(
                    "Content registration mismatch"
                );
            }
            return pendingContent;
        }

        @Override
        public String call(String op, String[] args) throws Exception {
            if (op.equals("mods.loaded")) {
                if (args.length != 1) {
                    throw new IllegalArgumentException(
                        "Expected a mod identifier"
                    );
                }

                return Boolean.toString(
                    CompatibilityLoader.isAvailable(args[0])
                );
            }

            if (op.startsWith("recipes.")) {
                if (startup) throw new IllegalStateException(
                    "Recipes require server scripts"
                );
                return VanillaRecipes.call(op, args);
            }

            if (op.startsWith("item.")) {
                return ItemBindings.call(op, args);
            }

            if (op.startsWith("view.")) {
                return CompatibilityLoader.call(op, args, startup);
            }

            if (op.startsWith("gtceu.")) {
                return CompatibilityLoader.call(op, args, startup);
            }

            if (op.startsWith("hazard.")) {
                return HazardBindings.call(op, args);
            }

            if (MinecraftScripts.this.bindings.contains(op)) {
                return MinecraftScripts.this.bindings.invoke(op, args);
            }

            switch (op) {
                case "debug.enabled" -> {
                    return Boolean.toString(ScriptDebugger.isEnabled());
                }
                case "debug.log" -> {
                    expect(args, 1);

                    if (ScriptDebugger.isEnabled()) {
                        Lumine.LOGGER.info(
                            "[Lumine/Debug/{}] {}",
                            name,
                            args[0]
                        );
                    }

                    return "";
                }
                case "log", "warn" -> {
                    expect(args, 1);
                    String message =
                        args[0].length() > 4096
                            ? args[0].substring(0, 4096) + "…"
                            : args[0];
                    if (op.equals("log")) Lumine.LOGGER.info(
                        "[{}] {}",
                        name,
                        message
                    );
                    else Lumine.LOGGER.warn("[{}] {}", name, message);
                }
                case "module.read" -> {
                    expect(args, 1);
                    return files.module(args[0]);
                }
                case "content.begin" -> {
                    expect(args, 2);
                    requireStartup();

                    if (pendingContent != null) {
                        throw new IllegalStateException(
                            "Another content registration is active"
                        );
                    }

                    pendingContent = content.begin(args[0], args[1]);
                }
                case "content.property" -> {
                    expect(args, 5);

                    ContentRegistry.Definition definition = requirePending(
                        args[0],
                        args[1]
                    );

                    if (args[2].length() > 256) {
                        throw new IllegalArgumentException(
                            "Property name is too long"
                        );
                    }

                    definition.properties().set(args[2], args[3], args[4]);
                }
                case "content.finish" -> {
                    expect(args, 2);

                    ContentRegistry.Definition definition = requirePending(
                        args[0],
                        args[1]
                    );

                    content.finish(definition);

                    switch (definition.kind()) {
                        case "item" -> LanguageGenerator.item(
                            definition.id(),
                            definition.properties()
                        );
                        case "block" -> LanguageGenerator.block(
                            definition.id(),
                            definition.properties()
                        );
                        case "fluid" -> LanguageGenerator.fluid(
                            definition.id(),
                            definition.properties()
                        );
                    }

                    pendingContent = null;
                }
                case "content.abort" -> {
                    expect(args, 0);
                    requireStartup();

                    pendingContent = null;
                }
                case "registry.item" -> {
                    expect(args, 2);
                    requireStartup();

                    if (pendingContent != null) {
                        throw new IllegalStateException(
                            "Another content registration is active"
                        );
                    }

                    ContentRegistry.Definition definition = content.begin(
                        "item",
                        args[0]
                    );

                    int stackSize = range(args[1], 1, 64);

                    definition
                        .properties()
                        .set(
                            "maxStackSize",
                            "number",
                            Integer.toString(stackSize)
                        );

                    content.finish(definition);
                }
                case "player.message" -> {
                    expect(args, 2);
                    if (
                        args[1].length() > 1024
                    ) throw new IllegalArgumentException("Message too long");
                    player(args[0]).sendSystemMessage(
                        Component.literal(args[1])
                    );
                }
                case "player.give" -> {
                    expect(args, 3);
                    ServerPlayer player = player(args[0]);
                    ResourceLocation id = ResourceLocation.tryParse(args[1]);
                    if (
                        id == null ||
                        !ForgeRegistries.ITEMS.containsKey(id) ||
                        id.equals(ResourceLocation.tryBuild("minecraft", "air"))
                    ) throw new IllegalArgumentException(
                        "Unknown item: " + args[1]
                    );
                    Item item = ForgeRegistries.ITEMS.getValue(id);
                    int count = range(args[2], 1, 64);
                    while (count > 0) {
                        int amount = Math.min(count, item.getMaxStackSize());
                        ItemStack stack = new ItemStack(item, amount);
                        player.getInventory().add(stack);
                        if (!stack.isEmpty()) player.drop(stack, false);
                        count -= amount;
                    }
                }
                case "event.cancel" -> {
                    expect(args, 1);
                    Context ctx = context(args[0]);
                    if (ctx.cancel() == null) throw new IllegalStateException(
                        "This event is not cancellable"
                    );
                    ctx.cancel().accept(true);
                }
                default -> throw new IllegalArgumentException(
                    "Unknown host operation: " + op
                );
            }
            return "";
        }

        private Context context(String token) {
            if (
                active == null || !active.token().equals(token)
            ) throw new IllegalStateException("Event context expired");
            return active;
        }

        private ServerPlayer player(String token) {
            ServerPlayer player = context(token).player();
            if (player == null) throw new IllegalStateException(
                "No player in this event"
            );
            return player;
        }

        private void expect(String[] args, int amount) {
            if (args.length != amount) throw new IllegalArgumentException(
                "Wrong argument count"
            );
        }

        private int range(String value, int min, int max) {
            int number = Integer.parseInt(value);
            if (
                number < min || number > max
            ) throw new IllegalArgumentException(
                "Expected integer " + min + "–" + max
            );
            return number;
        }
    }
}
