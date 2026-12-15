package com.lumine.compat.gtceu;

import com.google.gson.*;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.data.chemical.Element;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.event.*;
import com.gregtechceu.gtceu.api.data.chemical.material.info.*;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.*;
import com.gregtechceu.gtceu.api.data.chemical.material.stack.MaterialStack;
import com.gregtechceu.gtceu.api.fluids.FluidBuilder;
import com.gregtechceu.gtceu.api.fluids.FluidState;
import com.gregtechceu.gtceu.api.fluids.store.*;
import com.gregtechceu.gtceu.common.data.GTElements;
import com.lumine.content.LanguageGenerator;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;

final class GTMaterialsBridge {

    private final Map<String, JsonObject> elements = new LinkedHashMap<>(),
        icons = new LinkedHashMap<>(),
        materials = new LinkedHashMap<>(),
        modifications = new LinkedHashMap<>();
    private boolean sealed;

    GTMaterialsBridge(IEventBus bus) {
        bus.addGenericListener(Element.class, this::registerElements);
        bus.addListener(this::registry);
        bus.addListener(this::registerMaterials);
        bus.addListener(this::modifyMaterials);
    }

    synchronized String add(String op, String name, String json) {
        if (sealed) throw bad(
            "Material definitions are frozen; restart Minecraft"
        );
        if (json.length() > 131072) throw bad("Definition too large");
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        Map<String, JsonObject> target;
        String id;
        switch (op) {
            case "gtceu.element" -> {
                target = elements;
                id = simple(name);
                validateElement(o);
            }
            case "gtceu.iconSet" -> {
                target = icons;
                id = simple(name).toLowerCase(Locale.ROOT);
                keys(o, "parent");
                str(o, "parent", "dull");
            }
            case "gtceu.material" -> {
                target = materials;
                id = own(name);
                validateMaterial(o, false);
            }
            case "gtceu.modifyMaterial" -> {
                target = modifications;
                id = reference(name);
                validateMaterial(o, true);
            }
            default -> throw bad("Unknown material operation " + op);
        }
        if (
            target.size() >= 4096 || target.putIfAbsent(id, o) != null
        ) throw bad("Duplicate or excessive definitions: " + id);
        return id;
    }

    private synchronized void registerElements(
        GTCEuAPI.RegisterEvent<String, Element> event
    ) {
        sealed = true;
        elements.forEach((id, o) ->
            withContext(id, () -> {
                if (GTElements.get(id) != null) throw bad(
                    "Element already exists"
                );
                GTElements.createAndRegister(
                    integer(o, "protons", 0, 0, Integer.MAX_VALUE),
                    integer(o, "neutrons", 0, 0, Integer.MAX_VALUE),
                    integer(o, "halfLifeSeconds", -1, -1, Integer.MAX_VALUE),
                    str(o, "decayTo", null),
                    id,
                    required(o, "symbol"),
                    bool(o, "isotope", false)
                );
            })
        );
    }

    private void registry(MaterialRegistryEvent event) {
        sealed = true;
        GTCEuAPI.materialManager.createRegistry("lumine");
    }

    private void registerMaterials(MaterialEvent event) {
        ordered(
            icons,
            o -> List.of(str(o, "parent", "dull").toLowerCase(Locale.ROOT)),
            id -> {
                if (MaterialIconSet.getByName(id) != null) throw bad(
                    "Icon set already exists: " + id
                );
                new MaterialIconSet(
                    id,
                    icon(str(icons.get(id), "parent", "dull"))
                );
            }
        );
        for (Map.Entry<String, JsonObject> entry : materials.entrySet()) {
            for (String dep : dependencies(entry.getValue()))
                if (
                    !materials.containsKey(dep) && lookup(dep) == null
                ) throw bad(
                    "Unknown component " + dep + " in " + entry.getKey()
                );
            if (entry.getValue().has("iconSet")) icon(
                required(entry.getValue(), "iconSet")
            );
            if (entry.getValue().has("flags")) flags(entry.getValue(), "flags");
        }
        ordered(materials, GTMaterialsBridge::dependencies, id ->
            withContext(id, () -> {
                if (lookup(id) != null) throw bad("Material already exists");
                build(id, materials.get(id));
            })
        );
    }

