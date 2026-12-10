package com.mrgregles.bsp_inventorysync.gametest;

import com.mrgregles.bsp_core.api.BspRaidKits;
import com.mrgregles.bsp_inventorysync.BSPInventorySync;
import com.mrgregles.bsp_inventorysync.give.GiveService;
import com.mrgregles.bsp_inventorysync.give.WaitingMenu;
import com.mrgregles.bsp_inventorysync.grave.GraveContents;
import com.mrgregles.bsp_inventorysync.grave.GraveMenu;
import com.mrgregles.bsp_inventorysync.grave.GraveService;
import com.mrgregles.bsp_inventorysync.grave.WorldGraveStore;
import com.mrgregles.bsp_inventorysync.storage.Grave;
import com.mrgregles.bsp_inventorysync.storage.MemoryStore;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Raid kit gear in graves and the waiting-items popup (Region Guard's extraction raids, BSP-Core's raid kits, 1.30.0 and later). Raid kit
 * gear carries BSP-Core's KIT mark ({@code BspRaidKit}); every tick BSP-Core takes any marked stack out of an open screen's slots
 * that are not the player's own and gives it to the player ({@code RaidKitGuard.ejectFromForeignSlots}). The top part of this
 * mod's screens only shows pictures of what lives in the store, so a marked picture would be handed out as a real copy while the
 * store kept the original. The pictures carry no mark; taking hands over the real, marked stack. These tests run BSP-Core's own
 * check, from the BSP-Core this mod is built and run against.
 */
@GameTestHolder(BSPInventorySync.MODID)
@PrefixGameTestTemplate(false)
public class KitGearTests {
    private static final String EMPTY = "empty";

    /** A stack carrying BSP-Core's KIT mark, as BSP-Core writes it. */
    static ItemStack marked(ItemStack stack) {
        CompoundTag mark = new CompoundTag();
        mark.putString("kit", "test_kit");
        stack.getOrCreateTag().put(BspRaidKits.MARK_TAG, mark);
        return stack;
    }

    /** A shulker box holding one marked stack: marked itself as far as BSP-Core is concerned (it looks inside). */
    static ItemStack boxHolding(ItemStack inside) {
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        CompoundTag item = inside.save(new CompoundTag());
        item.putByte("Slot", (byte) 0);
        ListTag items = new ListTag();
        items.add(item);
        CompoundTag be = new CompoundTag();
        be.put("Items", items);
        box.getOrCreateTag().put("BlockEntityTag", be);
        return box;
    }

