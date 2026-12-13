package com.lumine.compat.gtceu;

import com.gregtechceu.gtceu.api.addon.GTAddon;
import com.gregtechceu.gtceu.api.addon.IGTAddon;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import com.lumine.forge.Lumine;

@GTAddon
public final class GTCEuPlugin implements IGTAddon {

    static final GTRegistrate REGISTRATE = GTRegistrate.create("lumine");

    public GTCEuPlugin() {
        Lumine.LOGGER.info("[Lumine; GTCEu] Lumine addon instantiated");
    }

    @Override
    public void initializeAddon() {
        Lumine.LOGGER.info("[Lumine; GTCEu] Lumine addon initialized");
    }

    @Override
    public GTRegistrate getRegistrate() {
        return REGISTRATE;
    }

    @Override
    public String addonModId() {
        return "lumine";
    }
}
