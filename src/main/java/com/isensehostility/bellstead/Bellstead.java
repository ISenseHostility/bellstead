package com.isensehostility.bellstead;

import com.isensehostility.bellstead.platform.Platform;
import com.mojang.logging.LogUtils;

import net.minecraft.resources.Identifier;
import org.slf4j.Logger;

/** What the mod is called. Each loader starts it in its own way, see {@link com.isensehostility.bellstead.platform}. */
public final class Bellstead {
    public static final String MODID = "bellstead";
    public static final Logger LOGGER = LogUtils.getLogger();

    private Bellstead() {
    }

    public static Identifier id(String path) {
        //? if >=1.21 {
        return Identifier.fromNamespaceAndPath(MODID, path);
        //?} else {
        /*return new Identifier(MODID, path);
        *///?}
    }

    /** Called by the loader before anything else. */
    public static void start() {
        Config.load(Platform.configFolder());
    }
}
