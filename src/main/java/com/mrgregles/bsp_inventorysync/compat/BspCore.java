package com.mrgregles.bsp_inventorysync.compat;

import com.mrgregles.bsp_inventorysync.BSPInventorySync;
import com.mrgregles.bsp_inventorysync.data.ItemRules;
import com.mrgregles.bsp_core.api.BspTransfer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Every call into BSP-Core, in one place. Only BSP-Core's {@code api} package is compiled against.
 * Two calls this mod needs are not in the api yet (requests R1 and R2 in the vault): until they land,
 * this adapter reaches them in this order, so a BSP-Core rename breaks one file:
 * <ol>
 * <li>the api method, looked up by reflection so the code compiles against today's BSP-Core and
 * switches over by itself the day it appears;</li>
 * <li>the internal {@code totem.TotemInventories} method, by reflection;</li>
 * <li>a fallback of this mod's own: the totem rule spelt out (the item {@code bsp_core:shatter_totem}
 * without a {@code Spent} tag), and {@link BspTransfer#handBack} for the hand-back.</li>
 * </ol>
 */
public final class BspCore {
    private static final ResourceLocation TOTEM_ITEM = ResourceLocation.parse("bsp_core:shatter_totem");
    private static final String TAG_SPENT = "Spent";
    private static final String API_TOTEMS = "com.mrgregles.bsp_core.api.BspTotems";
    private static final String INTERNAL_INVENTORIES = "com.mrgregles.bsp_core.totem.TotemInventories";

    @Nullable private static final MethodHandle IS_TOTEM;
    @Nullable private static final MethodHandle GIVE_BACK;
    private static final String IS_TOTEM_SOURCE;
    private static final String GIVE_BACK_SOURCE;

    static {
        MethodHandle is = find(API_TOTEMS, "isTotem", MethodType.methodType(boolean.class, ItemStack.class));
        String isSource = "api";
        if (is == null) {
            is = find(INTERNAL_INVENTORIES, "isTotem", MethodType.methodType(boolean.class, ItemStack.class));
            isSource = is == null ? "own rule" : "internal";
        }
        IS_TOTEM = is;
        IS_TOTEM_SOURCE = isSource;

        MethodHandle give = find(API_TOTEMS, "giveBack", MethodType.methodType(void.class, ServerPlayer.class, ItemStack.class));
        String giveSource = "api";
        if (give == null) {
            give = find(INTERNAL_INVENTORIES, "giveBack", MethodType.methodType(void.class, Player.class, ItemStack.class));
            giveSource = give == null ? "BspTransfer.handBack" : "internal";
        }
        GIVE_BACK = give;
        GIVE_BACK_SOURCE = giveSource;
    }

    private BspCore() {}

    // ------------------------------------------------------------------ raid kit gear (BSP-Core 1.30.0 and later)

    private static final String RAID_KITS = "com.mrgregles.bsp_core.api.BspRaidKits";
    /** BSP-Core's KIT mark on raid kit gear ({@code BspRaidKits.MARK_TAG}), or its name since 1.30.0 when BSP-Core is older. */
    static final String KIT_MARK = kitMark();
    /** How deep BSP-Core looks for a mark inside an item (a box, a bundle): compound levels, a list and its element counting as one. A picture is cleaned deeper still. */
    private static final int KIT_DEPTH = 8, STRIP_DEPTH = 32;
    @Nullable private static final MethodHandle IS_KIT = find(RAID_KITS, "isKitItem", MethodType.methodType(boolean.class, ItemStack.class));

    private static String kitMark() {
        Object v = Reflect.constant(Reflect.type(RAID_KITS), "MARK_TAG");
        return v instanceof String name && !name.isEmpty() ? name : "BspRaidKit";
    }

    /**
     * Whether the stack is raid kit gear or holds some (inside a backpack or a box), as BSP-Core sees it: its own
     * {@code BspRaidKits.isKitItem}, else the mark looked for the same way. Raid kit gear never leaves its raid.
     */
    public static boolean isKitGear(ItemStack stack) {
        if (stack.isEmpty() || !stack.hasTag()) {
            return false;
        }
        if (IS_KIT != null) {
            try {
                return (boolean) IS_KIT.invoke(stack);
            } catch (Throwable t) {
                if (!kitFailedOnce) {
                    kitFailedOnce = true;
                    BSPInventorySync.LOGGER.warn("BSP-InventorySync: BSP-Core's BspRaidKits.isKitItem failed ({}); raid kit gear is looked for by its mark", t.toString());
                }
            }
        }
        return holdsKitMark(stack.getTag(), 0);
    }

    private static volatile boolean kitFailedOnce;

    /** BSP-Core's own search ({@code RaidMark.holds}): the mark here, else in compounds and lists of compounds, {@link #KIT_DEPTH} levels down. */
    private static boolean holdsKitMark(CompoundTag t, int depth) {
        if (t.contains(KIT_MARK, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            return true;
        }
        if (depth >= KIT_DEPTH) {
            return false;
        }
        for (String key : t.getAllKeys()) {
            net.minecraft.nbt.Tag v = t.get(key);
            if (v instanceof CompoundTag c && holdsKitMark(c, depth + 1)) {
                return true;
            }
            if (v instanceof net.minecraft.nbt.ListTag l && l.getElementType() == net.minecraft.nbt.Tag.TAG_COMPOUND) {
                for (int i = 0; i < l.size(); i++) {
                    if (holdsKitMark(l.getCompound(i), depth + 1)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * A picture of the stack, for the top part of this mod's screens, which only shows items that live in the store: the
     * same stack without BSP-Core's KIT mark anywhere in it. Every tick BSP-Core hands a marked stack it finds in a screen's
     * slots to the player, so a marked picture would become a real copy while the store kept the original.
     */
    public static ItemStack picture(ItemStack stack) {
        ItemStack copy = stack.copy();
        CompoundTag tag = copy.getTag();
        if (tag != null && holdsMark(tag, STRIP_DEPTH)) {
            stripMark(tag, STRIP_DEPTH);
            if (tag.isEmpty()) {
                copy.setTag(null);
            }
        }
        return copy;
    }

    private static boolean holdsMark(net.minecraft.nbt.Tag t, int depth) {
        if (t instanceof CompoundTag c) {
            if (c.contains(KIT_MARK, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                return true;
            }
            if (depth > 0) {
                for (String key : c.getAllKeys()) {
                    if (holdsMark(c.get(key), depth - 1)) {
                        return true;
                    }
                }
            }
        } else if (t instanceof net.minecraft.nbt.ListTag l && depth > 0) {
            for (net.minecraft.nbt.Tag e : l) {
                if (holdsMark(e, depth - 1)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void stripMark(net.minecraft.nbt.Tag t, int depth) {
        if (t instanceof CompoundTag c) {
            c.remove(KIT_MARK);
            if (depth > 0) {
                for (String key : List.copyOf(c.getAllKeys())) {
                    stripMark(c.get(key), depth - 1);
                }
            }
        } else if (t instanceof net.minecraft.nbt.ListTag l && depth > 0) {
            for (net.minecraft.nbt.Tag e : l) {
                stripMark(e, depth - 1);
            }
        }
    }

    @Nullable
    private static MethodHandle find(String className, String method, MethodType type) {
        try {
            Class<?> cls = Class.forName(className);
            return MethodHandles.publicLookup().findStatic(cls, method, type);
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException | LinkageError e) {
            return null; // LinkageError: a BSP-Core class that failed to load must never break this class (it carries the totem rules)
        }
    }

    /** Called once when the mod loads: the live-totem rule joins the items a snapshot never carries (D4). */
    public static void install() {
        ItemRules.addExclusion(BspCore::isLiveTotem);
        BSPInventorySync.LOGGER.info("BSP-InventorySync: BSP-Core totem rule via {}, hand-back via {}", IS_TOTEM_SOURCE, GIVE_BACK_SOURCE);
    }

    /** Where the two calls come from today ("api", "internal" or the fallback); for {@code /invsync status} and the tests. */
    public static String sources() {
        return "isTotem=" + IS_TOTEM_SOURCE + ", giveBack=" + GIVE_BACK_SOURCE;
    }

    /** A real Shatter Totem: the item, and not a spent husk. Never written into a snapshot. */
    public static boolean isLiveTotem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (IS_TOTEM != null) {
            try {
                return (boolean) IS_TOTEM.invoke(stack);
            } catch (Throwable t) {
                BSPInventorySync.LOGGER.error("BSP-InventorySync: BSP-Core isTotem failed; using the fallback rule", t);
            }
        }
        Item item = ForgeRegistries.ITEMS.getValue(TOTEM_ITEM);
        if (item == null || !stack.is(item)) {
            return false;
        }
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.getBoolean(TAG_SPENT);
    }

    /** BSP-Core's own entity for a dropped totem (not an {@code ItemEntity}), by reflection; null on a BSP-Core without it. */
    @Nullable private static final Class<?> TOTEM_ENTITY = Reflect.type("com.mrgregles.bsp_core.totem.ShatterTotemItemEntity");
    @Nullable private static final java.lang.reflect.Method TOTEM_ENTITY_ITEM = Reflect.method(TOTEM_ENTITY, "getItem");

    /**
     * A live Shatter Totem lying in the world: BSP-Core's dropped-totem entity (which places itself after its timer), or
     * a plain item entity holding one. A grave never takes the spot such a totem lies on.
     */
    public static boolean isDroppedTotem(net.minecraft.world.entity.Entity entity) {
        if (entity instanceof net.minecraft.world.entity.item.ItemEntity item) {
            return isLiveTotem(item.getItem());
        }
        if (TOTEM_ENTITY != null && TOTEM_ENTITY.isInstance(entity)) {
            Object stack = TOTEM_ENTITY_ITEM == null ? null : Reflect.call(TOTEM_ENTITY_ITEM, entity);
            return !(stack instanceof ItemStack s) || isLiveTotem(s); // its own entity: a totem unless it says otherwise
        }
        return false;
    }

    /**
     * Takes every live totem out of the player's inventory (main, armour, offhand) and off the cursor,
     * and returns them. Used just before a restore is applied, so a totem BSP-Core handed back a few
     * ticks after login is kept and put back afterwards instead of being overwritten (D4).
     */
    public static List<ItemStack> takeLiveTotems(ServerPlayer player) {
        List<ItemStack> taken = new ArrayList<>();
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (isLiveTotem(stack)) {
                taken.add(stack.copy());
                inv.setItem(i, ItemStack.EMPTY);
            }
        }
        ItemStack cursor = player.containerMenu.getCarried();
        if (isLiveTotem(cursor)) {
            taken.add(cursor.copy());
            player.containerMenu.setCarried(ItemStack.EMPTY);
        }
        // the ender chest too: a totem never goes into a snapshot, so the restore would clear it away there
        net.minecraft.world.inventory.PlayerEnderChestContainer ender = player.getEnderChestInventory();
        for (int i = 0; i < ender.getContainerSize(); i++) {
            ItemStack stack = ender.getItem(i);
            if (isLiveTotem(stack)) {
                taken.add(stack.copy());
                ender.setItem(i, ItemStack.EMPTY);
            }
        }
        return taken;
    }

    /** Puts a totem back through BSP-Core: the hand slot, then any free slot, never dropped. */
    public static void giveBack(ServerPlayer player, ItemStack totem) {
        if (GIVE_BACK != null) {
            try {
                GIVE_BACK.invoke(player, totem);
                return;
            } catch (Throwable t) {
                BSPInventorySync.LOGGER.error("BSP-InventorySync: BSP-Core giveBack failed; using BspTransfer.handBack", t);
            }
        }
        BspTransfer.handBack(player, List.of(totem), "message.bsp_core.transfer.returned");
    }

    /**
     * A value of BSP-Core's server config ({@code storage.*}), by the name of the field on its
     * {@code BSPConfig} class ({@code STORAGE_SERVER_ID}, {@code STORAGE_HOST}, ...). Empty when the
     * field is missing or the config is not loaded. Reflection, because the config is not in the api;
     * every caller has a fallback of its own.
     */
    public static <T> java.util.Optional<T> storageSetting(String field, Class<T> type) {
        try {
            Object value = Class.forName("com.mrgregles.bsp_core.BSPConfig").getField(field).get(null);
            if (value instanceof net.minecraftforge.common.ForgeConfigSpec.ConfigValue<?> cv) {
                Object got = cv.get();
                return type.isInstance(got) ? java.util.Optional.of(type.cast(got)) : java.util.Optional.empty();
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            BSPInventorySync.LOGGER.debug("BSP-InventorySync: BSP-Core setting {} not readable: {}", field, e.toString());
        }
        return java.util.Optional.empty();
    }

    /** BSP-Core's {@code storage.serverId}, if set. */
    public static java.util.Optional<String> serverId() {
        return storageSetting("STORAGE_SERVER_ID", String.class).filter(s -> !s.isEmpty());
    }

    /** Whether BSP-Core has a server transfer in progress for the player (announced by BSP-Teleport). */
    public static boolean isTransferring(UUID player) {
        return BspTransfer.isTransferring(player);
    }
}
