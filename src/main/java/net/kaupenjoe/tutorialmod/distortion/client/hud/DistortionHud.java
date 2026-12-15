package net.kaupenjoe.tutorialmod.distortion.client.hud;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.kaupenjoe.tutorialmod.TutorialMod;
import net.kaupenjoe.tutorialmod.distortion.client.DistortionClientState;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

@EventBusSubscriber(
        modid = TutorialMod.MOD_ID,
        value = Dist.CLIENT
)
public final class DistortionHud {

    private static final int EYE_WIDTH = 60;
    private static final int EYE_HEIGHT = 68;
    private static final int HOTBAR_HALF_WIDTH = 91;
    private static final int OFFHAND_SLOT_WIDTH = 29;
    private static final int HOTBAR_GAP = 6;
    private static final int SCREEN_MARGIN = 4;
    private static final int LOWER_THRESHOLD = 800;
    private static final int MAX_DISTORTION = 1000;
    private static final int LIFT = 36; // 18 единиц интерфейса при обычном размере.
    private static final long FADE_DURATION_MS = 700;
    private static final long RENDER_GAP_RESET_MS = 1000;

    private static final Sheet EYES = new Sheet("eyes", 979, 1606);
    private static final Sheet CROWN = new Sheet("crown", 2149, 732);
    private static final Sheet FRAME = new Sheet("frame", 2170, 725);

    // Области текстур в пикселях. В каждый момент рисуется только одно веко.
    private static final Sprite[] EYELIDS = {
            new Sprite(EYES, 190, 234, 600, 166),
            new Sprite(EYES, 183, 677, 614, 242),
            new Sprite(EYES, 190, 1165, 600, 290)
    };
    private static final Transition OPENING = new Transition();
    // Разрез по прозрачному промежутку между кончиками на текстуре рамки.
    private static final Sprite LEFT_JAW = new Sprite(FRAME, 1568, 134, 213, 510);
    private static final Sprite RIGHT_JAW = new Sprite(FRAME, 1781, 134, 214, 510);
    private static final Transition LOWER_REVEAL = new Transition();

    // Пороги в десятых долях искажения. Координаты на общей сетке 120 x 136.
    private static final Ornament[] ORNAMENTS = {
            new Ornament(200, new Sprite(CROWN, 322, 146, 192, 414), 51, 0, 18, 36, Motion.INFINITY),
            new Ornament(400, new Sprite(CROWN, 988, 215, 160, 317), 24, 8, 15, 30, Motion.LEFT_CRYSTAL),
            new Ornament(500, new Sprite(CROWN, 1633, 215, 165, 317), 81, 8, 15, 30, Motion.RIGHT_CRYSTAL),
            new Ornament(600, new Sprite(FRAME, 184, 172, 418, 400), 0, 38, 47, 44, Motion.LEFT_SIDE),
            new Ornament(700, new Sprite(FRAME, 819, 172, 423, 400), 73, 38, 47, 44, Motion.RIGHT_SIDE)
    };

    private static long lastRenderedAt = -1;

    private DistortionHud() {
    }

