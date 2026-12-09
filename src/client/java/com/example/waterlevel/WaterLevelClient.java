package com.example.waterlevel;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Water Level
 *  - Always: shows the level of the water block under your crosshair.
 *  - Hold SNEAK: shows a number on every water surface block within RADIUS blocks.
 *      S = source block, 7 = next to the source (deepest flow) ... 1 = the very edge of a flow.
 *
 * The labels are drawn on the HUD at projected screen positions, so no custom world
 * rendering pipeline is needed.
 */
public class WaterLevelClient implements ClientModInitializer {
    private static final double REACH = 6.0;
    private static final int RADIUS = 8;
    private static final int MAX_LABELS = 120;

    @Override
    public void onInitializeClient() {
        HudElementRegistry.attachElementAfter(
                VanillaHudElements.CROSSHAIR,
                Identifier.fromNamespaceAndPath("waterlevel", "hud"),
                (graphics, deltaTracker) -> render(graphics, deltaTracker.getGameTimeDeltaPartialTick(false)));
    }

    private static void render(GuiGraphicsExtractor graphics, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui) return;

        drawCrosshairReadout(mc, graphics, partialTick);
        if (mc.player.isShiftKeyDown() && mc.options.getCameraType().isFirstPerson()) {
            drawAllLabels(mc, graphics, partialTick);
        }
    }

    // ---------- crosshair readout ----------

    private static String label(FluidState fluid) {
        return fluid.isSource() ? "S" : Integer.toString(fluid.getAmount());
    }

    private static void drawCrosshairReadout(Minecraft mc, GuiGraphicsExtractor graphics, float partialTick) {
        HitResult hit = mc.player.pick(REACH, partialTick, true); // true = also hit fluids
        if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) return;

        FluidState fluid = mc.level.getFluidState(blockHit.getBlockPos());
        if (fluid.isEmpty() || !fluid.is(FluidTags.WATER)) return;

        String text = fluid.isSource()
                ? "Water: Source"
                : "Water: " + fluid.getAmount() + "/7 (F3 level " + (8 - fluid.getAmount()) + ")";
        int x = (graphics.guiWidth() - mc.font.width(text)) / 2;
        int y = graphics.guiHeight() / 2 + 12;
        graphics.text(mc.font, text, x, y, fluid.isSource() ? 0xFF55FFFF : 0xFF55AAFF, true);
    }

    // ---------- floating labels ----------

    private static void drawAllLabels(Minecraft mc, GuiGraphicsExtractor graphics, float partialTick) {
        Level level = mc.level;
        Vec3 eye = mc.player.getEyePosition(partialTick);
        double yaw = Math.toRadians(mc.player.getViewYRot(partialTick));
        double pitch = Math.toRadians(mc.player.getViewXRot(partialTick));

        // camera basis (Minecraft: yaw 0 looks toward +Z, pitch>0 looks down)
        Vec3 f = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        Vec3 r = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3 u = r.cross(f);

        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        double tanHalfFov = Math.tan(Math.toRadians(mc.options.fov().get()) / 2.0);
        double aspect = (double) w / h;

        BlockPos center = mc.player.blockPosition();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
        int drawn = 0;

        for (int dx = -RADIUS; dx <= RADIUS && drawn < MAX_LABELS; dx++) {
            for (int dy = -RADIUS; dy <= RADIUS && drawn < MAX_LABELS; dy++) {
                for (int dz = -RADIUS; dz <= RADIUS && drawn < MAX_LABELS; dz++) {
                    pos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    FluidState fluid = level.getFluidState(pos);
                    if (fluid.isEmpty() || !fluid.is(FluidTags.WATER)) continue;

                    // only label the surface of the water
                    above.set(pos.getX(), pos.getY() + 1, pos.getZ());
                    if (!level.getFluidState(above).isEmpty()) continue;

                    Vec3 p = new Vec3(pos.getX() + 0.5,
                            pos.getY() + fluid.getHeight(level, pos) + 0.1,
                            pos.getZ() + 0.5);
                    Vec3 d = p.subtract(eye);
                    double zc = d.dot(f);
                    if (zc < 0.3) continue;

                    double ndcX = d.dot(r) / (zc * tanHalfFov * aspect);
                    double ndcY = d.dot(u) / (zc * tanHalfFov);
                    if (Math.abs(ndcX) > 1.0 || Math.abs(ndcY) > 1.0) continue;

                    // skip labels hidden behind solid blocks
                    BlockHitResult los = level.clip(new ClipContext(eye, p,
                            ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
                    if (los.getType() != HitResult.Type.MISS) continue;

                    String text = label(fluid);
                    int sx = (int) ((ndcX + 1.0) / 2.0 * w) - mc.font.width(text) / 2;
                    int sy = (int) ((1.0 - ndcY) / 2.0 * h) - 4;
                    graphics.text(mc.font, text, sx, sy, fluid.isSource() ? 0xFF55FFFF : 0xFFFFFF55, true);
                    drawn++;
                }
            }
        }
    }
}
