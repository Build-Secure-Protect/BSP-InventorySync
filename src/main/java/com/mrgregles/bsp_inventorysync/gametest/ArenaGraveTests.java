package com.mrgregles.bsp_inventorysync.gametest;

import com.mrgregles.bsp_inventorysync.BSPInventorySync;
import com.mrgregles.bsp_inventorysync.compat.RegionGuard;
import com.mrgregles.bsp_inventorysync.grave.GraveBlockEntity;
import com.mrgregles.bsp_inventorysync.grave.GraveMenu;
import com.mrgregles.bsp_inventorysync.grave.GraveService;
import com.mrgregles.bsp_inventorysync.grave.GraveText;
import com.mrgregles.bsp_inventorysync.grave.WorldGraveStore;
import com.mrgregles.bsp_inventorysync.storage.Grave;
import com.mrgregles.bsp_inventorysync.storage.MemoryStore;
import com.mrgregles.bsp_inventorysync.sync.SyncService;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Region Guard's request RG-IS1 (its D276 and D277): during an arena battle a death that is not a PvP kill still makes
 * a grave, open to everyone at once; a PvP kill still makes none; outside battles graves are as before. Region Guard is
 * asked at the death spot ({@code RegionGuard.gravesOpen}), the answer stored with the grave ({@code publicAt}), so the
 * grave stays open through its block, through /grave, on other servers and after a restart. Region Guard is not in the
 * dev run: its answer comes from the test hook, which is the whole server's, so every test here runs in a batch of
 * its own (batches run one after another) and clears the hook before it ends.
 */
@GameTestHolder(BSPInventorySync.MODID)
@PrefixGameTestTemplate(false)
public class ArenaGraveTests {
    private static final String EMPTY = "empty";
    private static final long HOUR = 3_600_000L;

    private static GraveService service(GameTestHelper h) {
        GraveService g = new GraveService(h.getLevel().getServer(), new WorldGraveStore(), () -> null, 2);
        g.setPrivateMs(HOUR);
        return g;
    }

    /** Region Guard answering true at {@code openAt} only; every spot it is asked about goes into {@code asked}. */
    private static void battleAt(BlockPos openAt, List<BlockPos> asked) {
        RegionGuard.gravesOpenForTests((level, pos) -> {
            asked.add(pos.immutable());
            return pos.equals(openAt);
        });
    }

    private static List<ItemEntity> drops(GameTestHelper h, ServerPlayer p, ItemStack... stacks) {
        List<ItemEntity> out = new ArrayList<>();
        for (ItemStack s : stacks) {
            out.add(new ItemEntity(h.getLevel(), p.getX(), p.getY(), p.getZ(), s.copy()));
        }
        return out;
    }

    /** The player stands on stone at the relative spot and dies of a fall there at {@code now}. */
    private static Grave fallAt(GameTestHelper h, GraveService graves, ServerPlayer p, int x, int z, long now) {
        h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        BlockPos abs = h.absolutePos(new BlockPos(x, 1, z));
        p.moveTo(abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5);
        DamageSource fall = h.getLevel().damageSources().fall();
        graves.recordLayout(p, fall);
        return graves.onDrops(p, fall, drops(h, p, new ItemStack(Items.DIAMOND, 4)), now);
    }

    private static BlockPos at(Grave g) {
        return new BlockPos(g.x(), g.y(), g.z());
    }

    // ------------------------------------------------------------------ a battle's grave