    @SubscribeEvent
    public static void register(RegisterGuiLayersEvent event) {
        event.registerBelow(
                VanillaGuiLayers.CHAT,
                ResourceLocation.fromNamespaceAndPath(TutorialMod.MOD_ID, "distortion_hud"),
                DistortionHud::render
        );
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        DistortionClientState.setDistortionTenths(0);
        lastRenderedAt = -1;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void renderBlackout(RenderGuiEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen instanceof DeathScreen
                || DistortionClientState.getDistortionTenths() < MAX_DISTORTION) {
            return;
        }

        // Привязка к серверному значению исключает просветы при затухании эффектов.
        event.setCanceled(true);
        GuiGraphics graphics = event.getGuiGraphics();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), 0xFF000000);
        render(graphics, event.getPartialTick());
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui || minecraft.screen instanceof DeathScreen) {
            lastRenderedAt = -1;
            return;
        }

        int hotbarLeft = graphics.guiWidth() / 2 - HOTBAR_HALF_WIDTH;
        if (minecraft.getCameraEntity() instanceof Player player
                && player.getMainArm() == HumanoidArm.RIGHT
                && !player.getOffhandItem().isEmpty()) {
            hotbarLeft -= OFFHAND_SLOT_WIDTH;
        }

        int right = hotbarLeft - HOTBAR_GAP;
        int width = Math.min(EYE_WIDTH, right - SCREEN_MARGIN);
        if (width <= 0) {
            return;
        }
        int height = EYE_HEIGHT * width / EYE_WIDTH;
        int left = right - width;
        int top = graphics.guiHeight() - SCREEN_MARGIN - height;
        renderEye(graphics, left, top, width, height, DistortionClientState.getDistortionTenths());
    }

    private static void renderEye(
            GuiGraphics graphics, int left, int top, int width, int height, int tenths
    ) {
        long now = Util.getMillis();
        boolean reset = lastRenderedAt < 0 || now - lastRenderedAt > RENDER_GAP_RESET_MS;
        lastRenderedAt = now;

        int stage = tenths >= MAX_DISTORTION ? 2 : tenths >= 500 ? 1 : 0;
        float opening = OPENING.update(stage, now, reset);
        float reveal = LOWER_REVEAL.update(tenths >= LOWER_THRESHOLD ? 1 : 0, now, reset);
        int halfWidth = 28 + Math.round(2 * Math.min(opening, 1) + Math.max(0, opening - 1));
        int halfHeight = 7 + Math.round(4 * opening);

        graphics.pose().pushPose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            graphics.pose().translate(left, top, 0);
            graphics.pose().scale(width / 120.0F, height / 136.0F, 1.0F);
            graphics.pose().translate(0.0F, LIFT * (1.0F - reveal), 0.0F);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            EYELIDS[Math.round(opening)].draw(graphics, 60 - halfWidth, 54 - halfHeight,
                    2 * halfWidth, 2 * halfHeight, reveal);

            for (Ornament part : ORNAMENTS) {
                float alpha = part.fade.update(tenths >= part.threshold ? 1 : 0, now, reset);
                if (alpha > 0) {
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
                    graphics.pose().pushPose();
                    try {
                        part.motion.apply(graphics.pose(), now);
                        part.sprite.draw(graphics, part.x, part.y, part.width, part.height, reveal);
                    } finally {
                        graphics.pose().popPose();
                    }
                }
            }

            if (reveal > 0) {
                double phase = (now % 4400L) * Math.TAU / 4400.0;
                // Кончики чуть задерживаются в сомкнутом положении.
                float spread = (float) (0.5 - 0.5 * Math.cos(phase - 0.42 * Math.sin(phase)));
                float angle = -1.0F + 5.0F * spread + 12.0F * (1.0F - reveal);
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, reveal);
                drawJaw(graphics, LEFT_JAW, 34, 49, angle, reveal);
                drawJaw(graphics, RIGHT_JAW, 60, 71, -angle, reveal);
            }
        } finally {
            graphics.pose().popPose();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }

    private static void drawJaw(GuiGraphics graphics, Sprite jaw, int x, int hingeX,
                                float angle, float reveal) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        try {
            // Вращение вокруг верхнего крепления. При подъёме кончики выходят из-под рамки.
            pose.translate(hingeX, 76, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(angle));
            pose.scale(1.0F, 0.44F + 0.56F * reveal, 1.0F);
            pose.translate(-hingeX, -76, 0);
            jaw.draw(graphics, x, 74, 26, 61, reveal);
        } finally {
            pose.popPose();
        }
    }

    private record Sheet(ResourceLocation texture, int width, int height) {
        Sheet(String name, int width, int height) {
            this(ResourceLocation.fromNamespaceAndPath(TutorialMod.MOD_ID,
                    "textures/gui/distortion/layers/" + name + ".png"), width, height);
        }
    }

    private record Sprite(Sheet sheet, int u, int v, int width, int height) {
        void draw(GuiGraphics graphics, int x, int y, int w, int h, float reveal) {
            if (reveal <= 0.0F || reveal >= 1.0F) {
                graphics.blit(sheet.texture, x, y, w, h, (float) u, (float) v,
                        width, height, sheet.width, sheet.height);
                return;
            }

            // При смене высоты одна волна проходит через все слои в координатах HUD.
            // Соседние полосы делят границы и отправляются в один буфер на спрайт.
            RenderSystem.setShaderTexture(0, sheet.texture);
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            var matrix = graphics.pose().last().pose();
            BufferBuilder buffer = Tesselator.getInstance().begin(
                    VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            float u0 = (float) u / sheet.width;
            float u1 = (float) (u + width) / sheet.width;
            float v0 = (float) v / sheet.height;
            float x0 = x + ripple(y, reveal);
            for (int row = 0; row < h; row += 3) {
                int next = Math.min(row + 3, h);
                float x1 = x + ripple(y + next, reveal);
                float v1 = (v + height * (float) next / h) / sheet.height;
                buffer.addVertex(matrix, x0, y + row, 0).setUv(u0, v0);
                buffer.addVertex(matrix, x1, y + next, 0).setUv(u0, v1);
                buffer.addVertex(matrix, x1 + w, y + next, 0).setUv(u1, v1);
                buffer.addVertex(matrix, x0 + w, y + row, 0).setUv(u1, v0);
                x0 = x1;
                v0 = v1;
            }
            BufferUploader.drawWithShader(buffer.buildOrThrow());
        }

        private static float ripple(int y, float reveal) {
            float strength = 4.0F * reveal * (1.0F - reveal);
            return strength * (float) (1.75 * Math.sin(y * 0.16 + reveal * Math.TAU)
                    + 0.55 * Math.sin(y * 0.39 - reveal * 4.0));
        }
    }

    private record Ornament(int threshold, Sprite sprite, int x, int y,
                            int width, int height, Motion motion, Transition fade) {
        Ornament(int threshold, Sprite sprite, int x, int y, int width, int height, Motion motion) {
            this(threshold, sprite, x, y, width, height, motion, new Transition());
        }
    }

    private enum Motion {
        INFINITY(7600),
        LEFT_CRYSTAL(6200),
        RIGHT_CRYSTAL(7100),
        LEFT_SIDE(5400),
        RIGHT_SIDE(5400);

        private final int periodMs;

        Motion(int periodMs) {
            this.periodMs = periodMs;
        }

        void apply(PoseStack pose, long now) {
            double angle = (now % periodMs) * Math.TAU / periodMs;
            // В экранных координатах ось Y направлена вниз.
            switch (this) {
                case INFINITY -> pose.translate(2.8 * Math.sin(angle), 1.4 * Math.sin(2 * angle), 0);
                case LEFT_CRYSTAL -> pose.translate(1.8 * Math.cos(angle), 1.8 * Math.sin(angle), 0);
                case RIGHT_CRYSTAL -> {
                    double reverse = Math.PI / 3 - angle;
                    pose.translate(1.8 * Math.cos(reverse), 1.8 * Math.sin(reverse), 0);
                }
                case LEFT_SIDE, RIGHT_SIDE -> {
                    double distance = 0.5 + 2.0 * Math.sin(angle);
                    pose.translate(this == LEFT_SIDE ? -distance : distance, 0, 0);
                }
            }
        }
    }

    // Каждая деталь продолжает свой переход даже при быстром изменении значения.
    private static final class Transition {
        private float start;
        private int target;
        private long startedAt;

        float update(int next, long now, boolean reset) {
            if (reset) {
                start = target = next;
                startedAt = now;
            } else if (next != target) {
                start = value(now);
                target = next;
                startedAt = now;
            }
            return value(now);
        }

        private float value(long now) {
            float t = Math.clamp((now - startedAt) / (float) FADE_DURATION_MS, 0.0F, 1.0F);
            return start + (target - start) * t * t * (3.0F - 2.0F * t);
        }
    }
}