    /** BSP-Core's own tick check on the player's open screen. */
    static void bspCoreTick(GameTestHelper h, ServerPlayer p) {
        try {
            Method eject = Class.forName("com.mrgregles.bsp_core.raid.RaidKitGuard").getMethod("ejectFromForeignSlots", ServerPlayer.class);
            eject.invoke(null, p);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw new AssertionError("BSP-Core's RaidKitGuard.ejectFromForeignSlots failed: " + e.getCause(), e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("BSP-Core's RaidKitGuard.ejectFromForeignSlots (1.30.0 and later) is needed for this test: " + e);
        }
    }

    /** Marked stacks the player holds: inventory, cursor, and lying at their feet. */
    static int markedHeld(GameTestHelper h, ServerPlayer p) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            if (BspRaidKits.isKitItem(p.getInventory().getItem(i))) {
                n++;
            }
        }
        if (BspRaidKits.isKitItem(p.containerMenu.getCarried())) {
            n++;
        }
        for (ItemEntity e : h.getLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(4))) {
            if (BspRaidKits.isKitItem(e.getItem())) {
                n++;
            }
        }
        return n;
    }

    static int markedInGrave(GraveService graves, Grave g) {
        Grave now = graves.local().grave(g.id()).join().orElseThrow();
        return (int) GraveContents.of(now).entries().stream().filter(e -> BspRaidKits.isKitItem(e.stack())).count();
    }

    /** A mock player standing in the test's own box, so items BSP-Core might drop at their feet stay apart from other tests'. */
    static ServerPlayer player(GameTestHelper h, int x, int z) {
        ServerPlayer p = TestPlayers.mockServerPlayer(h);
        BlockPos abs = h.absolutePos(new BlockPos(x, 1, z));
        p.moveTo(abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5);
        return p;
    }

    // ------------------------------------------------------------------ graves

    @GameTest(template = EMPTY)
    public static void opening_a_grave_with_raid_kit_gear_copies_nothing_and_taking_hands_over_the_real_gear(GameTestHelper h) {
        GraveService graves = new GraveService(h.getLevel().getServer(), new WorldGraveStore(), () -> null, 2);
        graves.setPrivateMs(0);
        ServerPlayer raider = TestPlayers.mockServerPlayer(h), looter = TestPlayers.mockServerPlayer(h);
        h.setBlock(new BlockPos(3, 0, 3), Blocks.STONE);
        BlockPos abs = h.absolutePos(new BlockPos(3, 1, 3));
        raider.moveTo(abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5);
        looter.moveTo(abs.getX() + 1.5, abs.getY(), abs.getZ() + 0.5);
        List<ItemEntity> drops = new ArrayList<>();
        for (ItemStack s : List.of(marked(new ItemStack(Items.DIAMOND_SWORD)), boxHolding(marked(new ItemStack(Items.GOLDEN_APPLE, 3))),
                new ItemStack(Items.BREAD, 5))) {
            drops.add(new ItemEntity(h.getLevel(), raider.getX(), raider.getY(), raider.getZ(), s));
        }
        graves.recordLayout(raider, h.getLevel().damageSources().fall());
        Grave g = graves.onDrops(raider, h.getLevel().damageSources().fall(), drops, System.currentTimeMillis());
        h.assertTrue(g != null && markedInGrave(graves, g) == 2, "the grave holds the sword and the box, still marked");

        GraveMenu menu = graves.access().open(looter, g.id(), false, h.getLevel().dimension(), abs).join();
        h.assertTrue(menu != null && looter.containerMenu == menu, "the looter opens it");
        // BSP-Core's check, every tick, and again after every redraw: nothing to hand out
        for (int round = 0; round < 3; round++) {
            bspCoreTick(h, looter);
            menu.clicked(GraveMenu.INFO, 0, ClickType.PICKUP, looter); // a click redraws the pictures
        }
        h.assertTrue(markedHeld(h, looter) == 0, "BSP-Core handed out no copy: " + markedHeld(h, looter) + " marked stack(s) now held, grave still holds "
                + markedInGrave(graves, g));
        h.assertTrue(markedInGrave(graves, g) == 2, "and the grave still holds both");
        int pictures = 0;
        for (int i = 0; i < GraveMenu.ITEMS; i++) {
            ItemStack shown = menu.getSlot(i).getItem();
            if (!shown.isEmpty()) {
                pictures++;
                h.assertTrue(!BspRaidKits.isKitItem(shown), "no picture carries the mark: " + shown + " " + shown.getTag());
                h.assertTrue(shown.getItem() != Items.SHULKER_BOX || shown.getTag().contains("BlockEntityTag"), "the box picture keeps its contents: " + shown.getTag());
            }
        }
        h.assertTrue(pictures == 3, "all three stacks are shown: " + pictures);

        // taking hands over the real, marked stacks
        menu.clicked(GraveMenu.TAKE_ALL, 0, ClickType.PICKUP, looter);
        h.assertTrue(markedHeld(h, looter) == 2, "Take all gives the real, marked sword and box: " + markedHeld(h, looter));
        h.assertTrue(graves.local().grave(g.id()).join().map(Grave::empty).orElse(true), "the grave is empty");
        bspCoreTick(h, looter);
        h.assertTrue(markedHeld(h, looter) == 2, "BSP-Core leaves the gear in the looter's own inventory");
        looter.closeContainer();
        h.succeed();
    }

    // ------------------------------------------------------------------ a grave taken from on another server

    private static Grave noSpotGrave(MemoryStore memory, ServerPlayer owner, String serverId, ItemStack... stacks) {
        List<GraveContents.Entry> entries = new ArrayList<>();
        for (ItemStack s : stacks) {
            entries.add(new GraveContents.Entry("", s));
        }
        long now = System.currentTimeMillis();
        Grave g = new Grave(java.util.UUID.randomUUID(), owner.getUUID(), owner.getGameProfile().getName(), serverId, "minecraft:overworld", 0, -70, 0, false,
                now, now, 0, 0, entries.size(), 0, new GraveContents(entries, new CompoundTag()).encode());
        memory.addGrave(g).join();
        return g;
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void raid_kit_gear_stays_behind_when_a_grave_from_another_server_is_recovered(GameTestHelper h) {
        MemoryStore memory = new MemoryStore();
        com.mrgregles.bsp_inventorysync.sync.SyncService syncB = new com.mrgregles.bsp_inventorysync.sync.SyncService(h.getLevel().getServer(), memory, "b");
        GraveService onB = new GraveService(h.getLevel().getServer(), new WorldGraveStore(), () -> syncB, 2);
        ServerPlayer owner = player(h, 2, 2);
        Grave fromRaid = noSpotGrave(memory, owner, "raid", marked(new ItemStack(Items.NETHERITE_SWORD)), new ItemStack(Items.BREAD, 4));
        Grave fromHere = noSpotGrave(memory, owner, "b", marked(new ItemStack(Items.SHIELD)));
        h.assertTrue(onB.access().raidGearStaysBehind(fromRaid) && !onB.access().raidGearStaysBehind(fromHere), "a grave of another server, and one of this server");
        GraveMenu menu = onB.access().open(owner, fromRaid.id(), false, null, null).join();
        h.assertTrue(menu != null, "recovered by its owner on server b");
        menu.clicked(GraveMenu.TAKE_ALL, 0, ClickType.PICKUP, owner);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(memory.grave(fromRaid.id()).join().map(Grave::empty).orElse(false), "the raid server's grave is emptied"))
                .thenExecute(() -> {
                    h.assertTrue(owner.getInventory().countItem(Items.BREAD) == 4, "the bread is handed over");
                    h.assertTrue(markedHeld(h, owner) == 0 && owner.getInventory().countItem(Items.NETHERITE_SWORD) == 0, "the raid kit sword is not: it stays behind");
                    owner.closeContainer();
                    GraveMenu here = onB.access().open(owner, fromHere.id(), false, null, null).join();
                    h.assertTrue(here != null, "a grave of server b opens");
                    here.clicked(GraveMenu.TAKE_ALL, 0, ClickType.PICKUP, owner);
                })
                .thenWaitUntil(() -> h.assertTrue(memory.grave(fromHere.id()).join().map(Grave::empty).orElse(false), "emptied"))
                .thenExecute(() -> {
                    h.assertTrue(owner.getInventory().countItem(Items.SHIELD) == 1 && markedHeld(h, owner) == 1, "raid kit gear of this server's own grave is handed over");
                    owner.closeContainer();
                })
                .thenSucceed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void a_full_inventory_still_leaves_kit_gear_behind_and_keeps_the_rest_waiting(GameTestHelper h) {
        MemoryStore memory = new MemoryStore();
        com.mrgregles.bsp_inventorysync.sync.SyncService syncB = new com.mrgregles.bsp_inventorysync.sync.SyncService(h.getLevel().getServer(), memory, "b");
        GraveService onB = new GraveService(h.getLevel().getServer(), new WorldGraveStore(), () -> syncB, 2);
        ServerPlayer owner = player(h, 2, 2);
        for (int i = 0; i < 36; i++) {
            owner.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
        }
        Grave g = noSpotGrave(memory, owner, "raid", boxHolding(marked(new ItemStack(Items.ENDER_PEARL, 4))), new ItemStack(Items.BREAD, 4));
        GraveMenu menu = onB.access().open(owner, g.id(), false, null, null).join();
        h.assertTrue(menu != null, "recovered on server b");
        menu.clicked(GraveMenu.TAKE_ALL, 0, ClickType.PICKUP, owner);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(memory.grave(g.id()).join().map(Grave::stacks).orElse(-1) == 1, "the box (kit gear inside) is gone without needing room"))
                .thenExecute(() -> {
                    Grave left = memory.grave(g.id()).join().orElseThrow();
                    h.assertTrue(GraveContents.of(left).entries().get(0).stack().is(Items.BREAD), "the bread waits in the grave for room");
                    h.assertTrue(markedHeld(h, owner) == 0, "nothing marked reached the owner");
                    owner.closeContainer();
                })
                .thenSucceed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void an_admin_return_counts_only_what_was_handed_over(GameTestHelper h) {
        MemoryStore memory = new MemoryStore();
        com.mrgregles.bsp_inventorysync.sync.SyncService syncB = new com.mrgregles.bsp_inventorysync.sync.SyncService(h.getLevel().getServer(), memory, "b");
        GraveService onB = new GraveService(h.getLevel().getServer(), new WorldGraveStore(), () -> syncB, 2);
        ServerPlayer owner = TestPlayers.mockServerPlayer(h);
        BlockPos abs = h.absolutePos(new BlockPos(4, 1, 4));
        owner.moveTo(abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5);
        long now = System.currentTimeMillis();
        syncB.onLogin(owner, now);
        syncB.tick(now);
        Grave g = noSpotGrave(memory, owner, "raid", marked(new ItemStack(Items.DIAMOND_SWORD)), marked(new ItemStack(Items.SHIELD)), new ItemStack(Items.BREAD, 4));
        java.util.concurrent.CompletableFuture<com.mrgregles.bsp_inventorysync.api.GraveReturn> f = onB.access().giveBack(owner, g.id(), "Admin");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(f.isDone(), "answered"))
                .thenExecute(() -> {
                    com.mrgregles.bsp_inventorysync.api.GraveReturn r = f.join();
                    h.assertTrue(r.returned() == 1 && r.left() == 0, "one stack returned (the bread), the two kit stacks removed, nothing left: " + r);
                    h.assertTrue(r.message().contains(": 1 stack(s)"), "the admin is told 1: " + r.message());
                    h.assertTrue(owner.getInventory().countItem(Items.BREAD) == 4 && markedHeld(h, owner) == 0, "the bread arrived, the kit gear did not");
                    h.assertTrue(memory.grave(g.id()).join().map(Grave::empty).orElse(false), "the grave is empty");
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------ the admin's inventory editor

    @GameTest(template = EMPTY)
    public static void an_admin_who_leaves_holding_the_editors_cursor_keeps_nothing(GameTestHelper h) {
        MemoryStore store = new MemoryStore();
        com.mrgregles.bsp_inventorysync.sync.SyncService hub = new com.mrgregles.bsp_inventorysync.sync.SyncService(h.getLevel().getServer(), store, "hub");
        ServerPlayer admin = player(h, 1, 1), target = player(h, 5, 5);
        long now = System.currentTimeMillis();
        hub.onLogin(admin, now);
        hub.tick(now);
        target.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 64));
        com.mrgregles.bsp_inventorysync.editor.EditorSession session = new com.mrgregles.bsp_inventorysync.editor.EditorSession(target, List.of());
        com.mrgregles.bsp_inventorysync.editor.EditorMenu menu = new com.mrgregles.bsp_inventorysync.editor.EditorMenu(1, admin, session, () -> { });
        admin.containerMenu = menu;
        menu.clicked(27, 0, ClickType.PICKUP, admin); // the target's diamonds onto the editor's cursor
        h.assertTrue(menu.getCarried().is(Items.DIAMOND) && session.cursor().is(Items.DIAMOND), "on the editor's cursor");
        CompoundTag saved = new CompoundTag();
        new com.mrgregles.bsp_inventorysync.data.vanilla.InventoryModule().save(admin, saved);
        h.assertTrue(!saved.contains("Cursor"), "an auto-save never writes the editor's cursor as the admin's: " + saved.getAllKeys());
        hub.onLogout(admin).join(); // the admin disconnects with the screen open
        h.assertTrue(admin.getInventory().countItem(Items.DIAMOND) == 0, "the admin's inventory never receives it");
        CompoundTag root = com.mrgregles.bsp_inventorysync.data.PlayerSnapshotCodec.decode(store.latest(admin.getUUID()).join().orElseThrow().data());
        CompoundTag inv = com.mrgregles.bsp_inventorysync.data.PlayerSnapshotCodec.module(root, com.mrgregles.bsp_inventorysync.data.vanilla.InventoryModule.ID);
        h.assertTrue(inv != null && !inv.contains("Cursor") && !inv.toString().contains("minecraft:diamond\""), "nor does the saved snapshot: " + inv);
        h.assertTrue(target.getInventory().getItem(0).is(Items.DIAMOND), "the target keeps their diamonds (nothing confirmed)");
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void editing_a_raiders_inventory_hands_the_admin_no_copy_of_their_kit_gear(GameTestHelper h) {
        ServerPlayer admin = player(h, 1, 1), raider = player(h, 5, 5);
        raider.getInventory().setItem(0, marked(new ItemStack(Items.DIAMOND_SWORD)));
        com.mrgregles.bsp_inventorysync.editor.EditorSession session = new com.mrgregles.bsp_inventorysync.editor.EditorSession(raider, List.of());
        com.mrgregles.bsp_inventorysync.editor.EditorMenu menu = new com.mrgregles.bsp_inventorysync.editor.EditorMenu(1, admin, session, () -> { });
        admin.containerMenu = menu;
        ItemStack shown = ItemStack.EMPTY;
        for (int i = 0; i < 54; i++) {
            if (menu.getSlot(i).getItem().is(Items.DIAMOND_SWORD)) {
                shown = menu.getSlot(i).getItem();
            }
        }
        h.assertTrue(!shown.isEmpty() && !BspRaidKits.isKitItem(shown), "the sword is shown without the mark: " + shown + " " + shown.getTag());
        bspCoreTick(h, admin);
        bspCoreTick(h, admin);
        h.assertTrue(markedHeld(h, admin) == 0, "BSP-Core handed the admin no copy: " + markedHeld(h, admin));
        h.assertTrue(BspRaidKits.isKitItem(raider.getInventory().getItem(0)), "the raider still has their marked sword");
        admin.containerMenu = admin.inventoryMenu;
        h.succeed();
    }

    // ------------------------------------------------------------------ the waiting-items popup

    @GameTest(template = EMPTY)
    public static void the_waiting_items_popup_shows_raid_kit_gear_without_handing_out_copies(GameTestHelper h) {
        MemoryStore store = new MemoryStore();
        GiveService hub = new GiveService(h.getLevel().getServer(), store, "hub", 5_000);
        ServerPlayer p = player(h, 3, 3);
        for (int i = 0; i < 36; i++) {
            p.getInventory().setItem(i, new ItemStack(Items.DIRT, 64)); // no room: it waits, and the popup opens
        }
        hub.give(p, p.getUUID(), marked(new ItemStack(Items.IRON_CHESTPLATE)), 1, "Admin").join();
        h.assertTrue(p.containerMenu instanceof WaitingMenu, "the popup opened: " + p.containerMenu);
        WaitingMenu menu = (WaitingMenu) p.containerMenu;
        bspCoreTick(h, p);
        bspCoreTick(h, p);
        h.assertTrue(markedHeld(h, p) == 0, "BSP-Core handed out no copy: " + markedHeld(h, p));
        h.assertTrue(!menu.getSlot(0).getItem().isEmpty() && !BspRaidKits.isKitItem(menu.getSlot(0).getItem()), "shown without the mark: " + menu.getSlot(0).getItem());
        h.assertTrue(store.gives(List.of(p.getUUID())).join().size() == 1, "it still waits");
        p.getInventory().setItem(0, ItemStack.EMPTY);
        menu.clicked(WaitingMenu.DEPOSIT, 0, ClickType.PICKUP, p);
        h.assertTrue(BspRaidKits.isKitItem(p.getInventory().getItem(0)) && markedHeld(h, p) == 1, "Deposit gives the real, marked chestplate: " + p.getInventory().getItem(0));
        h.succeed();
    }
}
