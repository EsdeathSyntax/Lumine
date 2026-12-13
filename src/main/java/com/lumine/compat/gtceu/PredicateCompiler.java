package com.lumine.compat.gtceu;

import com.google.gson.JsonObject;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.*;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.Locale;

final class PredicateCompiler {
    static Block block(ResourceLocation id) {
        if(!ForgeRegistries.BLOCKS.containsKey(id)) throw new IllegalArgumentException("Unknown block: "+id);
        return ForgeRegistries.BLOCKS.getValue(id);
    }
    private static PartAbility ability(String name) {
        return switch(name.toLowerCase(Locale.ROOT)) {
            case "input_energy" -> PartAbility.INPUT_ENERGY;
            case "output_energy" -> PartAbility.OUTPUT_ENERGY;
            case "import_items" -> PartAbility.IMPORT_ITEMS;
            case "export_items" -> PartAbility.EXPORT_ITEMS;
            case "import_fluids" -> PartAbility.IMPORT_FLUIDS;
            case "export_fluids" -> PartAbility.EXPORT_FLUIDS;
            case "maintenance" -> PartAbility.MAINTENANCE;
            case "muffler" -> PartAbility.MUFFLER;
            case "parallel_hatch" -> PartAbility.PARALLEL_HATCH;
            case "input_laser" -> PartAbility.INPUT_LASER;
            case "output_laser" -> PartAbility.OUTPUT_LASER;
            default -> throw new IllegalArgumentException("Unknown hatch ability: "+name);
        };
    }
    static TraceabilityPredicate compile(JsonObject o,MultiblockMachineDefinition def,int depth) {
        if(depth>16) throw new IllegalArgumentException("Predicate tree too deep");
        var ids=Fields.strings(o,"ids");
        TraceabilityPredicate result=switch(Fields.str(o,"kind",null)) {
            case "air" -> Predicates.air();
            case "any" -> Predicates.any();
            case "blocks" -> Predicates.blocks(ids.stream().map(Fields::id).map(PredicateCompiler::block).toArray(Block[]::new));
            case "tag" -> Predicates.blockTag(TagKey.create(Registries.BLOCK,Fields.id(Fields.str(o,"id",null))));
            case "abilities" -> Predicates.abilities(ids.stream().map(PredicateCompiler::ability).toArray(PartAbility[]::new));
            case "autoAbilities" -> Predicates.autoAbilities(def.getRecipeTypes());
            case "heatingCoils" -> Predicates.heatingCoils();
            case "machines" -> Predicates.machines(ids.stream().map(Fields::id).map(id -> {
                MachineDefinition m=GTRegistries.MACHINES.get(id);
                if(m==null) throw new IllegalArgumentException("Unknown machine: "+id);
                return m;
            }).toArray(MachineDefinition[]::new));
            default -> throw new IllegalArgumentException("Unknown predicate kind");
        };
        JsonObject limits=o.has("limits")?o.getAsJsonObject("limits"):new JsonObject();
        if(limits.has("min")) result.setMinGlobalLimited(Fields.integer(limits,"min",0,0,32768));
        if(limits.has("max")) result.setMaxGlobalLimited(Fields.integer(limits,"max",0,0,32768));
        if(limits.has("exact")) result.setExactLimit(Fields.integer(limits,"exact",0,0,32768));
        if(limits.has("preview")) result.setPreviewCount(Fields.integer(limits,"preview",0,0,32768));
        for(var alternative:Fields.list(o,"alternatives")) result=result.or(compile(alternative.getAsJsonObject(),def,depth+1));
        return result;
    }
}