    private void modifyMaterials(PostMaterialEvent event) {
        materials.forEach((id, o) ->
            withContext(id, () -> oreLinks(material(id), o))
        );
        modifications.forEach((id, o) ->
            withContext(id, () -> modify(material(id), o))
        );
    }

    /** Validate the complete internal graph before applying any of its entries. */
    static void ordered(
        Map<String, JsonObject> entries,
        java.util.function.Function<JsonObject, List<String>> dependencies,
        Consumer<String> action
    ) {
        Map<String, Integer> states = new HashMap<>();
        List<String> result = new ArrayList<>();
        for (String id : entries.keySet())
            visit(id, entries, dependencies, states, result);
        result.forEach(action);
    }

    private static void visit(
        String id,
        Map<String, JsonObject> entries,
        java.util.function.Function<JsonObject, List<String>> deps,
        Map<String, Integer> states,
        List<String> result
    ) {
        int state = states.getOrDefault(id, 0);
        if (state == 1) throw bad("Cyclic material/icon dependency at " + id);
        if (state == 2) return;
        states.put(id, 1);
        for (String dep : deps.apply(entries.get(id)))
            if (entries.containsKey(dep)) visit(
                dep,
                entries,
                deps,
                states,
                result
            );
        states.put(id, 2);
        result.add(id);
    }

    private static List<String> dependencies(JsonObject o) {
        List<String> result = new ArrayList<>();
        if (o.has("components")) for (String id : object(
            o,
            "components"
        ).keySet())
            result.add(reference(id));
        return result;
    }

    private static void build(String id, JsonObject o) {
        Material.Builder b = new Material.Builder(
            ResourceLocation.tryParse(id)
        );
        if (o.has("displayName")) b.langValue(required(o, "displayName"));
        if (o.has("color")) b.color(color(o, "color"));
        if (o.has("secondaryColor")) b.secondaryColor(
            color(o, "secondaryColor")
        );
        if (bool(o, "colorAverage", false)) b.colorAverage();
        if (o.has("iconSet")) b.iconSet(icon(required(o, "iconSet")));
        if (o.has("element")) {
            Element element = GTElements.get(required(o, "element"));
            if (element == null) throw bad(
                "Unknown element: " + required(o, "element")
            );
            b.element(element);
        }
        if (o.has("components")) {
            List<MaterialStack> parts = new ArrayList<>();
            JsonObject c = object(o, "components");
            for (String key : c.keySet())
                parts.add(
                    new MaterialStack(
                        material(key),
                        integer(c, key, 1, 1, Integer.MAX_VALUE)
                    )
                );
            b.componentStacks(parts.toArray(MaterialStack[]::new));
        }
        if (o.has("formula")) b.formula(
            required(o, "formula"),
            bool(o, "formatFormula", true)
        );
        for (String key : SOLIDS)
            if (enabled(o, key)) {
                JsonObject p = form(o, key);
                int level = integer(p, "harvestLevel", 2, 0, 100),
                    burn = integer(p, "burnTime", 0, 0, Integer.MAX_VALUE);
                switch (key) {
                    case "dust" -> b.dust(level, burn);
                    case "ingot" -> b.ingot(level, burn);
                    case "gem" -> b.gem(level, burn);
                    case "polymer" -> b.polymer(level, burn);
                    case "wood" -> b.wood(level, burn);
                }
            }
        for (String key : FLUIDS)
            if (enabled(o, key)) {
                JsonObject p = form(o, key);
                FluidBuilder f = fluid(p);
                switch (key) {
                    case "liquid" -> b.liquid(f);
                    case "gas" -> b.gas(f);
                    case "plasma" -> b.plasma(f);
                }
            }
        if (enabled(o, "ore")) {
            JsonObject p = form(o, "ore");
            b.ore(
                integer(p, "oreMultiplier", 1, 1, 10000),
                integer(p, "byproductMultiplier", 1, 1, 10000),
                bool(p, "emissive", false)
            );
        }
        if (o.has("blast")) {
            JsonObject p = object(o, "blast");
            b.blast(x -> {
                x.temp(
                    integer(p, "temperature", 0, 1, Integer.MAX_VALUE),
                    tier(p)
                );
                x.blastStats(override(p, "eut"), override(p, "duration"));
                x.vacuumStats(
                    override(p, "vacuumEUt"),
                    override(p, "vacuumDuration")
                );
                return x;
            });
        }
        if (o.has("wire")) {
            JsonObject p = object(o, "wire");
            b.cableProperties(
                voltage(p),
                amp(p),
                loss(p),
                bool(p, "superconducting", false),
                integer(p, "criticalTemperature", 0, 0, Integer.MAX_VALUE)
            );
        }
        if (o.has("fluidPipe")) {
            JsonObject p = object(o, "fluidPipe");
            b.fluidPipeProperties(
                pipeTemp(p),
                throughput(p),
                bool(p, "gasProof", false),
                bool(p, "acidProof", false),
                bool(p, "cryoProof", false),
                bool(p, "plasmaProof", false)
            );
        }
        if (o.has("itemPipe")) {
            JsonObject p = object(o, "itemPipe");
            b.itemPipeProperties(priority(p), rate(p));
        }
        if (o.has("rotor")) {
            JsonObject p = object(o, "rotor");
            b.rotorStats(power(p), efficiency(p), damage(p), durability(p));
        }
        if (o.has("tool")) b.toolStats(tool(object(o, "tool")));
        if (o.has("flags")) b.flags(flags(o, "flags"));
        Material m = b.buildAndRegister();
        String displayName = Fields.str(o, "displayName", "");

        LanguageGenerator.addRaw(
            m.getResourceLocation().getNamespace(),
            m.getUnlocalizedName(),
            displayName
        );
        if (o.has("displayName")) LanguageGenerator.add(
            m.getResourceLocation(),
            "material",
            required(o, "displayName")
        );
    }

