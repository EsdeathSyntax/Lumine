package com.lumine.compat.gtceu;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.*;

final class PatternCompiler {
    static BlockPattern compile(MultiblockDefinition spec,MultiblockMachineDefinition definition) {
        var builder=FactoryBlockPattern.start();
        for(var aisle:spec.pattern()) builder.aisle(aisle.toArray(String[]::new));
        builder.where('S', Predicates.controller(Predicates.blocks(definition.get())));
        spec.predicates().forEach((symbol,predicate) -> builder.where(symbol,PredicateCompiler.compile(predicate,definition,0)));
        return builder.build();
    }
}
