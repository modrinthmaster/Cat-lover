package com.example.catcam;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.Input;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

@Mod.EventBusSubscriber(modid = "catcam", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class ClientForgeEvents {

    private static final int BASE_ID = 900000;      // id клиентских сущностей
    private static final double HEIGHT = 0.3;       // камера чуть выше глаз
    private static final float SPEED = 3.0f;        // скорость вращения
    private static final float HEART_SIZE = 1.0f;   // размер летящих сердечек

    // рисунок сердечка: O - обводка, L - блик, R - заливка
    private static final String[] HEART = {
            ".OOO...OOO.",
            "OLLRO.ORRRO",
            "OLRRROORRRO",
            "ORRRRRRRRRO",
            "ORRRRRRRRRO",
            ".ORRRRRRRO.",
            "..ORRRRRO..",
            "...ORRRO...",
            "....ORO....",
            ".....O....."
    };

    private static ResourceLocation heartTex = null;

    private static boolean active = false;
    private static long startNanos = 0;
    private static ArmorStand camEntity;
    private static final List<Cat> cats = new ArrayList<>();
    private static final List<Vec3> catPos = new ArrayList<>();

    private static final Matrix4f viewMat = new Matrix4f();
    private static final Matrix4f projMat = new Matrix4f();
    private static Vec3 camPos = Vec3.ZERO;
    private static boolean haveMatrices = false;

    // создаём текстуру сердечка один раз
    private static void ensureTexture(Minecraft mc) {
        if (heartTex != null) return;
        NativeImage img = new NativeImage(11, 10, true);
        for (int row = 0; row < HEART.length; row++) {
            String line = HEART[row];
            float t = row / (float) (HEART.length - 1);
            int rr = (int) (255 - 45 * t);
            int gg = (int) (85 - 65 * t);
            int bb = (int) (120 - 60 * t);
            for (int col = 0; col < line.length(); col++) {
                char ch = line.charAt(col);
                int r, g, b;
                if (ch == 'O') { r = 0x8A; g = 0x0A; b = 0x2B; }
                else if (ch == 'L') { r = 0xFF; g = 0xC2; b = 0xD1; }
                else if (ch == 'R') { r = rr; g = gg; b = bb; }
                else continue;
                img.setPixelRGBA(col, row, 0xFF000000 | (b << 16) | (g << 8) | r);
            }
        }
        heartTex = mc.getTextureManager().register("catcam_heart", new DynamicTexture(img));
    }

    // ищет землю рядом, чтобы котик не стоял внутри блоков
    private static double findGroundY(Minecraft mc, double x, double startY, double z) {
        BlockPos pos = BlockPos.containing(x, startY + 2, z);
        for (int i = 0; i < 6; i++) {
            BlockPos below = pos.below();
            boolean solidBelow = !mc.level.getBlockState(below).getCollisionShape(mc.level, below).isEmpty();
            boolean freeHere = mc.level.getBlockState(pos).getCollisionShape(mc.level, pos).isEmpty();
            if (solidBelow && freeHere) return pos.getY();
            pos = below;
        }
        return startY;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();

        if (mc.player == null || mc.level == null) {
            if (active) {
                active = false;
                cats.clear();
                catPos.clear();
                camEntity = null;
            }
            return;
        }

        while (ClientModEvents.MENU_KEY.consumeClick()) {
            if (!active) mc.setScreen(new CatConfigScreen());
        }

        while (ClientModEvents.TOGGLE_KEY.consumeClick()) {
            if (active) stop(mc); else start(mc);
        }
    }

    // запоминаем матрицы камеры
    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (!active || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        viewMat.set(event.getPoseStack().last().pose());
        projMat.set(event.getProjectionMatrix());
        camPos = event.getCamera().getPosition();
        haveMatrices = true;
    }

    // перевод точки мира в координаты экрана, null если точка за камерой
    private static float[] project(Minecraft mc, double x, double y, double z) {
        Vector4f v = new Vector4f((float) (x - camPos.x), (float) (y - camPos.y), (float) (z - camPos.z), 1f);
        viewMat.transform(v);
        projMat.transform(v);
        if (v.w <= 0.01f) return null;
        float nx = v.x / v.w;
        float ny = v.y / v.w;
        float sx = (nx * 0.5f + 0.5f) * mc.getWindow().getGuiScaledWidth();
        float sy = (1f - (ny * 0.5f + 0.5f)) * mc.getWindow().getGuiScaledHeight();
        return new float[]{sx, sy};
    }

    // рисуем рамку, ник и сердечки на экране поверх всего
    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (!active || !haveMatrices) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ensureTexture(mc);

        GuiGraphics g = event.getGuiGraphics();
        float pt = event.getPartialTick();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        double sec = (System.nanoTime() - startNanos) / 1_000_000_000.0;
        float fade = (float) Math.min(1.0, sec / 0.8);

        // сердечки над каждым котиком
        int perCat = CatConfig.hearts;
        for (int c = 0; c < catPos.size(); c++) {
            Vec3 p = catPos.get(c);
            for (int hh = 0; hh < perCat; hh++) {
                double prog = (sec * 0.5 + (double) hh / perCat + c * 0.17) % 1.0;
                double x = p.x + Math.sin(prog * 6.0 + hh * 1.7 + c) * 0.25;
                double y = p.y + 1.1 + prog * 1.1;
                double z = p.z + Math.cos(prog * 6.0 + hh * 1.3 + c) * 0.25;

                int alpha = (int) (255 * Math.min(1.0, (1.0 - prog) * 3.0));
                if (alpha < 12) continue;

                float[] sp = project(mc, x, y, z);
                if (sp == null) continue;

                double dist = camPos.distanceTo(new Vec3(x, y, z));
                float pulse = 1f + 0.12f * (float) Math.sin(sec * 8 + hh * 2 + c);
                float scale = Mth.clamp((float) (7.0 / dist), 0.7f, 2.2f) * HEART_SIZE * pulse;
                drawHeart(g, sp[0], sp[1], scale, alpha / 255f);
            }
        }

        // рамка-открытка (рисуется последней, поверх всего)
        drawCardBorder(g, w, h, sec, fade);
    }

    private static void drawHeart(GuiGraphics g, float sx, float sy, float scale, float alpha) {
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1f, 1f, 1f, alpha);
        g.pose().pushPose();
        g.pose().translate(sx, sy, 0);
        g.pose().scale(scale, scale, 1f);
        g.blit(heartTex, -5, -5, 11, 10, 0f, 0f, 11, 10, 11, 10);
        g.pose().popPose();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    // красивая рамка как у любовной открытки
    private static void drawCardBorder(GuiGraphics g, int w, int h, double sec, float fade) {
        // мягкое розовое свечение от краёв внутрь
        int glow = 24;
        for (int i = 0; i < glow; i++) {
            float k = 1f - i / (float) glow;
            int a = (int) (170 * fade * k * k);
            int col = (a << 24) | 0xFF5C8D;
            g.fill(0, i, w, i + 1, col);
            g.fill(0, h - i - 1, w, h - i, col);
            g.fill(i, 0, i + 1, h, col);
            g.fill(w - i - 1, 0, w - i, h, col);
        }

        // три тонких линии рамки
        frame(g, w, h, 0, 4, 0xC2185B, fade);
        frame(g, w, h, 4, 2, 0xFFF0F5, fade);
        frame(g, w, h, 8, 1, 0xFFB3C8, fade);

        // сердечки по краям
        int nx = Math.max(4, (int) (w / 30f));
        for (int i = 2; i <= nx - 2; i++) {
            float x = i * w / (float) nx;
            float s = 0.85f + 0.12f * (float) Math.sin(sec * 3 + i * 0.7);
            drawHeart(g, x, 18, s, fade);
            drawHeart(g, x, h - 18, s, fade);
        }
        int ny = Math.max(4, (int) (h / 30f));
        for (int j = 2; j <= ny - 2; j++) {
            float y = j * h / (float) ny;
            float s = 0.85f + 0.12f * (float) Math.sin(sec * 3 + j * 0.7 + 1.5);
            drawHeart(g, 18, y, s, fade);
            drawHeart(g, w - 18, y, s, fade);
        }

        // большие сердца в углах
        float cs = 2.4f + 0.2f * (float) Math.sin(sec * 4);
        drawHeart(g, 30, 30, cs, fade);
        drawHeart(g, w - 30, 30, cs, fade);
        drawHeart(g, 30, h - 30, cs, fade);
        drawHeart(g, w - 30, h - 30, cs, fade);
    }

    private static void frame(GuiGraphics g, int w, int h, int in, int th, int rgb, float fade) {
        int col = (((int) (255 * fade)) << 24) | rgb;
        g.fill(in, in, w - in, in + th, col);
        g.fill(in, h - in - th, w - in, h - in, col);
        g.fill(in, in + th, in + th, h - in - th, col);
        g.fill(w - in - th, in + th, w - in, h - in - th, col);
    }

    // каждый кадр двигаем камеру по реальному времени (без рывков)
    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || camEntity == null) return;

        double t = (System.nanoTime() - startNanos) / 50_000_000.0; // время в "тиках"
        double k = Math.min(1.0, t / 20.0);                          // плавный вылет за 1 секунду
        k = k * k * (3 - 2 * k);

        double r = CatConfig.radius() * k + 0.001;
        double angle = Math.toRadians(t * SPEED);
        double ox = Math.cos(angle) * r;
        double oz = Math.sin(angle) * r;

        Vec3 eye = mc.player.getEyePosition(event.renderTickTime);

        camEntity.moveTo(eye.x + ox,
                eye.y + HEIGHT * k - camEntity.getEyeHeight(),
                eye.z + oz,
                0, 0);
    }

    // всегда направляем камеру на игрока
    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        Vec3 cam = event.getCamera().getPosition();
        Vec3 target = mc.player.getPosition((float) event.getPartialTick())
                .add(0, mc.player.getBbHeight() * 0.6, 0);

        double dx = target.x - cam.x;
        double dy = target.y - cam.y;
        double dz = target.z - cam.z;
        double hz = Math.sqrt(dx * dx + dz * dz);

        event.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
        event.setPitch((float) -Math.toDegrees(Math.atan2(dy, hz)));
    }

    // блокируем движение игрока
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!active) return;
        Input in = event.getInput();
        in.up = false;
        in.down = false;
        in.left = false;
        in.right = false;
        in.jumping = false;
        in.shiftKeyDown = false;
        in.forwardImpulse = 0;
        in.leftImpulse = 0;
    }

    // прячем руку от первого лица
    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (active) event.setCanceled(true);
    }

    private static void start(Minecraft mc) {
        active = true;
        haveMatrices = false;
        catPos.clear();
        cats.clear();
        startNanos = System.nanoTime();

        camEntity = new ArmorStand(EntityType.ARMOR_STAND, mc.level);
        camEntity.setInvisible(true);
        mc.setCameraEntity(camEntity);

        double px = mc.player.getX();
        double py = mc.player.getY();
        double pz = mc.player.getZ();

        // котики всегда дальше камеры
        double catDistance = Math.max(3.0, CatConfig.radius() + 1.5);

        int count = CatConfig.catCount;
        for (int i = 0; i < count; i++) {
            Cat cat = new Cat(EntityType.CAT, mc.level);
            double a = Math.PI * 2 * i / count;
            double x = px + Math.cos(a) * catDistance;
            double z = pz + Math.sin(a) * catDistance;
            float yaw = (float) Math.toDegrees(Mth.atan2(-(px - x), pz - z));

            double y = findGroundY(mc, x, py, z);
            cat.moveTo(x, y, z, yaw, 0);
            catPos.add(new Vec3(x, y, z));

            cat.yHeadRot = yaw;
            cat.yHeadRotO = yaw;
            cat.yBodyRot = yaw;
            cat.yBodyRotO = yaw;
            cat.setNoGravity(true);
            cat.noPhysics = true;
            cat.setSilent(true);
            cat.setInSittingPose(CatConfig.sitting);
            BuiltInRegistries.CAT_VARIANT.getRandom(mc.level.random)
                    .ifPresent(v -> cat.setVariant(v.value()));

            cat.setId(BASE_ID + i);
            mc.level.putNonPlayerEntity(BASE_ID + i, cat);
            cats.add(cat);
        }
    }

    private static void stop(Minecraft mc) {
        active = false;
        haveMatrices = false;
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (mc.level != null) {
            for (Cat cat : cats) {
                mc.level.removeEntity(cat.getId(), Entity.RemovalReason.DISCARDED);
            }
        }
        cats.clear();
        catPos.clear();
        camEntity = null;
    }
}