    private static void modify(Material m, JsonObject o) {
        for (String key : SOLIDS)
            if (enabled(o, key)) {
                JsonObject p = form(o, key);
                PropertyKey<?> k = switch (key) {
                    case "dust" -> PropertyKey.DUST;
                    case "ingot" -> PropertyKey.INGOT;
                    case "gem" -> PropertyKey.GEM;
                    case "wood" -> PropertyKey.WOOD;
                    default -> PropertyKey.POLYMER;
                };
                if (!m.hasProperty(k)) {
                    IMaterialProperty prop = switch (key) {
                        case "dust" -> new DustProperty(
                            integer(p, "harvestLevel", 2, 0, 100),
                            integer(p, "burnTime", 0, 0, Integer.MAX_VALUE)
                        );
                        case "ingot" -> new IngotProperty();
                        case "gem" -> new GemProperty();
                        case "wood" -> new WoodProperty();
                        default -> new PolymerProperty();
                    };
                    m.setProperty(k, prop);
                }
                if (m.hasProperty(PropertyKey.DUST)) {
                    DustProperty dust = m.getProperty(PropertyKey.DUST);
                    if (p.has("harvestLevel")) dust.setHarvestLevel(
                        integer(p, "harvestLevel", 2, 0, 100)
                    );
                    if (p.has("burnTime")) dust.setBurnTime(
                        integer(p, "burnTime", 0, 0, Integer.MAX_VALUE)
                    );
                }
            }
        for (String key : FLUIDS)
            if (enabled(o, key)) {
                var storage = switch (key) {
                    case "liquid" -> FluidStorageKeys.LIQUID;
                    case "gas" -> FluidStorageKeys.GAS;
                    default -> FluidStorageKeys.PLASMA;
                };
                FluidBuilder f = fluid(form(o, key)).state(
                    switch (key) {
                        case "liquid" -> FluidState.LIQUID;
                        case "gas" -> FluidState.GAS;
                        default -> FluidState.PLASMA;
                    }
                );
                if (!m.hasProperty(PropertyKey.FLUID)) m.setProperty(
                    PropertyKey.FLUID,
                    new FluidProperty(storage, f)
                );
                else {
                    FluidProperty p = m.getProperty(PropertyKey.FLUID);
                    if (
                        p.getQueuedBuilder(storage) != null ||
                        p.getEntry(storage) != null
                    ) throw bad("Fluid form already exists: " + key);
                    p.enqueueRegistration(storage, f);
                }
            }
        if (enabled(o, "ore")) {
            JsonObject p = form(o, "ore");
            if (
                !m.hasProperty(PropertyKey.ORE) || o.get("ore").isJsonObject()
            ) replace(
                m,
                PropertyKey.ORE,
                new OreProperty(
                    integer(p, "oreMultiplier", 1, 1, 10000),
                    integer(p, "byproductMultiplier", 1, 1, 10000),
                    bool(p, "emissive", false)
                )
            );
        }
        if (o.has("blast")) {
            JsonObject p = object(o, "blast");
            replace(
                m,
                PropertyKey.BLAST,
                new BlastProperty(
                    integer(p, "temperature", 0, 1, Integer.MAX_VALUE),
                    tier(p),
                    override(p, "eut"),
                    override(p, "duration"),
                    override(p, "vacuumEUt"),
                    override(p, "vacuumDuration")
                )
            );
        }
        if (o.has("wire")) {
            JsonObject p = object(o, "wire");
            replace(
                m,
                PropertyKey.WIRE,
                new WireProperties(
                    voltage(p),
                    amp(p),
                    loss(p),
                    bool(p, "superconducting", false),
                    integer(p, "criticalTemperature", 0, 0, Integer.MAX_VALUE)
                )
            );
        }
        if (o.has("fluidPipe")) {
            JsonObject p = object(o, "fluidPipe");
            replace(
                m,
                PropertyKey.FLUID_PIPE,
                new FluidPipeProperties(
                    pipeTemp(p),
                    throughput(p),
                    bool(p, "gasProof", false),
                    bool(p, "acidProof", false),
                    bool(p, "cryoProof", false),
                    bool(p, "plasmaProof", false)
                )
            );
        }
        if (o.has("itemPipe")) {
            JsonObject p = object(o, "itemPipe");
            replace(
                m,
                PropertyKey.ITEM_PIPE,
                new ItemPipeProperties(priority(p), rate(p))
            );
        }
        if (o.has("rotor")) {
            JsonObject p = object(o, "rotor");
            replace(
                m,
                PropertyKey.ROTOR,
                new RotorProperty(
                    power(p),
                    efficiency(p),
                    damage(p),
                    durability(p)
                )
            );
        }
        if (o.has("tool")) replace(
            m,
            PropertyKey.TOOL,
            tool(object(o, "tool"))
        );
        if (o.has("color")) m.setMaterialARGB(0xff000000 | color(o, "color"));
        if (o.has("secondaryColor")) m.setMaterialSecondaryARGB(
            0xff000000 | color(o, "secondaryColor")
        );
        if (o.has("iconSet")) m.setMaterialIconSet(
            icon(required(o, "iconSet"))
        );
        if (o.has("formula")) m.setFormula(
            required(o, "formula"),
            bool(o, "formatFormula", true)
        );
        if (o.has("displayName")) LanguageGenerator.add(
            m.getResourceLocation(),
            "material",
            required(o, "displayName")
        );
        oreLinks(m, o);
        if (o.has("addFlags")) m.addFlags(flags(o, "addFlags"));
    }

