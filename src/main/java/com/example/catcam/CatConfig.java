package com.example.catcam;

import net.minecraftforge.fml.loading.FMLPaths;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public class CatConfig {

    public static int catCount = 5;       // 1..12
    public static boolean sitting = true; // true = сидят, false = стоят
    public static int hearts = 4;         // 1..10
    public static int radiusTenths = 15;  // радиус камеры в десятых блока (15 = 1.5)

    public static double radius() {
        return radiusTenths / 10.0;
    }

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("catcam.properties");
    }

    public static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            Properties p = new Properties();
            try (InputStream in = Files.newInputStream(f)) {
                p.load(in);
            }
            catCount = clamp(Integer.parseInt(p.getProperty("catCount", "5")), 1, 12);
            hearts = clamp(Integer.parseInt(p.getProperty("hearts", "4")), 1, 10);
            radiusTenths = clamp(Integer.parseInt(p.getProperty("radiusTenths", "15")), 10, 80);
            sitting = Boolean.parseBoolean(p.getProperty("sitting", "true"));
        } catch (Exception ignored) {
        }
    }

    public static void save() {
        try {
            Properties p = new Properties();
            p.setProperty("catCount", String.valueOf(catCount));
            p.setProperty("hearts", String.valueOf(hearts));
            p.setProperty("radiusTenths", String.valueOf(radiusTenths));
            p.setProperty("sitting", String.valueOf(sitting));
            try (OutputStream out = Files.newOutputStream(file())) {
                p.store(out, "CatCam settings");
            }
        } catch (Exception ignored) {
        }
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}