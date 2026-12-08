package com.mrgregles.bsp_inventorysync.compat;

import com.mrgregles.bsp_inventorysync.BSPInventorySync;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

/**
 * BSP-Region Guard, by reflection (no build dependency): only its world border, which Region Guard keeps for every
 * world, the Nether and the End included ({@code RegionGuardApi.get().regions().border(ServerLevel)}, a square
 * {@code Border(centerX, centerZ, size)}, or null when the world has none; API version 6 and later). Minecraft's own
 * border matches it only in the Overworld (Region Guard sets the other worlds' to unlimited), so graves read this one
 * as well (fix GB-1). Every miss is "no border": the grave rule then has Minecraft's border alone.
 *
 * <p>And whether a grave made at a spot is open to everyone at once (RG-IS1, Region Guard's D276 and D277:
 * {@code regions().gravesOpen(ServerLevel, BlockPos)}, API version 12 and later): true inside an arena during its battle,
 * or where an admin set the {@code graves-open} flag. Every miss (Region Guard missing or older, a failed call) is false:
 * the grave keeps the usual private time.
 */
public final class RegionGuard {
    public static final String MOD_ID = "bsp_region_guard";
    private static final String API = "com.mrgregles.bsp_region_guard.api.RegionGuardApi";
    private static final String SERVICE = "com.mrgregles.bsp_region_guard.api.RegionService";

    /** A world's border as edges: x from {@code minX} to {@code maxX}, z from {@code minZ} to {@code maxZ}, the whole height. */
    public record Square(double minX, double maxX, double minZ, double maxZ) {
        /** A square {@code size} blocks across around a centre, as Region Guard keeps it. */
        public static Square around(double centerX, double centerZ, double size) {
            double half = size / 2.0;
            return new Square(centerX - half, centerX + half, centerZ - half, centerZ + half);
        }
    }

    /** GameTests only: borders to use instead of Region Guard's, per world (the dev run has no Region Guard). */
    private static final Map<ResourceKey<Level>, Square> TEST_BORDERS = new ConcurrentHashMap<>();
    private static volatile boolean resolved;
    @Nullable private static Method get, regions, border, gravesOpen;
    private static volatile boolean failedOnce, gravesOpenFailedOnce;
    /** GameTests only: Region Guard's answer to {@link #gravesOpen}, instead of asking it. */
    @Nullable private static volatile BiPredicate<ServerLevel, BlockPos> testGravesOpen;

    private RegionGuard() {}

    /** GameTests only: act as if Region Guard had this border for the world; null to stop. */
    public static void borderForTests(ResourceKey<Level> world, @Nullable Square square) {
        if (square == null) {
            TEST_BORDERS.remove(world);
        } else {
            TEST_BORDERS.put(world, square);
        }
    }

    /** GameTests only: answer {@link #gravesOpen} with this instead of asking Region Guard; null to stop. */
    public static void gravesOpenForTests(@Nullable BiPredicate<ServerLevel, BlockPos> answer) {
        testGravesOpen = answer;
    }

    /**
     * Whether a grave made at this spot is open to everyone at once (RG-IS1): Region Guard's {@code graves-open} flag there,
     * set inside an arena while its battle runs. False when Region Guard is missing, older than API 12, or the call fails.
     * Server thread.
     */
    public static boolean gravesOpen(ServerLevel level, BlockPos pos) {
        BiPredicate<ServerLevel, BlockPos> forTests = testGravesOpen;
        if (forTests != null) {
            return forTests.test(level, pos);
        }
        if (net.minecraftforge.fml.ModList.get() == null || !net.minecraftforge.fml.ModList.get().isLoaded(MOD_ID)) {
            return false;
        }
        resolve();
        if (get == null || regions == null || gravesOpen == null) {
            return false;
        }
        Object service;
        try {
            Object api = Reflect.call(get, null);
            service = api == null ? null : Reflect.call(regions, api);
        } catch (RuntimeException e) {
            gravesOpenFailed(e);
            return false;
        }
        return ask(gravesOpen, service, level, pos);
    }

    /**
     * Region Guard's answer through {@code method} on {@code service}: false when there is no such method (Region Guard
     * older than API 12), no service, or the call fails (logged once). Public for the GameTests.
     */
    public static boolean ask(@Nullable Method method, @Nullable Object service, ServerLevel level, BlockPos pos) {
        if (method == null || service == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(Reflect.call(method, service, level, pos));
        } catch (RuntimeException e) {
            gravesOpenFailed(e);
            return false;
        }
    }

    private static void gravesOpenFailed(RuntimeException e) {
        if (!gravesOpenFailedOnce) {
            gravesOpenFailedOnce = true;
            BSPInventorySync.LOGGER.warn("BSP-InventorySync: Region Guard could not say whether a grave is open at once ({}); graves keep the usual private time", e.toString());
        }
    }

    /** Region Guard's border for the world, or null (no border there, Region Guard not installed, or it could not be read). */
    @Nullable
    public static Square border(ServerLevel level) {
        if (!TEST_BORDERS.isEmpty()) {
            Square forTests = TEST_BORDERS.get(level.dimension());
            if (forTests != null) {
                return forTests;
            }
        }
        if (net.minecraftforge.fml.ModList.get() == null || !net.minecraftforge.fml.ModList.get().isLoaded(MOD_ID)) {
            return null;
        }
        resolve();
        if (get == null || regions == null || border == null) {
            return null;
        }
        try {
            Object api = Reflect.call(get, null);
            Object service = api == null ? null : Reflect.call(regions, api);
            Object b = service == null ? null : Reflect.call(border, service, level);
            if (b == null) {
                return null;
            }
            double cx = ((Number) Reflect.call(b.getClass().getMethod("centerX"), b)).doubleValue();
            double cz = ((Number) Reflect.call(b.getClass().getMethod("centerZ"), b)).doubleValue();
            double size = ((Number) Reflect.call(b.getClass().getMethod("size"), b)).doubleValue();
            return size > 0 ? Square.around(cx, cz, size) : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (!failedOnce) {
                failedOnce = true;
                BSPInventorySync.LOGGER.warn("BSP-InventorySync: Region Guard's world border could not be read ({}); graves keep inside Minecraft's own border only", e.toString());
            }
            return null;
        }
    }

    private static synchronized void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        Class<?> api = Reflect.type(API);
        get = Reflect.method(api, "get");
        regions = Reflect.method(api, "regions");
        Class<?> service = Reflect.type(SERVICE);
        border = Reflect.method(service, "border", ServerLevel.class);
        gravesOpen = Reflect.method(service, "gravesOpen", ServerLevel.class, BlockPos.class);
        if (get == null || regions == null || border == null) {
            BSPInventorySync.LOGGER.warn("BSP-InventorySync: Region Guard is installed but its world border api was not found (RegionGuardApi.regions().border); "
                    + "graves keep inside Minecraft's own border only");
        }
        if (get != null && regions != null && gravesOpen == null) {
            BSPInventorySync.LOGGER.info("BSP-InventorySync: Region Guard is older than API 12 (no regions().gravesOpen); graves made during arena battles "
                    + "keep the usual private time");
        }
    }
}