    private static void oreLinks(Material m, JsonObject o) {
        if (!o.has("oreLinks")) return;
        if (!m.hasProperty(PropertyKey.ORE)) throw bad(
            "oreLinks requires ore property"
        );
        JsonObject p = object(o, "oreLinks");
        OreProperty ore = m.getProperty(PropertyKey.ORE);
        if (p.has("byproducts")) ore.setOreByProducts(
            materialList(p, "byproducts")
        );
        if (p.has("separatedInto")) ore.setSeparatedInto(
            materialList(p, "separatedInto")
        );
        if (p.has("washedIn")) ore.setWashedIn(
            material(required(p, "washedIn")),
            integer(p, "washedAmount", 100, 1, Integer.MAX_VALUE)
        );
        if (p.has("smeltInto")) ore.setDirectSmeltResult(
            material(required(p, "smeltInto"))
        );
        m.getProperties().verify();
    }

    private static Material[] materialList(JsonObject p, String k) {
        if (
            p.get(k).isJsonObject() && p.getAsJsonObject(k).size() == 0
        ) return new Material[0];
        List<Material> result = new ArrayList<>();
        for (JsonElement e : p.getAsJsonArray(k))
            result.add(material(e.getAsString()));
        return result.toArray(Material[]::new);
    }

    private static <T extends IMaterialProperty> void replace(
        Material m,
        PropertyKey<T> key,
        T property
    ) {
        if (m.hasProperty(key)) m.removeProperty(key);
        m.setProperty(key, property);
    }