    @GameTest(template = EMPTY, batch = "rgis1_1")
    public static void a_non_pvp_death_in_an_arena_battle_makes_a_grave_anyone_may_open_at_once(GameTestHelper h) {
        GraveService graves = service(h);
        ServerPlayer owner = TestPlayers.mockServerPlayer(h), other = TestPlayers.mockServerPlayer(h);
        List<BlockPos> asked = new CopyOnWriteArrayList<>();
        BlockPos deathSpot = h.absolutePos(new BlockPos(3, 1, 3));
        battleAt(deathSpot, asked);
        try {
            long now = System.currentTimeMillis();
            Grave g = fallAt(h, graves, owner, 3, 3, now);
            h.assertTrue(g != null && g.placed(), "a grave stands: " + g);
            h.assertTrue(asked.equals(List.of(deathSpot)), "Region Guard asked once, at the death spot: " + asked);
            h.assertTrue(g.publicAt() == now && g.opensAt(HOUR) == now, "public from the death: " + g.publicAt() + " vs " + now);

            // the headstone
            GraveBlockEntity be = (GraveBlockEntity) h.getLevel().getBlockEntity(at(g));
            h.assertTrue(be != null && be.publicAt() == now, "the headstone is public from the death: " + (be == null ? null : be.publicAt()));
            GraveText.Lines theirs = GraveText.lines(other.getUUID(), owner.getUUID(), "Steve", be.publicAt(), now);
            h.assertTrue(theirs.mayOpen() && theirs.status().equals("Right-click to open"), "anyone else reads Right-click to open: " + theirs);

            // the owner is told
            String told = GraveService.deathLine(g).getString();
            h.assertTrue(told.endsWith(". Anyone may open it now."), "the owner is told: " + told);

            // the rule, through /grave and through the block
            h.assertTrue(graves.access().mayOpen(other.getUUID(), g, now), "anyone may open it");
            GraveMenu byCommand = graves.access().open(other, g.id(), false, null, null).join();
            h.assertTrue(byCommand != null, "someone else opens it by id (no block)");
            other.closeContainer();
            other.moveTo(g.x() + 0.5, g.y(), g.z() + 1.5);
            graves.access().openAt(other, h.getLevel(), at(g));
            h.assertTrue(other.containerMenu instanceof GraveMenu, "and by a right-click on its headstone");
            other.closeContainer();

            // after a restart: the world's data keeps the time
            Grave stored = graves.local().grave(g.id()).join().orElseThrow();
            WorldGraveStore reloaded = WorldGraveStore.load(graves.local().save(new CompoundTag()));
            Grave back = reloaded.grave(g.id()).join().orElseThrow();
            h.assertTrue(back.publicAt() == now && stored.publicAt() == now, "kept in the world's data: " + back.publicAt());
            h.assertTrue(graves.access().mayOpen(other.getUUID(), back, now), "and still open to anyone after it");

            // the stored time wins over a headstone that shows a later one
            be.setGrave(g.id(), owner.getUUID(), "Steve", now, now + HOUR);
            graves.access().openAt(other, h.getLevel(), at(g));
            h.assertTrue(other.containerMenu instanceof GraveMenu, "a headstone saying an hour still opens for anyone");
            other.closeContainer();
        } finally {
            RegionGuard.gravesOpenForTests(null);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY, batch = "rgis1_2")
    public static void the_same_death_outside_a_battle_keeps_the_private_hour(GameTestHelper h) {
        GraveService graves = service(h);
        ServerPlayer owner = TestPlayers.mockServerPlayer(h), other = TestPlayers.mockServerPlayer(h);
        List<BlockPos> asked = new CopyOnWriteArrayList<>();
        battleAt(h.absolutePos(new BlockPos(6, 1, 6)), asked); // a battle somewhere else
        try {
            long now = System.currentTimeMillis();
            Grave g = fallAt(h, graves, owner, 2, 2, now);
            h.assertTrue(g != null && g.placed(), "a grave stands: " + g);
            h.assertTrue(asked.size() == 1, "Region Guard was asked, and said no: " + asked);
            h.assertTrue(g.publicAt() == 0 && g.opensAt(HOUR) == now + HOUR, "the usual rule: " + g.publicAt());
            GraveBlockEntity be = (GraveBlockEntity) h.getLevel().getBlockEntity(at(g));
            h.assertTrue(be != null && be.publicAt() == now + HOUR, "the headstone says public in an hour");
            h.assertTrue(!GraveText.lines(other.getUUID(), owner.getUUID(), "Steve", be.publicAt(), now).mayOpen(), "anyone else waits");
            h.assertTrue(!GraveService.deathLine(g).getString().contains("Anyone may open"), "the owner hears nothing new");
            h.assertTrue(!graves.access().mayOpen(other.getUUID(), g, now) && graves.access().mayOpen(owner.getUUID(), g, now), "only its owner for the hour");
            h.assertTrue(graves.access().open(other, g.id(), false, null, null).join() == null, "someone else is refused by id");
            h.assertTrue(graves.access().mayOpen(other.getUUID(), g, now + HOUR), "anyone after the hour");
            CompoundTag saved = graves.local().save(new CompoundTag());
            h.assertTrue(!saved.getList("Graves", 10).getCompound(0).contains("PublicAt"), "nothing new in the world's data: " + saved);
        } finally {
            RegionGuard.gravesOpenForTests(null);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY, batch = "rgis1_3")
    public static void a_pvp_death_in_an_arena_battle_still_makes_no_grave(GameTestHelper h) {
        GraveService graves = service(h);
        ServerPlayer p = TestPlayers.mockServerPlayer(h), killer = TestPlayers.mockServerPlayer(h);
        h.setBlock(new BlockPos(3, 0, 3), Blocks.STONE);
        BlockPos deathSpot = h.absolutePos(new BlockPos(3, 1, 3));
        p.moveTo(deathSpot.getX() + 0.5, deathSpot.getY(), deathSpot.getZ() + 0.5);
        List<BlockPos> asked = new CopyOnWriteArrayList<>();
        battleAt(deathSpot, asked);
        try {
            DamageSource pvp = h.getLevel().damageSources().playerAttack(killer);
            graves.recordLayout(p, pvp);
            List<ItemEntity> drops = drops(h, p, new ItemStack(Items.DIAMOND, 10), new ItemStack(Items.GOLD_INGOT, 5));
            h.assertTrue(graves.onDrops(p, pvp, drops, System.currentTimeMillis()) == null, "no grave");
            h.assertTrue(drops.size() == 2 && graves.local().size() == 0, "the drops stay for the killer, nothing stored");
            h.assertTrue(h.getLevel().getBlockState(deathSpot).isAir(), "no headstone");
            h.assertTrue(asked.isEmpty(), "Region Guard is not even asked about a PvP kill: " + asked);
        } finally {
            RegionGuard.gravesOpenForTests(null);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY, batch = "rgis1_4")
    public static void region_guard_is_asked_at_the_death_spot_not_where_the_grave_stands(GameTestHelper h) {
        GraveService graves = service(h);
        ServerPlayer owner = TestPlayers.mockServerPlayer(h), other = TestPlayers.mockServerPlayer(h);
        // a death in water: the grave goes to the nearest dry spot; the battle's arena covers only the death spot
        for (int x = 1; x <= 6; x++) {
            h.setBlock(new BlockPos(x, 0, 3), Blocks.STONE);
        }
        h.setBlock(new BlockPos(3, 1, 3), Blocks.WATER);
        BlockPos deathSpot = h.absolutePos(new BlockPos(3, 1, 3));
        owner.moveTo(deathSpot.getX() + 0.5, deathSpot.getY(), deathSpot.getZ() + 0.5);
        List<BlockPos> asked = new CopyOnWriteArrayList<>();
        battleAt(deathSpot, asked);
        try {
            long now = System.currentTimeMillis();
            DamageSource drown = h.getLevel().damageSources().drown();
            graves.recordLayout(owner, drown);
            Grave g = graves.onDrops(owner, drown, drops(h, owner, new ItemStack(Items.EMERALD, 3)), now);
            h.assertTrue(g != null && g.placed() && !at(g).equals(deathSpot), "the grave stands somewhere dry: " + g);
            h.assertTrue(asked.equals(List.of(deathSpot)), "Region Guard asked at the death spot only: " + asked + ", grave at " + at(g));
            h.assertTrue(g.publicAt() == now && graves.access().mayOpen(other.getUUID(), g, now), "so it is open to anyone at once");
        } finally {
            RegionGuard.gravesOpenForTests(null);
            h.setBlock(new BlockPos(3, 1, 3), Blocks.AIR);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY, batch = "rgis1_7")
    public static void a_void_death_is_asked_about_at_the_worlds_floor(GameTestHelper h) {
        GraveService graves = service(h);
        ServerPlayer owner = TestPlayers.mockServerPlayer(h), other = TestPlayers.mockServerPlayer(h);
        ServerLevel level = h.getLevel();
        BlockPos above = h.absolutePos(new BlockPos(3, 1, 3));
        BlockPos floor = new BlockPos(above.getX(), level.getMinBuildHeight(), above.getZ());
        List<BlockPos> asked = new CopyOnWriteArrayList<>();
        battleAt(floor, asked); // the arena reaches the world's floor here, not below it
        try {
            owner.moveTo(above.getX() + 0.5, level.getMinBuildHeight() - 40, above.getZ() + 0.5);
            long now = System.currentTimeMillis();
            DamageSource voidDeath = level.damageSources().fellOutOfWorld();
            graves.recordLayout(owner, voidDeath);
            Grave g = graves.onDrops(owner, voidDeath, drops(h, owner, new ItemStack(Items.IRON_INGOT, 7)), now);
            h.assertTrue(g != null, "a grave is made (standing or kept for /grave)");
            h.assertTrue(asked.equals(List.of(floor)), "asked at the same x and z, at the world's floor: " + asked);
            h.assertTrue(g.publicAt() == now && graves.access().mayOpen(other.getUUID(), g, now), "so it is open to anyone at once");
            BlockPos high = new BlockPos(above.getX(), level.getMaxBuildHeight() + 30, above.getZ());
            h.assertTrue(GraveService.askAt(level, high).getY() == level.getMaxBuildHeight() - 1, "far above the build limit: asked at the top");
            h.assertTrue(GraveService.askAt(level, above) == above, "inside the world: the death spot itself");
        } finally {
            RegionGuard.gravesOpenForTests(null);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY, batch = "rgis1_5", timeoutTicks = 200)
    public static void a_battles_grave_is_open_on_every_server_of_the_network(GameTestHelper h) {
        MemoryStore memory = new MemoryStore();
        SyncService syncA = new SyncService(h.getLevel().getServer(), memory, "a"), syncB = new SyncService(h.getLevel().getServer(), memory, "b");
        GraveService onA = new GraveService(h.getLevel().getServer(), new WorldGraveStore(), () -> syncA, 2);
        GraveService onB = new GraveService(h.getLevel().getServer(), new WorldGraveStore(), () -> syncB, 2);
        onA.setPrivateMs(HOUR);
        onB.setPrivateMs(HOUR);
        ServerPlayer owner = TestPlayers.mockServerPlayer(h), other = TestPlayers.mockServerPlayer(h);
        BlockPos deathSpot = h.absolutePos(new BlockPos(3, 1, 3));
        List<BlockPos> asked = new CopyOnWriteArrayList<>();
        battleAt(deathSpot, asked);
        long now = System.currentTimeMillis();
        Grave g;
        try {
            g = fallAt(h, onA, owner, 3, 3, now);
        } finally {
            RegionGuard.gravesOpenForTests(null);
        }
        h.assertTrue(g != null && g.publicAt() == now, "a battle's grave: " + g);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(memory.graveCount() == 1, "in the database"))
                .thenExecute(() -> {
                    Grave stored = memory.grave(g.id()).join().orElseThrow();
                    h.assertTrue(stored.publicAt() == now, "the database keeps its time: " + stored.publicAt());
                    h.assertTrue(onB.access().mayOpen(other.getUUID(), stored, now), "server b lets anyone open it");
                    GraveMenu m = onB.access().open(other, g.id(), false, null, null).join();
                    h.assertTrue(m != null, "someone else opens it on server b");
                    other.closeContainer();
                    Grave touched = memory.grave(g.id()).join().orElseThrow();
                    h.assertTrue(touched.publicAt() == now, "an opening keeps the time: " + touched.publicAt());
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------ Region Guard missing or older

    /** A Region Guard service as one older than API 12 has it: a border, no gravesOpen. */
    public static final class OlderService {
        public Object border(ServerLevel level) {
            return null;
        }
    }

    /** A Region Guard service whose gravesOpen fails, and one that answers. */
    public static final class FailingService {
        public boolean gravesOpen(ServerLevel level, BlockPos pos) {
            throw new IllegalStateException("broken");
        }
    }

    public static final class OpenService {
        public boolean gravesOpen(ServerLevel level, BlockPos pos) {
            return true;
        }
    }

    @GameTest(template = EMPTY, batch = "rgis1_6")
    public static void without_region_guard_or_with_an_older_one_graves_keep_the_private_hour(GameTestHelper h) throws Exception {
        RegionGuard.gravesOpenForTests(null);
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(3, 1, 3));
        h.assertTrue(!RegionGuard.gravesOpen(level, pos), "Region Guard not installed (the dev run): no");

        Method none = null;
        try {
            none = OlderService.class.getMethod("gravesOpen", ServerLevel.class, BlockPos.class);
        } catch (NoSuchMethodException expected) {
            // an older Region Guard has no such method
        }
        h.assertTrue(none == null && !RegionGuard.ask(none, new OlderService(), level, pos), "an older Region Guard: no");
        Method failing = FailingService.class.getMethod("gravesOpen", ServerLevel.class, BlockPos.class);
        h.assertTrue(!RegionGuard.ask(failing, new FailingService(), level, pos), "a call that fails: no, logged once");
        h.assertTrue(!RegionGuard.ask(failing, new FailingService(), level, pos), "and again no");
        Method answers = OpenService.class.getMethod("gravesOpen", ServerLevel.class, BlockPos.class);
        h.assertTrue(RegionGuard.ask(answers, new OpenService(), level, pos), "the same call that answers: yes");
        h.assertTrue(!RegionGuard.ask(answers, null, level, pos), "no service: no");

        // a death with no Region Guard: today's grave
        GraveService graves = service(h);
        ServerPlayer owner = TestPlayers.mockServerPlayer(h), other = TestPlayers.mockServerPlayer(h);
        long now = System.currentTimeMillis();
        Grave g = fallAt(h, graves, owner, 3, 3, now);
        h.assertTrue(g != null && g.placed() && g.publicAt() == 0, "the usual grave: " + g);
        GraveBlockEntity be = (GraveBlockEntity) level.getBlockEntity(at(g));
        h.assertTrue(be != null && be.publicAt() == now + HOUR, "public in an hour");
        h.assertTrue(!graves.access().mayOpen(other.getUUID(), g, now), "only its owner for now");

        // a grave stored by 0.8.4 (no time of its own) follows the setting as it is now
        Grave old = new Grave(UUID.randomUUID(), owner.getUUID(), "Steve", "", "minecraft:overworld", 0, -70, 0, false, now, now, 0, 0, 1, 0, new byte[0]);
        h.assertTrue(old.publicAt() == 0 && old.opensAt(HOUR) == now + HOUR && old.opensAt(0) == now, "an older grave follows graves.privateMinutes");
        h.assertTrue(old.withContents(0, 0, new byte[0], now).publicAt() == 0 && g.withPlaced(false).nextRevision().publicAt() == 0, "and every copy keeps 0");
        Grave open = new Grave(UUID.randomUUID(), owner.getUUID(), "Steve", "", "minecraft:overworld", 0, -70, 0, false, now, now, 0, 0, 1, 0, new byte[0], now);
        h.assertTrue(open.withContents(0, 0, new byte[0], now + 5).withArchivedAt(1).withPosition(1, 2, 3).withOwner(other.getUUID(), "Alex", now).nextRevision().publicAt() == now,
                "an open-at-once grave keeps its time through every change");
        h.assertTrue(open.opensAt(HOUR) == now && open.opensAt(0) == now, "whatever the setting");
        h.succeed();
    }
}
