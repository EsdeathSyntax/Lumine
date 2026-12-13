package com.lumine.compat.gtceu;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

final class MachineTextures {

    private MachineTextures() {}

    static boolean exists(ResourceLocation texture) {
        String path =
            "assets/" +
            texture.getNamespace() +
            "/textures/" +
            texture.getPath() +
            ".png";

        Path root = FMLPaths.GAMEDIR.get()
            .resolve("lumine")
            .toAbsolutePath()
            .normalize();

        Path external = root.resolve(path).normalize();

        if (external.startsWith(root) && Files.isRegularFile(external)) {
            return true;
        }

        for (var mod : ModList.get().getModFiles()) {
            Path resource = mod.getFile().findResource(path);

            if (resource != null && Files.isRegularFile(resource)) {
                return true;
            }
        }

        return false;
    }

    static ResourceLocation resolve(ResourceLocation texture) {
        if (exists(texture)) {
            return texture;
        }

        String path = texture.getPath();

        if (path.endsWith("_emissive")) {
            return TRANSPARENT;
        }

        String fallback = path.replaceFirst("_(active|paused)$", "");

        ResourceLocation normal = ResourceLocation.tryBuild(
            texture.getNamespace(),
            fallback
        );
        return exists(normal) ? normal : TRANSPARENT;
    }

    static final ResourceLocation TRANSPARENT = ResourceLocation.tryBuild(
        "lumine",
        "block/transparent"
    );
}