    private static final List<String> SOLIDS = List.of(
            "dust",
            "ingot",
            "gem",
            "polymer",
            "wood"
        ),
        FLUIDS = List.of("liquid", "gas", "plasma");

    private static FluidBuilder fluid(JsonObject p) {
        FluidBuilder f = new FluidBuilder();
        if (p.has("temperature")) f.temperature(
            integer(p, "temperature", 293, 1, Integer.MAX_VALUE)
        );
        if (p.has("color")) f.color(color(p, "color"));
        if (p.has("luminosity")) f.luminosity(
            integer(p, "luminosity", 0, 0, 15)
        );
        if (p.has("viscosity")) f.viscosity(
            integer(p, "viscosity", 1000, 1, Integer.MAX_VALUE)
        );
        if (bool(p, "block", false)) f.block();
        if (!bool(p, "bucket", true)) f.disableBucket();
        return f;
    }

    private static ToolProperty tool(JsonObject p) {
        var b = ToolProperty.Builder.of(
            decimal(p, "harvestSpeed", 1, 0),
            decimal(p, "attackDamage", 1, 0),
            durability(p),
            integer(p, "harvestLevel", 2, 0, 100)
        );
        if (p.has("enchantability")) b.enchantability(
            integer(p, "enchantability", 0, 0, Integer.MAX_VALUE)
        );
        if (bool(p, "unbreakable", false)) b.unbreakable();
        return b.build();
    }

