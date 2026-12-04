package net.kaupenjoe.tutorialmod.distortion.client.hud;

import com.mojang.blaze3d.systems.RenderSystem;
import net.kaupenjoe.tutorialmod.TutorialMod;
import net.kaupenjoe.tutorialmod.distortion.client.DistortionClientState;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

import java.util.Arrays;

@EventBusSubscriber(
        modid = TutorialMod.MOD_ID,
        bus = EventBusSubscriber.Bus.MOD,
        value = Dist.CLIENT
)
public final class DistortionHud {

    private static final int EYE_WIDTH = 60;
    private static final int EYE_HEIGHT = 68;
    private static final int HOTBAR_HALF_WIDTH = 91;
    private static final int OFFHAND_SLOT_WIDTH = 29;
    private static final int HOTBAR_GAP = 6;
    private static final int SCREEN_MARGIN = 4;
    private static final int TENTHS_PER_STEP = 100;
    private static final long FADE_DURATION_MS = 700;
    private static final long RENDER_GAP_RESET_MS = 1000;

    private static final EyeFrame[] EYE_FRAMES = {
            new EyeFrame(eyeTexture("eye1.png"), 482, 542),
            new EyeFrame(eyeTexture("eye2.png"), 486, 543),
            new EyeFrame(eyeTexture("eye3.png"), 482, 543),
            new EyeFrame(eyeTexture("eye4.png"), 482, 542),
            new EyeFrame(eyeTexture("eye5.png"), 485, 545),
            new EyeFrame(eyeTexture("eye6.png"), 486, 545),
            new EyeFrame(eyeTexture("eye7.png"), 482, 543)
    };

    // Номер файла для ступеней 0, 10, 20, ..., 100.
    private static final int[] FRAME_BY_STEP = {
            1, 1, 2, 2, 3, 4, 5, 6, 6, 7, 7
    };

    private static final float[] FADE_START_OPACITIES = new float[EYE_FRAMES.length];
    private static int targetFrame = -1;
    private static long fadeStartedAt;
    private static long lastRenderedAt;

    private DistortionHud() {
    }

    @SubscribeEvent
    public static void register(RegisterGuiLayersEvent event) {
        event.registerAboveAll(
                ResourceLocation.fromNamespaceAndPath(
                        TutorialMod.MOD_ID,
                        "distortion_hud"
                ),
                DistortionHud::render
        );
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            targetFrame = -1;
            return;
        }

        int valueTenths = DistortionClientState.getDistortionTenths();
        int step = valueTenths / TENTHS_PER_STEP;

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
        renderEye(graphics, left, top, width, height, FRAME_BY_STEP[step] - 1);
    }

    private static void renderEye(
            GuiGraphics graphics, int left, int top, int width, int height, int nextFrame
    ) {
        long now = Util.getMillis();
        if (targetFrame < 0 || now - lastRenderedAt > RENDER_GAP_RESET_MS) {
            Arrays.fill(FADE_START_OPACITIES, 0.0F);
            FADE_START_OPACITIES[nextFrame] = 1.0F;
            targetFrame = nextFrame;
            fadeStartedAt = now;
        } else if (nextFrame != targetFrame) {
            // Если ступень снова изменилась, продолжаем с текущей смеси кадров.
            float progress = fadeProgress(now);
            for (int i = 0; i < EYE_FRAMES.length; i++) {
                FADE_START_OPACITIES[i] = frameOpacity(i, progress);
            }
            targetFrame = nextFrame;
            fadeStartedAt = now;
        }
        lastRenderedAt = now;

        float progress = fadeProgress(now);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            for (int i = 0; i < EYE_FRAMES.length; i++) {
                float opacity = frameOpacity(i, progress);
                if (opacity > 0.0F) {
                    EyeFrame frame = EYE_FRAMES[i];
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, opacity);
                    graphics.blit(
                            frame.texture(),
                            left, top,
                            width, height,
                            0.0F, 0.0F,
                            frame.width(), frame.height(),
                            frame.width(), frame.height()
                    );
                }
            }
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }

    private static float fadeProgress(long now) {
        float t = Math.min(1.0F, (now - fadeStartedAt) / (float) FADE_DURATION_MS);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float frameOpacity(int frame, float progress) {
        float start = FADE_START_OPACITIES[frame];
        float end = frame == targetFrame ? 1.0F : 0.0F;
        return start + (end - start) * progress;
    }

    private static ResourceLocation eyeTexture(String fileName) {
        return ResourceLocation.fromNamespaceAndPath(
                TutorialMod.MOD_ID,
                "textures/gui/distortion/" + fileName
        );
    }

    private record EyeFrame(ResourceLocation texture, int width, int height) {
    }
}
