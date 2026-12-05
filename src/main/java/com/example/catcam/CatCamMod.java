package com.example.catcam;

import net.minecraftforge.fml.common.Mod;

@Mod("catcam")
public class CatCamMod {
    public CatCamMod() {
        CatConfig.load();
    }
}