    private static MaterialFlag[] flags(JsonObject o, String key) {
        if (
            o.get(key).isJsonObject() && o.getAsJsonObject(key).size() == 0
        ) return new MaterialFlag[0];
        List<MaterialFlag> result = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray(key)) {
            String name = e.getAsString();
            MaterialFlag f = MaterialFlag.getByName(name);
            if (f == null) throw bad("Unknown material flag " + name);
            result.add(f);
        }
        return result.toArray(MaterialFlag[]::new);
    }

    private static MaterialIconSet icon(String id) {
        MaterialIconSet i = MaterialIconSet.getByName(id);
        if (i == null) throw bad("Unknown icon set " + id);
        return i;
    }

    private static Material lookup(String id) {
        Material m = GTCEuAPI.materialManager.getMaterial(id);
        return m != null && m.getResourceLocation().toString().equals(id)
            ? m
            : null;
    }

    private static Material material(String name) {
        String id = reference(name);
        Material m = lookup(id);
        if (m == null) throw bad("Unknown material " + id);
        return m;
    }

    private static String simple(String id) {
        if (!id.matches("[A-Za-z][A-Za-z0-9_]{0,79}")) throw bad(
            "Invalid element/icon name " + id
        );
        return id;
    }

    private static String own(String name) {
        String id = name.contains(":") ? name : "lumine:" + name;
        ResourceLocation r = ResourceLocation.tryParse(id);
        if (
            !r.getNamespace().equals("lumine") ||
            !r.getPath().matches("[a-z][a-z0-9_]{0,79}") ||
            r.getPath().endsWith("_")
        ) throw bad("Invalid Lumine material ID " + id);
        return id;
    }

    private static String reference(String name) {
        return ResourceLocation.tryParse(
            name.contains(":") ? name : "gtceu:" + name
        ).toString();
    }

    private static IllegalArgumentException bad(String msg) {
        return new IllegalArgumentException(msg);
    }

    private static void withContext(String id, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(
                "GTCEu definition " + id + ": " + e.getMessage(),
                e
            );
        }
    }

    private static void keys(JsonObject o, String allowed) {
        Set<String> set = Set.of(allowed.split(" "));
        for (String k : o.keySet())
            if (!set.contains(k)) throw bad("Unknown option " + k);
    }

    private static JsonObject object(JsonObject o, String k) {
        if (!o.has(k) || !o.get(k).isJsonObject()) throw bad(
            k + " must be a table"
        );
        return o.getAsJsonObject(k);
    }

    private static String str(JsonObject o, String k, String d) {
        if (!o.has(k)) return d;
        JsonElement e = o.get(k);
        if (
            !e.isJsonPrimitive() ||
            !e.getAsJsonPrimitive().isString() ||
            e.getAsString().isBlank()
        ) throw bad(k + " must be a nonempty string");
        return e.getAsString();
    }

    private static String required(JsonObject o, String k) {
        String s = str(o, k, null);
        if (s == null) throw bad("Missing " + k);
        return s;
    }

    private static boolean bool(JsonObject o, String k, boolean d) {
        if (!o.has(k)) return d;
        if (
            !o.get(k).isJsonPrimitive() || !o.getAsJsonPrimitive(k).isBoolean()
        ) throw bad(k + " must be boolean");
        return o.get(k).getAsBoolean();
    }

    private static long number(
        JsonObject o,
        String k,
        long d,
        long min,
        long max
    ) {
        if (!o.has(k)) {
            if (d < min || d > max) throw bad("Missing " + k);
            return d;
        }
        JsonElement e = o.get(k);
        if (
            !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()
        ) throw bad(k + " must be numeric");
        long v;
        try {
            v = e.getAsBigDecimal().longValueExact();
        } catch (ArithmeticException ex) {
            throw bad(k + " must be an integer");
        }
        if (v < min || v > max) throw bad(k + " out of range");
        return v;
    }

    private static int integer(
        JsonObject o,
        String k,
        int d,
        int min,
        int max
    ) {
        return (int) number(o, k, d, min, max);
    }

    private static float decimal(JsonObject o, String k, float d, float min) {
        if (!o.has(k)) {
            if (d < min) throw bad("Missing " + k);
            return d;
        }
        if (
            !o.get(k).isJsonPrimitive() || !o.getAsJsonPrimitive(k).isNumber()
        ) throw bad(k + " must be numeric");
        float v = o.get(k).getAsFloat();
        if (!Float.isFinite(v) || v < min) throw bad(k + " out of range");
        return v;
    }

    private static int color(JsonObject o, String k) {
        return integer(o, k, -1, 0, 0xffffff);
    }

    private static boolean enabled(JsonObject o, String k) {
        return o.has(k) && (o.get(k).isJsonObject() || bool(o, k, false));
    }

    private static JsonObject form(JsonObject o, String k) {
        return o.get(k).isJsonObject()
            ? o.getAsJsonObject(k)
            : new JsonObject();
    }

    private static int override(JsonObject p, String k) {
        int v = integer(p, k, -1, -1, Integer.MAX_VALUE);
        if (v == 0) throw bad(k + " cannot be zero");
        return v;
    }

    private static BlastProperty.GasTier tier(JsonObject p) {
        String t = str(p, "gasTier", null);
        return t == null
            ? null
            : BlastProperty.GasTier.valueOf(t.toUpperCase(Locale.ROOT));
    }

    private static long voltage(JsonObject p) {
        return number(p, "voltage", 0, 1, 9007199254740991L);
    }

    private static int amp(JsonObject p) {
        return integer(p, "amperage", 1, 1, Integer.MAX_VALUE);
    }

    private static int loss(JsonObject p) {
        return integer(p, "loss", 0, 0, Integer.MAX_VALUE);
    }

    private static int pipeTemp(JsonObject p) {
        return integer(p, "maxTemperature", 0, 1, Integer.MAX_VALUE);
    }

    private static int throughput(JsonObject p) {
        return integer(p, "throughput", 0, 1, Integer.MAX_VALUE);
    }

    private static int priority(JsonObject p) {
        return integer(p, "priority", 0, 0, Integer.MAX_VALUE);
    }

    private static float rate(JsonObject p) {
        return decimal(p, "stacksPerSecond", -1, 0.000001f);
    }

    private static int power(JsonObject p) {
        return integer(p, "power", 0, 1, Integer.MAX_VALUE);
    }

    private static int efficiency(JsonObject p) {
        return integer(p, "efficiency", 0, 1, Integer.MAX_VALUE);
    }

    private static float damage(JsonObject p) {
        return decimal(p, "damage", -1, 0);
    }

    private static int durability(JsonObject p) {
        return integer(p, "durability", 0, 1, Integer.MAX_VALUE);
    }

    private static void validateElement(JsonObject o) {
        keys(o, "protons neutrons halfLifeSeconds decayTo symbol isotope");
        integer(o, "protons", -1, 0, Integer.MAX_VALUE);
        integer(o, "neutrons", -1, 0, Integer.MAX_VALUE);
        integer(o, "halfLifeSeconds", -1, -1, Integer.MAX_VALUE);
        str(o, "decayTo", null);
        required(o, "symbol");
        bool(o, "isotope", false);
    }

    private static void validateMaterial(JsonObject o, boolean modify) {
        String shared =
            "displayName color secondaryColor iconSet formula formatFormula dust ingot gem polymer wood liquid gas plasma ore blast wire fluidPipe itemPipe rotor tool oreLinks";
        keys(
            o,
            shared +
                (modify
                    ? " addFlags"
                    : " flags components element colorAverage")
        );
        for (String k : List.of("displayName", "iconSet", "formula", "element"))
            if (o.has(k)) required(o, k);
        for (String k : List.of("color", "secondaryColor"))
            if (o.has(k)) color(o, k);
        bool(o, "formatFormula", true);
        bool(o, "colorAverage", false);
        if (enabled(o, "ingot") && enabled(o, "gem")) throw bad(
            "Cannot specify both ingot and gem"
        );
        for (String k : SOLIDS)
            if (enabled(o, k)) {
                JsonObject p = form(o, k);
                keys(p, "harvestLevel burnTime");
                integer(p, "harvestLevel", 2, 0, 100);
                integer(p, "burnTime", 0, 0, Integer.MAX_VALUE);
            }
        for (String k : FLUIDS)
            if (enabled(o, k)) {
                JsonObject p = form(o, k);
                keys(p, "temperature color luminosity viscosity block bucket");
                if (p.has("temperature")) integer(
                    p,
                    "temperature",
                    0,
                    1,
                    Integer.MAX_VALUE
                );
                if (p.has("color")) color(p, "color");
                if (p.has("luminosity")) integer(p, "luminosity", 0, 0, 15);
                if (p.has("viscosity")) integer(
                    p,
                    "viscosity",
                    0,
                    1,
                    Integer.MAX_VALUE
                );
                bool(p, "block", false);
                bool(p, "bucket", true);
            }
        if (enabled(o, "ore")) {
            JsonObject p = form(o, "ore");
            keys(p, "oreMultiplier byproductMultiplier emissive");
            integer(p, "oreMultiplier", 1, 1, 10000);
            integer(p, "byproductMultiplier", 1, 1, 10000);
            bool(p, "emissive", false);
        }
        if (o.has("components") && o.has("element")) throw bad(
            "Specify either components or element, not both"
        );
        if (o.has("components")) {
            JsonObject c = object(o, "components");
            if (c.size() == 0) throw bad("Empty composition");
            for (String k : c.keySet()) {
                reference(k);
                integer(c, k, 0, 1, Integer.MAX_VALUE);
            }
        }
        String flagKey = modify ? "addFlags" : "flags";
        if (o.has(flagKey)) {
            JsonElement f = o.get(flagKey);
            if (
                !(
                    f.isJsonArray() ||
                    (f.isJsonObject() && f.getAsJsonObject().size() == 0)
                )
            ) throw bad(flagKey + " must be an array");
            if (f.isJsonArray()) for (JsonElement e : f.getAsJsonArray())
                if (
                    !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()
                ) throw bad("Flag names must be strings");
        }
        if (o.has("oreLinks")) {
            JsonObject p = object(o, "oreLinks");
            keys(p, "byproducts separatedInto washedIn washedAmount smeltInto");
            for (String k : List.of("washedIn", "smeltInto"))
                if (p.has(k)) reference(required(p, k));
            if (p.has("washedAmount") && !p.has("washedIn")) throw bad(
                "washedAmount requires washedIn"
            );
            integer(p, "washedAmount", 100, 1, Integer.MAX_VALUE);
            for (String k : List.of("byproducts", "separatedInto"))
                if (p.has(k)) {
                    JsonElement a = p.get(k);
                    if (
                        a.isJsonObject() && a.getAsJsonObject().size() == 0
                    ) continue;
                    if (!a.isJsonArray()) throw bad(k + " must be an array");
                    for (JsonElement e : a.getAsJsonArray()) {
                        if (
                            !e.isJsonPrimitive() ||
                            !e.getAsJsonPrimitive().isString()
                        ) throw bad(k + " entries must be material IDs");
                        reference(e.getAsString());
                    }
                }
        }
        if (o.has("blast")) {
            JsonObject p = object(o, "blast");
            keys(
                p,
                "temperature gasTier eut duration vacuumEUt vacuumDuration"
            );
            integer(p, "temperature", 0, 1, Integer.MAX_VALUE);
            String t = str(p, "gasTier", null);
            if (
                t != null &&
                !Set.of("LOW", "MID", "HIGH", "HIGHER", "HIGHEST").contains(
                    t.toUpperCase(Locale.ROOT)
                )
            ) throw bad("Invalid gasTier " + t);
            for (String k : List.of(
                "eut",
                "duration",
                "vacuumEUt",
                "vacuumDuration"
            ))
                override(p, k);
        }
        if (o.has("wire")) {
            JsonObject p = object(o, "wire");
            keys(
                p,
                "voltage amperage loss superconducting criticalTemperature"
            );
            voltage(p);
            amp(p);
            loss(p);
            bool(p, "superconducting", false);
            integer(p, "criticalTemperature", 0, 0, Integer.MAX_VALUE);
        }
        if (o.has("fluidPipe")) {
            JsonObject p = object(o, "fluidPipe");
            keys(
                p,
                "maxTemperature throughput gasProof acidProof cryoProof plasmaProof"
            );
            pipeTemp(p);
            throughput(p);
            for (String k : List.of(
                "gasProof",
                "acidProof",
                "cryoProof",
                "plasmaProof"
            ))
                bool(p, k, false);
        }
        if (o.has("itemPipe")) {
            JsonObject p = object(o, "itemPipe");
            keys(p, "priority stacksPerSecond");
            priority(p);
            rate(p);
        }
        if (o.has("rotor")) {
            JsonObject p = object(o, "rotor");
            keys(p, "power efficiency damage durability");
            power(p);
            efficiency(p);
            damage(p);
            durability(p);
        }
        if (o.has("tool")) {
            JsonObject p = object(o, "tool");
            keys(
                p,
                "harvestSpeed attackDamage durability harvestLevel enchantability unbreakable"
            );
            decimal(p, "harvestSpeed", 1, 0);
            decimal(p, "attackDamage", 1, 0);
            durability(p);
            integer(p, "harvestLevel", 2, 0, 100);
            integer(p, "enchantability", 0, 0, Integer.MAX_VALUE);
            bool(p, "unbreakable", false);
        }
    }
}
