package com.lumine.forge.client;

import com.lumine.bindings.client.*;
import com.lumine.compat.CompatibilityLoader;
import com.lumine.forge.Lumine;
import com.lumine.runtime.ScriptDebugger;
import com.lumine.runtime.ScriptFiles;
import com.lumine.runtime.VM;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class ClientHost implements VM.Host {

    private final ScriptFiles files;
    private final String name;
    private final List<ClientScripts.Definition> definitions;
    private boolean loading = true;
    boolean disabled;
    private String event, token;
    public List<Component> tooltip;
    public GuiGraphics graphics;
    private int actions;

    ClientHost(
        ScriptFiles files,
        String name,
        List<ClientScripts.Definition> definitions
    ) {
        this.files = files;
        this.name = name;
        this.definitions = definitions;
    }

    void finishLoading() {
        loading = false;
    }

    void begin(String event, String token) {
        this.event = event;
        this.token = token;
        actions = 0;
    }

    void end() {
        event = token = null;
        tooltip = null;
        graphics = null;
    }

    public void require(String expected, String supplied) {
        if (
            !expected.equals(event) || !Objects.equals(token, supplied)
        ) throw new IllegalStateException("Expired or invalid client event");
        if (++actions > 128) throw new IllegalStateException(
            "Client event operation limit"
        );
    }

    public static void expect(String[] args, int n) {
        if (args.length != n) throw new IllegalArgumentException(
            "Expected " + n + " arguments"
        );
    }

    @Override
    public String call(String op, String[] args) throws Exception {
        switch (op) {
            case "mods.loaded" -> {
                return CompatibilityLoader.isAvailable(args[0])
                    ? "true"
                    : "false";
            }
            case "debug.enabled" -> {
                return Boolean.toString(ScriptDebugger.isEnabled());
            }
            case "debug.log" -> {
                expect(args, 1);

                if (ScriptDebugger.isEnabled()) {
                    Lumine.LOGGER.info("[Lumine/Debug/{}] {}", name, args[0]);
                }

                return "";
            }
            case "log", "warn" -> {
                expect(args, 1);
                String msg = args[0].substring(
                    0,
                    Math.min(4096, args[0].length())
                );
                if (op.equals("log")) Lumine.LOGGER.info("[{}] {}", name, msg);
                else Lumine.LOGGER.warn("[{}] {}", name, msg);
            }
            case "module.read" -> {
                expect(args, 1);
                return files.module(args[0]);
            }
            case "client.tooltip.add" -> TooltipBindings.add(this, args);
            case "client.render.text" -> RenderBindings.text(this, args);
            case "client.render.fill" -> RenderBindings.fill(this, args);
            case "client.screen.name" -> {
                expect(args, 0);
                return ScreenBindings.name();
            }
            case "client.key.down" -> {
                return KeybindBindings.down(args);
            }
            case "view.hideRecipe" -> {
                if (!loading) {
                    throw new IllegalStateException(
                        "Viewer definitions must be declared at script load"
                    );
                }

                expect(args, 1);

                if (
                    ResourceLocation.tryParse(args[0]) == null ||
                    args[0].isBlank()
                ) {
                    throw new IllegalArgumentException(
                        "Invalid recipe ID: " + args[0]
                    );
                }

                if (definitions.size() >= 4096) {
                    throw new IllegalStateException(
                        "Too many viewer definitions"
                    );
                }

                definitions.add(
                    new ClientScripts.Definition(op, List.of(args))
                );

                return "";
            }
            case "view.removeAndHide", "view.hideItem" -> {
                if (!loading) {
                    throw new IllegalStateException(
                        "Viewer definitions must be declared at script load"
                    );
                }

                if (args.length < 1 || args.length > 3) {
                    throw new IllegalArgumentException(
                        "Expected selector, optional NBT and optional inversion"
                    );
                }

                String selector = args[0];

                String id = selector.startsWith("#")
                    ? selector.substring(1)
                    : selector;

                if (ResourceLocation.tryParse(id) == null || id.isBlank()) {
                    throw new IllegalArgumentException(
                        "Invalid selector: " + selector
                    );
                }

                if (definitions.size() >= 4096) {
                    throw new IllegalStateException(
                        "Too many viewer definitions"
                    );
                }

                definitions.add(
                    new ClientScripts.Definition(
                        "view.removeAndHide",
                        List.of(
                            selector,
                            args.length >= 2 ? args[1] : "",
                            args.length >= 3 ? args[2] : "false"
                        )
                    )
                );

                return "";
            }
            case "view.addAlias", "view.addInformation" -> {
                if (!loading) throw new IllegalStateException(
                    "Viewer definitions must be declared at script load"
                );
                expect(
                    args,
                    op.equals("view.addAlias") ||
                        op.equals("view.addInformation")
                        ? 2
                        : 1
                );
                String id = args[0];
                if (id.startsWith("#") && !op.equals("view.hideRecipe")) id =
                    id.substring(1);
                if (
                    ResourceLocation.tryParse(id) == null || id.isBlank()
                ) throw new IllegalArgumentException(
                    "Invalid selector: " + args[0]
                );
                if (definitions.size() >= 4096) throw new IllegalStateException(
                    "Too many viewer definitions"
                );
                definitions.add(
                    new ClientScripts.Definition(op, List.of(args))
                );
            }
            default -> throw new IllegalArgumentException(
                "Operation unavailable on client: " + op
            );
        }
        return "";
    }
}
