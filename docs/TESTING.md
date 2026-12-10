# In-game testing checklist

One dated section per task, newest last. The GameTests run headless, without a Minecraft client; the owner runs these checks in game and reports back. The real test for this mod is two servers sharing a database.

## 2026-10-17: skeleton

- [ ] The server starts with `bsp-inventorysync-0.1.0.jar` and BSP-Core 1.1.0 installed and logs "BSP-InventorySync loaded (skeleton; nothing is synced yet)".

## 2026-10-17: IS-1 storage layer

Nothing to check in game: the storage rules are covered by the GameTests (`./gradlew runGameTestServer`, result line "All N required tests passed" in `run/logs/latest.log`). The two-server run comes with IS-9.

## 2026-10-17: IS-2 vanilla data modules

Covered headlessly by 8 GameTests (13 in all). Not yet checkable in game: nothing is wired to logins, so no player's data moves yet. What the headless tests cannot show, for the first in-game pass once IS-4 wires logins:

- [ ] After a restore the client shows the right hotbar selection, cursor item, flight state, XP bar and effects without relogging.
- [ ] A placeholder (sheet of paper named "Missing item: <id>") appears for an item whose mod the server lacks, and turns back into the item on a server that has the mod.
- [ ] Advancements restored from a snapshot show in the client's advancement screen and grant no XP or items again.

## 2026-10-17: IS-3 totem rules

Covered headlessly by 4 GameTests against BSP-Core 1.1.0's real Shatter Totem item (17 in all). Not yet checkable in game (no login flow). For the first in-game pass once IS-4 wires logins, on two servers:

- [ ] Carry a totem and switch servers through BSP-Teleport: exactly one totem arrives (handed back by BSP-Core), the rest of the inventory arrives from the sync, nothing is duplicated and nothing is dropped.
- [ ] Log out normally while carrying a totem: BSP-Core places it; the synced inventory on the next login has no totem.
- [ ] Switch servers with a full inventory and a totem: the totem is still in the inventory after arrival (BSP-Core displaces a non-totem item if it must).

## 2026-10-17: IS-4 arrival handshake

Covered headlessly by 7 GameTests with two services sharing one in-memory store (24 in all). Until the MySQL store exists (IS-5) nothing is shared between real servers, so the two-server checks wait. What can be checked now on one server with `storage.mode = "mysql"` in `serverconfig/bsp_inventorysync-server.toml` (the in-memory store makes it a single-server sync that forgets everything on restart):

- [ ] Log in: the log shows the arrival, you can move at once (no visible freeze on a first login).
- [ ] Put items in the inventory, log out, log in again: the items are there (restored from the snapshot, not from the player file: the log line names the version).
- [ ] Die and respawn: the log shows a `death` save.
- [ ] With a totem in hand, log out: BSP-Core places it; log in: no second totem.

## 2026-10-18: IS-5 MySQL store and Redis link

Covered headlessly by 4 GameTests (28 in all), but **no test has run against a real MySQL or Redis**: the JDBC store was only checked for clean failure with nothing listening. The first real run is the two-server test (IS-9). Until then, a single-server check against the real database:

- [ ] In `serverconfig/bsp_inventorysync-server.toml` set `storage.mode = "mysql"` (BSP-Core's database settings are used; set `storage.serverId` or rely on BSP-Core's). Start the server: the log says "tables ready on mysql ..." and "sync started as ...". Check the three tables `bsp_is_players`, `bsp_is_snapshots`, `bsp_is_extra` exist.
- [ ] Log in, put items in the inventory, log out: a row appears in `bsp_is_snapshots` (cause `logout`), and `bsp_is_players` shows `online = 0`. Log in again: the items are back, the log names the version.
- [ ] Log out and in 17 times: never more than 16 unpinned rows per player.
- [ ] With `redis.enabled = true` and the server's Redis settings: the log says "redis host:port connected"; after a logout `redis-cli KEYS 'bsp_is:bsp:*'` shows `presence:<uuid>`, `snap:<uuid>` and `held:<server>`.
- [ ] Stop Redis while playing: the log warns once, logins and logouts still work; start Redis again: the log says "connected again".

## 2026-10-18: IS-6 generic Forge data and the item-mod adapters

The generic module is covered headlessly (4 GameTests, 32 in all). **The three adapters have never run with their mods**: Curios, Sophisticated Backpacks and Dank Storage are not in the dev run, so only their absence is tested. First in-game checks, on one server with `storage.mode = "mysql"` and the full pack:

- [ ] Wear a curio (a ring, an elytra in the elytraslot), log out and in: it is still worn and shown on the client.
- [ ] Put items in a Sophisticated Backpack, put the backpack in the inventory, log out and in: the contents are there. Then a backpack inside a backpack.
- [ ] Fill a Dank, log out and in on the same server: contents kept, same frequency (no new id). Later, on two servers: the dank arrives full with a new frequency.
- [ ] Mekanism radiation: get irradiated, log out and in: still irradiated (the generic capability sync).
- [ ] Waystones: activate a waystone, log out and in: still known (since 0.8.2 each server keeps its own list: see 2026-11-24). Starter Kit: no second kit on a relog.
- [ ] The log has no "module ... failed" lines for `forge`, `curios`, `backpacks` or `dank`.

## 2026-10-18: IS-7 auto-save and the watchdog

Covered headlessly (3 GameTests, 35 in all). To see on a real server with `storage.mode = "mysql"`:

- [ ] Stand still for two minutes: no new row in `bsp_is_snapshots`. Move an item in the inventory and wait a minute: one new row with cause `autosave`.
- [ ] Stop MySQL while a player is online, then log out and in: the log shows "the store did not answer within 5000 ms" lines, the player is unfrozen with the red "could not be loaded" message within about 15 s, and nothing hangs. Start MySQL again: saves work.

## 2026-10-18: IS-8 the /invsync commands

Covered headlessly (5 GameTests, 40 in all). In game, as an operator:

- [ ] `/invsync status` shows the server id, the store (and Redis when on), the modules and "store ping: ok".
- [ ] `/invsync snapshots <you>` lists your snapshots newest first; `/invsync restore <you> <older version>` puts that inventory back at once; `/invsync resync <you>` returns to the newest.
- [ ] `/invsync pin <you> <version>`, then log out and in 20 times: the pinned version is still listed.
- [ ] `/invsync dump <you>` names a file under `world/bsp_inventorysync/dumps/` that opens as readable SNBT.
- [ ] `/invsync reload` while online: the reply says you were adopted; a logout afterwards still saves (a new row).

## 2026-10-18: first in-game run (owner), finding 1

- Two backends (BSP-SafeRoom, BSP-Spawn), Redis connected, but `/invsync status` showed `mysql localhost:3306` with "Communications link failure" and the arrival ended "could not be loaded from the network": `storage.useBspCoreDatabase = true` took BSP-Core's database settings, which still pointed at localhost on those servers. Not a mod fault; the fallback behaved as designed. Fix: `useBspCoreDatabase = false` (own fields apply) or BSP-Core's `storage.host` set to the real database. The BSP-Spawn file also had a trailing space inside the password.
- Change: the store description (start-up log line and `/invsync status`) now names where the database settings came from.
- [ ] Redo: after the fix, `/invsync status` shows the real host, "settings from this mod's ..." and "store ping: ok"; then logout, switch, arrival carries the inventory.

## 2026-10-21: SU-IS1 a tossed item comes back while syncing

Covered headlessly (1 GameTest, 41 in all): a frozen player who tosses a stack gets it back, and with a full inventory only the part that does not fit drops. In game, on a backend with `storage.mode = "mysql"`, while the "syncing" freeze is on (easiest by raising `arrival.timeoutSeconds` to 60 and setting the player's `online` back to 1 for another server in `bsp_is_players` just before logging in, so the arrival waits):

- [ ] Press Q (and Ctrl+Q) on a hotbar item: the item stays in the inventory, nothing lands on the ground, the client shows the right count.
- [ ] Open the inventory, pick up a stack on the cursor, click outside the window: the stack goes back into the inventory.
- [ ] With every inventory slot full, throw a stack from the cursor: what fits goes back, the rest lands on the ground and can be picked up once the freeze ends. Nothing is lost.

## 2026-10-21: BSP-Core 1.4.1, the totem api

Covered headlessly (1 new GameTest, 42 in all; also run against BSP-Core 1.3.0 to check the fallback). On a server with BSP-Core 1.4.1 and `storage.mode = "mysql"`:

- [ ] The start-up log says "BSP-Core totem rule via api, hand-back via api". On a server still on an older BSP-Core it says "via internal", and syncing works the same.
- [ ] Fill every inventory slot, then switch servers carrying a Shatter Totem (BSP-Teleport): on arrival the totem is in the inventory, and one stack it displaced lies at your feet and can be picked up once the freeze ends.

## 2026-10-21: BSP-Core 1.4.1, the restore event gates coins, the season check and owed items (R3)

Covered headlessly (1 new GameTest, 43 in all). Install BSP-Core 1.4.1 (slim jar on Mohist) next to this mod, then:

- [ ] BSP-Core's start-up log says "Coins, the season check and owed items wait for BSP-InventorySync's restore event at login".
- [ ] Switch servers with an item owed to you in BSP-Core (a pending item or a totem stored by the transfer): it arrives once, after your inventory is restored, and is still there after a relog. No "No inventory restore for ... within storage.restoreWaitSeconds" warning in BSP-Core's log.
- [ ] On a server with this mod installed but `storage.mode = "off"`: log in with an owed item; it is handed over at once (no 30 s wait, no warning).
- [ ] After a full season reset, log in on another server with old-season coins: they are stripped after the restore, not before (so they do not come back with the restored inventory).

## 2026-10-21: BSP-Core 1.4.1, dead arrivals (R4)

Covered headlessly (1 new GameTest, 44 in all): a player who arrives dead, with a totem owed by BSP-Core, stays on the death screen past BSP-Core's wait; nothing is settled on the dead entity; after the respawn the restore lands and the owed totem arrives exactly once. On two servers with BSP-Core 1.4.1:

- [ ] On server B, die and log out on the death screen (B keeps you dead in its own player file). Join server A (you arrive alive there), then teleport to B carrying a Shatter Totem (BSP-Teleport), so B owes you the totem.
- [ ] Arrive on B: the death screen shows. Wait more than 30 s, then respawn: your inventory from A is there, the totem is in it once, nothing lies where you died, and BSP-Core's log has no "No inventory restore for ..." warning.
- [ ] Same without the wait (respawn at once): the same result.

## 2026-10-21: BSP-Core 1.4.2, a totem into a full inventory (R5)

Covered headlessly (1 new GameTest, 45 in all): a full inventory arrives from another server while BSP-Core holds a transferred totem for the player and this server's ledger remembers an older instance of it; after the restore the totem is in the inventory once, live, recorded as arrived, and one cobblestone stack lies at the player's feet. The same test fails on BSP-Core 1.4.1 (the totem is dropped; with a free slot it is spent by BSP-Core's identity check). On two servers with BSP-Core 1.4.2 on both:

- [ ] Fill every inventory slot and teleport to the other server carrying a Shatter Totem (BSP-Teleport): on arrival the totem is in the inventory, one stack lies at your feet, nothing else is missing.
- [ ] Use or place the totem afterwards: it still works (no "spent" message, not a husk).
- [ ] Same with free slots: the totem arrives and still works.

## 2026-10-23: performance and safety check

Covered headlessly by 12 new GameTests (`gametest/SafetyTests`, 58 in all). Two fixes cannot be tested headlessly (the server stop and the action-bar text); they come first. All on two backends with `storage.mode = "mysql"` (Redis on where noted), both on this build.

- [ ] **Restart with players online.** Put an item in your inventory, wait under a minute (no auto-save yet), `/stop` the server. Join the other server: the item is there. `/invsync snapshots <you>` shows a `logout` snapshot taken at the stop. The log has no "store closed" errors at shutdown.
- [ ] **Cursor at logout.** Open your inventory, pick up a stack on the cursor, and disconnect (or teleport to the other server). On arrival the stack is in your inventory; back on the first server, nothing lies where you stood.
- [ ] **Crafting grid at logout.** Put items in the 2x2 crafting grid and disconnect: they arrive in your inventory. With a completely full inventory, they lie where you stood on the first server and are not in your inventory on the second (one place only).
- [ ] **Frozen arrival.** With the source slow to release (raise `arrival.timeoutSeconds` to 60 and set your `online` to 1 for the other server in `bsp_is_players` before joining): after a second the action bar says "Loading your items..." every second; a command (for example `/spawn`) answers "Your items are still loading. Try again in a moment." and does nothing; items put into the 2x2 grid are gone once your items load.
- [ ] **Unreadable data.** Stop MySQL and join: you are disconnected with "Your items could not be loaded from the network. Nothing was changed: please rejoin in a minute." Start MySQL and join: your items are as before (no newer snapshot was written while it was down).
- [ ] **Database outage.** Stop MySQL for a minute while playing, then start it: the log shows the connection failure once and then "waiting before the next try" lines at most every few seconds, not a flood; saves work again within 15 s of MySQL coming back.
- [ ] **Redis.** With Redis on, stop Redis, play a little, switch server, start Redis, and switch back within ten minutes: you arrive with your latest items, not the ones from before Redis stopped. If the cache was stale the log says "the cached snapshot of ... was vN but the database has vM".
- [ ] **Quick relog.** Disconnect and rejoin the same server at once, several times, moving an item each time: the item is always where you left it.
- [ ] **World save.** Stand still for 15 minutes: `/invsync snapshots <you>` shows no new `world_save` rows while nothing changed.
- [ ] **Totem in the ender chest.** Put a Shatter Totem in your ender chest and relog at once (before BSP-Core moves it out): the totem is in your inventory, not gone.
- [ ] **Backpacks.** Wear a Sophisticated Backpack in the Curios back slot, and put another inside a shulker box; switch server: both open with their contents.
- [ ] **Health.** With gear that raises maximum health (for example +10 hearts), switch server at full health: you arrive at full health a moment later, not capped at 10 hearts.
- [ ] **Admin rollback.** `/invsync restore <you> <older version>`: the reply ends "saved as vN"; switch server at once: you arrive with the rolled-back items.
- [ ] **Mixed mods** (needs three servers). With a mod missing on B only (for example Curios): change a curio on A, go to B, then to C: C shows the curio as you left it on A, not C's older copy.

## 2026-10-23: D16-1 the respawn point stays per server

Covered headlessly (the data-module round trip now checks that the snapshot carries no respawn point and that an older snapshot's is ignored; 58 in all). On two backends:

- [ ] Sleep in a bed on A, switch to B, die on B: you respawn at B's world spawn (or B's own bed), with no "You have no home bed" for A's bed.
- [ ] Back on A, die: you respawn at A's bed, which is still set.
- [ ] Sleep in a bed on B too, then switch back and forth: each server keeps its own bed.

## 2026-10-23: D14-1 the placeholder is a barrier

Covered headlessly (the placeholder round trip now expects a barrier with two lore lines and checks that an old paper placeholder still saves as its item; a new GameTest checks that placing or using a placeholder is refused while clicking a block still works, and that a real barrier is left alone; 59 in all). On two backends, with a mod (any item mod) installed on A only:

- [ ] Carry an item of that mod from A to B: on B it is a barrier named "Missing item: <id>" in red italic, with the two grey lore lines.
- [ ] On B, right-click the air and a block with it: nothing is placed, the action bar says "This is a placeholder for a missing mod's item."; right-clicking a chest with it in hand still opens the chest.
- [ ] In a crafting grid it makes nothing, in a furnace it does not smelt or burn, and no villager trade takes it; it can be dropped, stored in a chest and picked up again.
- [ ] Back on A: it is the original item again, with all its data.
- [ ] An old paper placeholder (from before this build), carried to a server without the mod, becomes a barrier there; on a server with the mod it is the original item.

## 2026-10-25: single-player worlds and servers outside the network

Covered headlessly (2 new GameTests, 61 in all): the game test server, which is not a dedicated server, refuses to start the sync even with `storage.mode = "mysql"` and a real server id; and a snapshot saved by a server not in `sync.networkServers` is passed over for the network's newest. The first test was checked against the build without the fix and fails there.

- [ ] Set `sync.networkServers` on every backend to the full list of the network's server ids (the same list everywhere), restart, and check the log has no "sync.networkServers is empty" warning.
- [ ] In a single-player world of the client pack (even one whose `serverconfig/bsp_inventorysync-server.toml` says `mode = "mysql"`), the log says "not a dedicated server (single player or LAN): inventory sync is off". Change your inventory there, then join the network: you arrive with your network inventory, not the single-player one.
- [ ] `/invsync snapshots <you>` on a backend after that: no new snapshot from the single-player session.

## 2026-10-28: passwords out of the server config

Covered headlessly (2 new GameTests, 63 in all, run twice; and one start of the test server with a password left in the old file: the log named `storage.password` only, the value moved to the network file and was gone from the server file). On each backend:

- [ ] Start the server with the new jar. If this mod had its own connection settings, the log has one warning "moved storage.... from bsp_inventorysync-server.toml to config/bsp_inventorysync-network.toml", with key names only, no password.
- [ ] `config/bsp_inventorysync-network.toml` exists in the server's `config/` folder (not under `world/`) and holds the database and Redis settings; `world/serverconfig/bsp_inventorysync-server.toml` has empty passwords and "Moved to ..." comments.
- [ ] `/invsync status` shows "store ping: ok" and, with Redis on, "connected"; the store line names "config/bsp_inventorysync-network.toml" or, with `useBspCoreDatabase = true`, "BSP-Core's config/bsp_core-network.toml".
- [ ] After every BSP mod is updated, change the database and Redis passwords in the network files only, and restart.

## 2026-11-02: ED-1 the inventory editor (players on the same server)

Covered headlessly (8 GameTests in `gametest/EditorTests`, 71 in all, run twice): list to inventory only on Confirm; the admin's own inventory locked against click, shift-click, number key, throw and outside clicks, and the cursor dropped on close; the list never replaces an item taken from the player; armour slots take only what can be worn there; a totem can be trashed and is never offered; Confirm refused after the player's inventory changed; the before-state pinned and the edit saved as an admin snapshot; search. Not covered headlessly: how the real client shows the screen and handles fast clicks. On a backend, as an operator of level 3, with a second account online on the same server:

- [ ] `/invsync edit <name>` opens "Editing <name>": the inventory tab shows their main inventory, hotbar, armour (empty slots as grey panes named Helmet, Chestplate, Leggings, Boots, Offhand) and the toolbar.
- [ ] Items tab: 45 items a page, arrows turn pages, clicking Items again moves to the next creative tab; left-click takes a stack, right-click one, shift-click puts a stack straight into their inventory.
- [ ] Move items around their inventory, trash one, put armour on (non-armour is refused). Your own inventory below cannot be touched (clicks, shift-clicks, number keys do nothing).
- [ ] Close the screen while holding an item: it is gone, not in your inventory; nothing changed for the player.
- [ ] Save: the Added and Removed rows match; Back returns with the changes; Confirm: the player sees the change at once; chat says what changed and, a moment later, the snapshot versions; the server log has one "edited <name>'s inventory" line.
- [ ] `/invsync restore <name> <the pinned version>` undoes it.
- [ ] Open the editor, let the player pick something up, then Confirm: refused with "changed while you edited", nothing changed.
- [ ] `/invsync edit <name> diamond`: the Items tab opens on items containing "diamond"; no Shatter Totem is ever in the list.
- [ ] An operator of level 2 does not see `edit`; `/invsync edit <yourself>` is refused; a player who is offline or on another server gets "not online on this server".

## 2026-11-02: ED-2 editing players who are offline or on another server

Covered headlessly (3 more GameTests in `gametest/EditorTests`, 74 in all, run twice): an offline edit becomes the newest admin snapshot, pins the one it started from, keeps the ender chest, every other module and an unknown mod's item, and releases the checkout; it is refused if the player came online or a newer snapshot was saved; the editor will not open on a player online on another server, on a player with no data, or with the sync off. On two backends with the sync on:

- [ ] With a player logged out, `/invsync edit <name>`: the title says "(offline)", chat says which version and server it opened; their last inventory is shown.
- [ ] Change something and Confirm: chat says "Changed <name>'s saved inventory" and the versions; `/invsync snapshots <name>` shows a new `admin` snapshot and the one before pinned.
- [ ] The player logs in on either server: they have the change.
- [ ] With the player online on the other backend, `/invsync edit <name>` answers "<name> is on <server>; edit them there."
- [ ] Open the offline editor, let the player log in somewhere, then Confirm: refused ("came online ... while you edited"), nothing changed.


## 2026-11-02: BSP-Core audit, server ids, BSP-Core keys, failed restores

Covered headlessly (4 new GameTests, 78 in all, run twice): a list entry "BSP-Saferoom" matches snapshots saved by "BSP-SafeRoom" (and this server's own id counts in any case), other ids are still refused; with `sync.excludeForgeData` empty, BSP-Core's `LastMainDim`, `LastMainPos`, `LastMainServer` and `ZoneHeldTotems` are neither saved nor overwritten while its other keys travel; a player whose only snapshot comes from outside the network gets exactly one version-0 restore event; a restore that throws refuses the login, posts no event, saves nothing and releases the checkout. Not tested in game or on two real servers.

- [ ] On all 7 servers, in `<world>/serverconfig/bsp_inventorysync-server.toml` under `[sync]`, set `networkServers = ["BSP-SafeRoom", "BSP-Spawn", "BSP-Sanctuary", "BSP-Frostwarf", "BSP-Boulderbrook", "BSP-Moongrove", "BSP-Stormfall"]` and `excludeForgeData = ["PlayerPersisted.bsp_core:LastMainDim", "PlayerPersisted.bsp_core:LastMainPos", "PlayerPersisted.bsp_core:LastMainServer", "PlayerPersisted.bsp_core:ZoneHeldTotems"]`; update the `defaultconfigs/` copies too. `/invsync reload` or restart; the log shows no "networkServers is empty" or "correct the spelling" warning.
- [ ] Put a marked item in your inventory on SafeRoom, switch to Frostwarf: the item is there and `/invsync snapshots <you>` on Frostwarf shows the arrival used SafeRoom's newest version.
- [ ] Set a base position on one server (BSP-Core's last main position), switch servers and back: the position on each server is that server's own.
- [ ] Die in an Anti Totem zone with a totem, switch servers from the death screen if possible, respawn: the totem is handed back on the server where you died and never appears on the other.
- [ ] A new player's first join: BSP-Core's first totem and guide book arrive within a second or two, not after 30 seconds (no "No inventory restore ... within storage.restoreWaitSeconds" line in BSP-Core's log).


## 2026-11-05: the XP bar and effects after a teleport into another dimension

Covered headlessly (1 new GameTest, 79 in all, run twice): Forge's dimension-change event, which `teleportTo` into another level posts, sends the player's real XP (level, total, progress) once and one packet per active effect (type, amplifier, duration) to their client, and leaves the server's XP and effects untouched. The test was checked with each half switched off and fails there ("one XP packet sent: 0", "one packet per effect, for this player: 0"). The vanilla side (`teleportTo` rebuilds the client player but re-sends neither; a portal re-sends both; the client's respawn handler keeps neither) was read from Forge 47.4.10's compiled code, not seen in game.

- [ ] Get some levels in the Nether, then return to the Overworld with a BSP-Teleport teleport (home, warp or spawn): the XP bar shows the same level at once.
- [ ] The same with BSP-Core's totem recall, a Region Guard border link or trigger into another dimension, and `/execute in minecraft:the_nether run tp @s ~ ~ ~`.
- [ ] Drink a potion of slow falling or night vision in the Nether, then teleport to the Overworld with BSP-Teleport: the icon stays, night vision stays bright, and slow falling still slows a fall.
- [ ] A portal trip still shows the right level and effects.


## 2026-11-07: the inventory editor and spectator mode

Covered headlessly (2 new GameTests, 81 in all, run twice): the editor through the real screen (an end-to-end test sending the client's click packets to the server and rebuilding the admin's view from the packets sent back: the player's items show, the Ender chest tab switches, items move); and a spectator admin is refused for online and offline players, while an open editor closes without changes when its admin turns spectator. The spectator test was checked with each check switched off and fails there. After the audit (2 more GameTests, 83 in all, run twice): an offline editor is refused when the admin turns spectator while the snapshot is read (a store that answers late), and the close follows the game mode other mods settle on (a cancelled switch leaves the editor open; a switch another mod turns into spectator closes it). Both were checked with their fix undone and fail there. That vanilla drops a spectator's clicks was read from Forge 47.4.10's `handleContainerClick` and reproduced with a spectator mock admin, not seen in game.

- [ ] In spectator mode, `/invsync edit <player>`: the red line "Leave spectator mode to use the editor ..." and no screen.
- [ ] In creative or survival, `/invsync edit <player>`: the player's items show; click Ender chest, then Inventory: the tabs switch; take an item from the Items tab and place it in an empty slot; Save, Confirm: the player has it.
- [ ] With the editor open, switch to spectator (`/gamemode spectator` from another operator or a command block): the editor closes with the red line and the player's inventory is unchanged.


## 2026-11-07: /invsync give and the waiting-items popup

Covered headlessly (9 new GameTests, 92 in all, run twice), with one in-memory store shared by services standing for two servers: a player here with room gets it all; a full inventory keeps the rest waiting, and creative mode deletes nothing (vanilla's insert would have reported 70 handed over and deleted 66, shown with the fix undone); Deposit puts in what fits, stays open with the rest and closes when everything is in; the popup's stacks cannot be taken, shift-click moves nothing into it, and the player's own inventory works (pick up, drop outside); Cancel and Esc put it off (in the store), a switch keeps that, a join clears it and asks again; a logout with the popup open is not a Cancel; a player on another server is handed it there, once (the same rows again hand over nothing); an offline player's waits; the arrival hands over after the restore and tells a join from a switch; totems and more than 100 stacks are refused. Four of these were checked with their rule broken and fail there. Not covered headlessly: the poll every `give.pollSeconds` over the server's player list (test players are not in it; `check` is called directly), the command's argument parsing, MySQL, and the real client.

- [ ] Start every server with the new jar: the log has "tables ready" with no error, and `bsp_is_gives` exists in the database.
- [ ] `/invsync give <you> diamond 64` on the server you are on: 64 diamonds, "You received 64 Diamond from <you>", and the reply "Gave 64 Diamond to <you>".
- [ ] From the console of another server: `invsync give <you> golden_apple 3`. The reply says "on the way to <your server>"; within 5 seconds you receive them, "from Server".
- [ ] Fill your inventory, then `/invsync give <you> emerald 128`: the popup opens with two stacks; the info paper says 2 free slots are needed. Drop items from your own inventory in the popup (Q or drag out), watch the paper count down, click Deposit: what fits goes in; clear more and Deposit again: it closes.
- [ ] With items waiting, click Cancel (or Esc): the gold line says you will be asked again at your next login. Switch servers with BSP-Teleport: not asked. Log out and back in: asked again.
- [ ] `/invsync give <offline player> bread 5`: "waiting for their next login"; when they join any server, they get it after their inventory has arrived.
- [ ] In creative mode with a full inventory, give something: nothing disappears; the popup opens.
- [ ] `/invsync give <you> bsp_core:shatter_totem`: refused.
- [ ] With items waiting and the popup cancelled, run `/invsync reload`: you are not asked again within 5 seconds.

After the audit (6 more GameTests, 98 in all, run twice), against a store made to fail or answer late: a failed removal leaves that stack waiting, hands over the rest and the next check delivers it; a player who logs out while the store answers gets nothing put into the saved copy and the stack waits again; a fresh service (as after `/invsync reload`) reads a Cancel before asking; a give stored only in part reports what to give again; a failed read of the Cancel at a switch is read again before anything is asked; closing during a Deposit decides the Cancel on what is left. All six were checked with their fix undone and fail there.


## 2026-11-07: graves, part 1 (GR-1): the death and the storage

Covered headlessly (16 new GameTests, 114 in all, run twice): the grave stores' rules on the in-memory store and the world's data (every grave kept, the same id never stored twice, updates and removals only at the revision read), the world's data across a save (an unreadable entry kept, never dropped), the contents (stacks with their tags and slots); a death puts the drops in a grave with the slots they came from; a second death makes a second grave; a PvP death makes none and leaves the drops and orbs; the XP goes into the grave, or back as orbs when no grave is made; live totems stay in the drops; nothing while the player's data is arriving; a death in water or inside a wall finds the nearest dry spot; BSP-Core's dropped-totem entity's spot is left free; with no spot near, the last solid ground; with none, a grave without a spot; a grave reaches the database, leaves the world's data and the death is saved; a database that is down keeps the grave in the world's data and gets it at the next try, once; and one real death through Forge's own events (the drops, the slots, the 35 XP points, nothing on the ground). Five rules were checked broken and fail there (PvP, the totem's spot, the world's copy first, the orbs given back, nothing while arriving). Not covered headlessly: MySQL (`bsp_is_graves`), a real client, Curios and the backpack and dank adapters with their mods, the 30-second resend on the server tick.

Only on a test server, and only if you want to check this part now: graves cannot be opened until GR-3 and GR-4, so items that go into a grave now wait there until then (they are kept). With Simply Graves removed from that server and `graves.enabled = true` in its `bsp_inventorysync-server.toml`:

- [ ] Start it: the log says "graves on, kept in the network database" (or "this world's own data" without the sync) and "tables ready" with no error; `bsp_is_graves` exists.
- [ ] With Simply Graves still installed, start it: "Simply Graves is installed, so this mod's graves stay off".
- [ ] Die from a fall with a few items and some levels: nothing drops, no orbs; chat says "Your grave is at x y z in the Overworld on <server>"; the database has one row in `bsp_is_graves` with those stacks and the XP.
- [ ] Die in water, then in lava: the grave's position in chat is a dry spot beside it.
- [ ] Die in the void: chat says the grave found nowhere to stand and everything is kept.
- [ ] Die twice without collecting: two rows.
- [ ] Get killed by another player: no grave, the items and orbs drop for them.
- [ ] Die with a Shatter Totem (not PvP): BSP-Core drops the totem as usual and it places itself after its timer; the grave's spot in chat is not the totem's.
- [ ] Die with a backpack holding items: the row exists; (opening it comes with GR-3).


## 2026-11-07: graves, part 2 (GR-2): the grave block

Covered headlessly (6 new GameTests, 120 in all, run twice): a death puts the block up where the grave says, facing the way the player faced, of the stone for the place, its block entity naming the grave, the owner and the time it turns public (an hour after the death); the stone follows the place (stone, deepslate below y 0, blackstone in the Nether, end stone in the End); breaking is refused, an explosion's block list loses the grave (and only the grave), pistons, water, lava, fire, the wither, the dragon and growing features leave it, it glows at 4, has no item and drops nothing; the clients get the owner and times with the server's clock (a client ten minutes slow still counts right) and never the contents; the floating text's lines for the owner, for others before and after it turns public; and the version check carries this exact mod version. Four rules were checked broken and fail there (breaking, the explosion filter, the facing, the placing). The fluid guard could not be shown failing: this headstone's size sits exactly on vanilla's own threshold for a solid block (35/48), so vanilla already keeps water and lava out; the two guards are there in case the shape changes. Not covered headlessly (no client in the GameTest server): the model and its textures, the floating text on screen, the glow as seen, Forge refusing a client with another version or without the mod.

On a test server with `graves.enabled = true` (and Simply Graves removed), with the new jar on the server and in your client:

- [ ] Join with the same jar: fine. Join with the 0.4.0 jar (or none) in the client: refused, with BSP InventorySync named.
- [ ] Die from a fall in the Overworld above y 0: a stone headstone where you died, its broad side facing the way you looked; your name over it and "Right-click to open" in gold; it glows faintly at night.
- [ ] Die below y 0, in the Nether and in the End: deepslate, blackstone, end stone.
- [ ] A second player looks at your grave: your name and "Public in 59:xx" in grey, counting down; walk 33 blocks away: the text goes.
- [ ] Try to break it in survival and in creative: it stays, with the red line "A grave cannot be broken". Light TNT next to it: it stays. Push it with a piston, pour water and lava on it, light a fire beside it: it stays.
- [ ] Middle-click it in creative: nothing is picked.
- [ ] Right-click it: nothing yet (the grave screen is GR-3).


## 2026-11-07: graves, part 3 (GR-3): the grave screen

Covered headlessly (13 new GameTests, 133 in all, run twice): the owner opens at once and others only after the hour; the layout (main rows, hotbar row, armour and offhand; 51 stacks make two pages); a click takes a stack back to its slot, the last one removes the grave and its block and closes the screen; Take all wears the armour again, puts the sword back in its hotbar slot, leaves what does not fit in the grave and keeps the screen open, in creative mode too; part of a stack when only part fits; the XP to the first opener only; two screens never take one stack twice, and a screen that missed another server's change takes nothing until it is shown the grave again; nothing can be put in (shift-click, drag, a click with an item on the cursor); a player who leaves while the database answers finds the stack back in the grave, never in their saved inventory; a grave still on its way to the database is not opened; an empty grave's block goes at a right-click, and a right-click a claim already refused still opens the grave; the screen closes 12 blocks away; the backpacks chosen to travel with the stacks taken (and the ones inside them). Eight rules were checked broken and fail there. Found and fixed by the tests: Take all let a stack whose own slot was full take another stack's free home slot (now every stack whose slot is free goes home first). Not covered headlessly: the real client's screen, Curios slots (their items come back into the main inventory, not the Curios slot), backpack and dank contents with their mods, MySQL.

On a test server with `graves.enabled = true` (Simply Graves removed), the new jar on the server and in your client:

- [ ] Die with armour, a full hotbar and some main-inventory items; respawn, walk back, right-click the grave: the screen shows your things laid out as they were, armour in the bottom row.
- [ ] Take all with an empty inventory: everything is back where it was, armour worn; the grave and its block are gone with a puff.
- [ ] Die again; fill your inventory with blocks first, then Take all: what fits comes back, the rest stays; drop some blocks from your own inventory in the screen and click the stacks left.
- [ ] Die with 10 levels: the first opening gives the XP back; open again: no more.
- [ ] A second player right-clicks your grave within the hour: "only <you> may open it for another mm:ss". After the hour (or with `privateMinutes = 0`): they can, and you see "<them> opened your grave".
- [ ] Two players with the screen open at once: a stack one takes disappears from the other's screen.
- [ ] Right-click your grave inside someone's claim or a protected region: it opens.
- [ ] Walk away with the screen open: it closes.
- [ ] Shift-click and drag your own items toward the grave: nothing goes in.


## 2026-11-07: graves, part 4 (GR-4): /grave, the admin commands and the 7-day and 30-day rules

Covered headlessly (10 new GameTests, 143 in all, run twice): after six days "go to it", after seven days `/grave recover` opens the screen wherever the player is; a grave with no spot is recovered at once; the list (newest first, the put-away one left out, [Recover] linking to `/grave recover <id>` only where allowed, "(from anywhere in 7 days)" otherwise); at 31 days a grave is put away (its block gone, the owner's list empty, the admin list says so), 29 days later it is still kept and 31 days later deleted; opening restarts the clocks; a put-away grave is refused to its owner and opened by an admin; an admin gives a whole grave once (the player has it all, the grave and block gone, a second give finds nothing); a grave with backpacks is not given to a player on another server; an admin removes a grave and its block, numbered newest first; the owner on another server gets the notice once; graves on by default with 7, 30, 30 days and 60 minutes. Seven rules were checked broken and fail there. Not covered headlessly: the command parsing and tab completion, the click on [Recover] in a real client, the sweep every 10 minutes and the notice poll every minute on the server tick (called directly), MySQL.

On a test server (Simply Graves removed; check `graves.enabled = true` in `bsp_inventorysync-server.toml`, a test build may have written false):

- [ ] `/invsync status`: "graves on, kept in the network database".
- [ ] Die twice in different places, then `/grave`: both listed newest first with where they are and "(from anywhere in 7 days)".
- [ ] Die in the void: `/grave` shows it with [Recover]; click it: the screen opens where you are.
- [ ] Set `graves.recoverAfterDays = 0`, `/invsync reload`, `/grave`: every grave has [Recover]; recover one standing on another server: you get the items; the block there goes at its next right-click.
- [ ] `/invsync graves <you>`: numbered list. `/invsync grave open <you> 1`: the screen, for you as the admin.
- [ ] `/invsync grave give <you> 1 <someone>` with them online: they get everything (what does not fit in the waiting popup); the block goes; you get "An admin gave your grave to ...". Run it again: "no grave number".
- [ ] `/invsync grave remove <you> 1`: gone, block too; the log lists every stack.
- [ ] Set `graves.archiveAfterDays = 1` and `deleteArchivedAfterDays = 1` on a test server with an old grave (or wait): within 10 minutes of a day without opening, it is put away (block gone, "Your grave ... was put away"); a day later it is deleted and the log lists what it held.
- [ ] Have a second player open your grave after the hour while you are on another server: within a minute you see "<them> opened your grave on <server>".


## 2026-11-07: graves audit, before 0.5.0

An audit by three independent reviews found loss and duplication paths and a few rough edges; all fixed. Covered headlessly (12 new GameTests, 155 in all, run twice): a take the database answers with an error after it landed is read back and handed over; an emptied grave stays as a marker so an old copy never brings it back; a new grave reaches the database only with a snapshot, and is dropped (with its block) when the logout save fails; drops another mod cancelled give the held orbs back; the screen's picture slots refuse every take and place; the End's arrival platform, podium and pillar tops are never a grave's spot; a creative player never breaks a grave; a client with the mod joins servers without it while a server takes only the same version; a networked grave's block survives a server that cannot reach the database; a player whose data is arriving opens nothing and takes no XP; an unreadable grave is refused untouched; a grave whose block a crash lost is recovered at once. The admin commands take ids now, and give makes the grave the recipient's (the tests for those were rewritten). Every fix was checked undone and its test fails there. Also fixed: the XP tests counted merged orbs once (vanilla merges equal orbs into one that counts twice). Not covered headlessly: a real MySQL transaction (`saveWithGraves`), the real client (creative left-click, the text at screen edges), the End's rebuild in play.

- [ ] On a synced test server, die and quit at once from the death screen: rejoin (here or elsewhere): the grave is there and your inventory is empty; nothing doubled.
- [ ] Stop MySQL, die, start MySQL again within a minute, respawn: the grave appears in `/grave` (it rode on the respawn save).
- [ ] In creative mode, left-click a grave: it stays and its name stays over it.
- [ ] `/invsync graves <you>` shows ids; `/invsync grave give <you> <id> <someone>`: in their `/grave` with [Recover]; the block is gone.
- [ ] Join a server without the mod (a vanilla test server) with the 0.5.0 client: allowed.
- [ ] Die on the End's obsidian arrival platform: the grave is set beside it, not on it.


## 2026-11-08: grave detail, 0.6.0 (GD-1 to GD-3)

Covered headlessly (10 new GameTests, 165 in all, run twice): the size B shape for all four facings, checked against points worked out by hand (base across the back half, stone 14 by 14, cap to 19/16, open in front and beside); the generated model has the shape's boxes, draws in the cutout layer (not mipmapped, so the 1-pixel strokes of the sigil do not fade within a few blocks), and has exactly two sigil faces, just off the stone's front and back, full-bright and unshaded, with the texture in the jar and the block's light still 4; a death puts the owner's profile with its signed skin on the block entity (a copy, the skin only), the world keeps it and the clients get it, and a 0.5.0 grave falls back to the default skin for the owner's id; the lean is the same for the same id, both ways occur, a grave is put up leaning as its id says, and a 0.5.0 grave (no lean in the world's data) reads as left; for every facing, a left-leaning head is on the left of someone standing in front (checked in world coordinates written out by hand, not through the code that turns the shape); the head is in the shape for every facing and lean (box worked out by hand: up to 13.66 sideways and 6.94 high); a look at the head from in front hits the grave on the head's face; a server level gets no ticker for a grave, and the client ticker exists for graves only (the ticker on a real client is not run here); motes only for a watcher within 16 blocks, about 3 a second, gold and green alike, over the grave from the ground to the cap, never inside the stone or the head. Two audits found no serious defect; their smaller points are fixed (motes only start in the open air, the sigil stands 0.1 px off the stone, a test that could not fail now checks fixed ids; the first audit's mipmapping was undone by the second, as it faded the sigil; the text's render box is a block wider each side, so a long name no longer vanishes at the screen's edge). Headroom (D28): a spot under a block with a collision shape or with anything where the cap reaches (a space one block high, a slab, scaffolding, powder snow) is not a grave's spot, a torch on a wall above leaves room, the highest spot in the world has room, and a death under a low ceiling puts the grave at the nearest spot with room. Every rule was checked broken from a backup and its test fails there (22 checks). Not covered headlessly (no client in the GameTest server): how any of it looks, the skin download, the head's lean on screen, the motes on screen and the Particles setting, the full-bright sigil under Embeddium or Oculus if the pack has them. Not tested on two real servers: the skin coming through the proxy (Velocity forwarding) onto the grave.

With the 0.6.0 jar on a test server and in your client (graves on):

- [ ] Die in daylight in the Overworld: a block-wide headstone on its base, its cap a little above a block; a golden sigil on the front and the back; your head out of the ground in front up to the chin, with your own skin, leaning to one side. The floating text sits above the cap, not inside it.
- [ ] Die a few more times on flat ground: the heads lean left on some graves and right on others; each grave keeps its lean after leaving and rejoining.
- [ ] At night or underground with no torches: the stone is dark, the sigil still bright gold front and back; the block's own faint light is as before (light 4: an F3 look at the block light next to it).
- [ ] Walk into the head and the stone: you bump into both, nowhere else; the outline (aiming at it) follows the stone, its base and the head. Right-click the head: the grave opens.
- [ ] Gold and neon green motes drift up around the grave, a few a second; walk 17 blocks away: they stop; come back: they start. Set Particles to Minimal: none; Decreased: fewer.
- [ ] A second player (different skin) looks at your grave: they see your skin on the head, not theirs.
- [ ] A grave made with 0.5.0, if one is still in the world: the new headstone, the head leaning left, the default skin for its owner.
- [ ] Facing each way (die looking north, east, south, west): the head is always in front of the sigil side and never inside the stone.
- [ ] If the pack has Embeddium or Oculus (shaders on and off): the sigil still glows, and the head and text draw normally.
- [ ] Look at a grave from far away (30 blocks and more), by day and night: the sigil stays a crisp gold shape and does not fade out; the stone may shimmer a little.
- [ ] Look at a grave with a long-named owner while turning so it slides to the screen's edge: the floating text stays until the grave itself is off screen.
- [ ] Die crawling in a tunnel one block high: the grave appears at the nearest spot with room above it (out of the tunnel), its cap clear of the ceiling.
- [ ] Join with a 0.5.0 client: refused, with BSP InventorySync named.

## 2026-11-08: the staff panel api (SU-IS2), the checkout claim

Covered headlessly (14 new GameTests, 179 in all, run twice; the audit's fixes below add 9 more, 188 in all): the checkout is taken only when nobody else holds it, and a refused claim changes nothing; an arrival whose poll saw the player free but whose claim lost to an offline change on another server waits for that server's release and then arrives with the change (before, it read the snapshot from before it); an arrival on the server writing an offline change waits for the write; the answer and the end of the write hold wait for the release to land; the Redis store claims through the database and tells Redis only when it took the checkout, and a stop releases it. The panel api: an offline player's snapshot read with every area in order, counts above a byte in backpacks (256) and danks (1000), a missing mod's item named, armour, Curios rows and cosmetic rows, and where each backpack and dank sits (ender chest, Curios back slot, inside another backpack, inside a shulker box); a player on another server read from the snapshot and named there; an offline change saved as an admin snapshot (under the server of the snapshot it changes, after the audit), noted "panel: <by>", the old version pinned, the checkout released, only the touched slot rewritten in the mod's own count field, every other module untouched; a missing mod's item removed and the rest kept as the original item; a Curios slot emptied; refused when the version moved (nothing saved or pinned), when the player is online on another server (that server named, its checkout untouched), while this server writes another change (busy), and with the sync off; adds stack onto like items, then fill empty slots, all or nothing, and are refused for armour and Curios (a dank slot locked to another item is skipped live, by Dank Storage's own check, untested here); a remove whose slot holds another item is refused; a live change saves the state before (pinned) and itself (noted), the note is not counted as a change by the next auto-save, the version is not used live, and a remove of more than is left is refused; a live Shatter Totem is shown locked and is never added or removed; a player still arriving is busy, read from the snapshot, and save-now saves nothing for them until they have arrived. Curios, Sophisticated Backpacks and Dank Storage are not loaded in the GameTest server: their parts were tested on snapshots written by hand in each mod's stored form, as read from the mods' jars (Curios 5.14.1; Sophisticated Core 1.5.12 with Backpacks 3.26.12 on the servers, 1.5.24 with 3.26.19 in the pack folder, stored the same way; Dank Storage 16). An unknown area answers FAILED, a backpack no longer there CHANGED. Every rule was checked broken from a backup and its test fails there (21 checks), the files restored byte for byte.

**Audit (AUD-5, 2026-11-09)**, three independent reviews, the owner's answers in D29. Covered headlessly (9 more GameTests, 188 in all, run twice): a release sent while the arrival's claim is still on its way goes after it; an offline change waits for another change of the same player on this server and for this server's own logout save of them; a claim whose answer was lost is released; a failed pin is said, the change still saved; an offline change is saved under the server id of the snapshot it changes (panel and `/invsync edit` offline); an editor change never carries a panel's note; a change never creates a section the snapshot lacks, and one aimed at it fails; a live totem is read as a locked inert copy, never live, and neither it nor a shulker box holding one is added or removed; offline, backpacks and danks only give items up; an item carrying a backpack's contents id is never added; a linked-storage backpack is read-only; a refused login answers FAILED; a live change with the sync off is made and says it is not saved, a blank name is noted as staff; a malformed request (no change, no area, an unknown area, no such slot) answers FAILED. The test snapshots now match the mods' saves (every backpack slot with `realCount`, a tier-four dank for 1000 items), and three assertions that could pass for the wrong reason now check the server that holds the player and the claim's own release. 28 more rules checked broken from a backup: 27 fail their tests; the 28th (two writes at once) is covered by the check that a write in progress counts as this server saving the player. Not covered headlessly: a mod's own handler throwing during a live change (the slots written are put back; no test can make Curios, a backpack or a dank throw here), and server stop during an offline change (it waits for the change; the stop is not run in GameTests).

Not covered headlessly: the claim on a real MySQL (the conditional `INSERT ... ON DUPLICATE KEY UPDATE`, never run against a database); every live change in Curios, a backpack or a dank (through Curios' handler, the backpack's own wrapper, the dank's inventory, all by reflection); a backpack's stack upgrades and filters and a dank's tier limit on a live add; two real servers.

Nothing in the game calls the api yet: Server Utilities' staff panel will (its phase 3). Until then these checks wait for something that calls `InventorySyncApi.read`, `edit` and `saveNow`. On two test servers sharing the database (call them A and B), every client and both servers on this jar:

- [ ] Read a player on A from A: `live` true; their inventory, armour, offhand, ender chest, Curios slots (ring, back, ...), every backpack they carry and every dank match what they see, counts included (a backpack with a stack upgrade holding more than 64 in a slot; a dank holding thousands).
- [ ] The places: a backpack in the ender chest, one on the Curios back slot, one inside another backpack, one inside a shulker box in the inventory: each area's place says so.
- [ ] With a Shatter Totem in the hotbar: shown, locked; a remove and an add of a totem are refused, the totem stays.
- [ ] Live on A: remove 5 from a stack in the inventory; add 10 to the ender chest; remove from a Curios ring slot; add to a backpack (with the backpack open on the player's screen, and closed); add to and remove from a dank (open and closed). Each time the player sees the change at once, nothing is duplicated, and the change survives the player moving an item in that backpack or dank right after (the backpack's own copy in memory was changed, not just its saved data).
- [ ] A live add into a backpack with a filter upgrade or a memorised slot does not put the item where the backpack would refuse it; one with a stack upgrade takes more than 64 per slot; with a void upgrade nothing is voided. A live add to a dank of an item on Dank Storage's blacklist is refused (NO_ROOM).
- [ ] A Shatter Totem in the hotbar reads as locked, and what the read hands out is an inert husk (not a live totem). A linked-storage backpack (Ender Linker) reads as read-only; a remove from it is refused.
- [ ] After a live change: `/invsync snapshots <player>` shows two new `admin` snapshots, the older pinned; `/invsync restore <player> <older>` undoes the change.
- [ ] Read the same player from B: `online` true, `serverId` A, `live` false; an edit from B answers `ONLINE` naming A.
- [ ] The player logs out. From B, remove an item from a backpack in their snapshot and from a dank: `OK`; an add to either is refused (offline they only give items up). They log in on A: the backpack and the dank have the change, the dank keeps its contents and does not take another dank's (its frequency is renumbered only on a server other than the one that saved the snapshot), and nothing else of theirs changed.
- [ ] From B, start an offline change while the player logs in on A at the same moment (as close as you can): either the change answers `ONLINE` and nothing changed, or it is `OK` and they arrive with it; never `OK` with the change missing.
- [ ] Offline: read twice, change once from each read: the second answers `CHANGED` (live, the slot is checked instead: a second remove goes through while enough is left).
- [ ] From the panel and from `/invsync edit` on the same server, change the same offline player at the same moment: one goes through, the other answers busy.
- [ ] `saveNow` on a player of A: a new `admin` snapshot; on a player still loading their items: 0, nothing saved.
- [ ] The server log has one "panel: <by> changed ..." line per change.

## 2026-11-09: returning a grave (D30)

Covered headlessly (9 new GameTests, 197 in all, run twice): a returned grave puts each stack back in the slot it came from (a sword in hotbar 0, a helmet worn, stone in slot 9), gives its XP, empties the grave, and a second return finds nothing; a grave holding only XP gives the XP; with a full inventory only what fits comes back (the helmet into its free armour slot, the XP reaching them), the rest stays in the grave, and a put-away grave is brought back with no block, recoverable with `/grave` at once, even when nothing at all fits; a standing headstone is refused, and so is one of this server whose block is missing; another player's grave is not found, by the list and by the return itself; an id of 7 characters is not found; stacks that could not be handed over after all (the inventory filled while the grave was written) are counted as left, named, and wait in a new grave kept under the server their contents came from, and when the player died meanwhile the XP waits there with them; an offline player's return marks the grave and leaves a hint, asking again is harmless, the minute round returns it (and saves the player), the mark and the hint are spent, and an arrival finds a mark even without its hint; a return whose grave changed meanwhile is tried again the next round; a player still arriving is queued and gets it once their data is here; a player whose login was refused is answered FAILED and gets nothing; a player on another server is named, nothing marked; offline with the sync off fails. After the audit (AUD-6), 13 more rules checked broken from a backup: 12 fail their tests; the 13th (the delivery skipping a player whose data has not settled) is covered by the return's own check, which a test breaks on its own (it fails) and together with the delivery's (it fails). Not covered headlessly: the command's parsing and its reply in chat, the arrival hook through the real restore event, the minute round on a running server, `InventorySyncApi.graves`/`returnGrave` themselves (they need a running grave service), a mod failing mid-return (answered FAILED; nothing in the GameTest server can make it throw), backpacks and danks inside a returned grave from another server, two servers.

With this jar on a test server (graves on):

- [ ] Die in the void (or anywhere a grave cannot stand). `/invsync graves <you>` lists it "could not be placed". `/invsync grave return <you> <id>`: everything is back in the slots it was in, armour worn, the XP back; you are told "An admin returned your grave"; the console logs who returned it.
- [ ] Again with a nearly full inventory: what fits comes back, the message says how many stacks wait in the grave, and `/grave` [Recover] gets the rest.
- [ ] A put-away grave (`/invsync graves` says "put away") returned with a full inventory: nothing comes, but the grave now shows in `/grave` as recoverable.
- [ ] A standing headstone: the return is refused and says where it stands.
- [ ] Log out, return your grave from another account or the console: "they get it at their next login". Log in on another server of the network: it comes back right after your items load.
- [ ] While you are on server A, run the return on server B: it answers that you are on A.
- [ ] A grave holding a backpack, returned on another server than the one where you died: the backpack comes back with its contents.
- [ ] LuckPerms: a player in a group that denies `command.*` cannot see `/grave` until `command.grave` and `command.grave.recover` are set true; a non-operator staff member with `command.invsync` set true can use every `/invsync` subcommand but `edit`; with `command.invsync.reload` (or any other) set false as well, that one is hidden from them.

## 2026-11-09: what a grave holds (SU-IS3)

Covered headlessly (2 new GameTests, 199 in all, run twice): a grave in the network database read by its short id gives its XP and the areas `grave`, then its backpacks (one inside another) and its dank, all read-only; one slot per stack, a live Shatter Totem as a locked inert copy, a missing mod's item named; the backpack in grave slot 3 with its 300 cobblestone, the one inside it placed in the first, the dank in slot 4 with its 2000 dirt; reading changed nothing, not even the grave's clock; by its whole id too, from this server's own data with the sync off; an unknown id, an id of 7 characters, another player's grave and an emptied grave read as empty; an `edit` aimed at `grave` is refused. 6 rules checked broken from a backup: 5 fail their tests; the 6th (the grave area offered for adds) is covered by the rule that a stored read never offers adds there. After the audit (AUD-7, 2026-11-09), 1 more GameTest (200 in all, run twice): the stored contents of a backpack whose item left the grave are not listed, a backpack inside a shulker box in the grave is placed with the box between, a missing mod's item counting 200 in a backpack is named with its count, a totem in a shulker box and one in a backpack's stored contents are locked inert husks and the containers holding them are locked up to the grave slot, reading changes nothing byte for byte; and `read` husks a totem nested in a shulker box, two boxes deep too, live and from a snapshot, leaving the player's own box untouched. 5 more rules checked broken: all 5 fail. Not covered headlessly: `InventorySyncApi.graveItems` itself (it needs a running grave service), real backpacks and danks (the mods are not loaded in the GameTest server).

With this jar on a test server (graves on), through whatever calls the api (Server Utilities' panel):

- [ ] A grave holding a backpack and a dank: the panel lists its stacks, then the backpack's and the dank's contents, matching what a return then gives back.
- [ ] A grave holding a Shatter Totem (if one can end up there): shown locked; nothing a panel does with the shown copy makes a live totem.
- [ ] Reading a grave does not count as opening it: its 7-day and 30-day clocks do not restart.


## 2026-11-10: a Compact Machine works only on its home server (D31, CM-1 and CM-2, with the AUD-8 audit fixes)

Covered headlessly (18 new GameTests, 218 in all, run twice; a lodestone stands in for a machine, since the GameTest server has no Compact Machines):
- **The mark:** an unmarked bound machine takes the server's id and a mark already there is never changed, `room_pos` untouched; unbound machines and other items with a `room_pos` are never marked; a machine in a shulker box, and in a shulker box in a bundle, is marked; nothing is marked with no server id.
- **Saves and restores:** a logout save marks the machines in the inventory, a shulker box and the ender chest with that server, keeps one marked elsewhere, and another server restores them so; a snapshot saved before the mark gives its machines the server that saved it; machines in Curios- and backpack-shaped data are marked.
- **Without Compact Machines:** a server without the mod marks nothing with its own id (save, drop, give), while a restore still marks with the snapshot's server.
- **Refusal at the click:** placing a machine marked for another server is refused at the right click (denied, last of all listeners, so a listener that allows it cannot undo that) and through the real placement path with no place event fired (nothing set and rolled back), the item staying in the hand; the player gets one action-bar line naming the home server and the hand's slot again, and a second click within the second sends the slot but no second line; the offhand and creative are refused too.
- **Refusal by any route:** past the click, the guard at `BlockItem.place` refuses Dank Storage's route (the selected item's own useOn while the hand holds something else), a call through the stack, and a placer with no player, none firing a place event; the same route places a machine of this server.
- **Placed when allowed:** a machine is placed on its own server (its id in another case too), unmarked, unbound, and with the sync off.
- **Drops, gives, graves:** a dropped bound machine (also one in a dropped shulker box) takes this server, one marked elsewhere keeps its mark; a machine given through the network queue carries the giving server's mark; a grave stores its machines marked with the server of the death, and a grave stored unmarked gives them, and a machine in its dank contents, the grave's server; one returned through the real `/invsync grave return` path arrives marked so.
- **The command:** `/invsync machine` works through the command tree at level 2, not at level 0, and fails cleanly from the console; it shows, sets and clears the mark of a bound machine in hand and refuses other items; setting an id that is neither this server nor listed warns, and a clear says the machine becomes this server's.
- **Defaults:** `compactmachines:room_history` is excluded by default.

26 rules checked broken from a backup, each failing its own test: the 15 of the first build and the 11 of the audit (the mixin, the place guard, the listener's priority, the once-a-second line, the slot sent again, the give's mark, marking without the mod, the room history default, the unknown-server warning, the clear's reply, the click's denial). Once, not kept in the build: the first build's refusal against the real Compact Machines 6.0.3 jar (deobfuscated into the dev run for that one run): a real `machine_normal` marked for another server was refused at the right click and by the backstop of that build, kept in the hand, the rolled-back placement left no room binding, and at home it was placed and bound to its room.

Not covered headlessly: Compact Machines' own drop and the Personal Shrinking Device, the mixin against the real machine item, the real Dank Storage, Curios, Sophisticated Backpacks and Create (none is loaded in the GameTest server), the tooltip and what the client shows after a refusal (no ghost block or count), two servers.

With this jar on two servers of the network (A and B, Compact Machines on both, the sync on) and on the client, in survival:

- [ ] On A, place a machine, enter it with the Personal Shrinking Device so it has a room, break it. The item's tooltip ends with "Room on A" (your server's id).
- [ ] Carry it to B (any teleport). Right-click the ground with it: nothing is placed, the machine stays in your hand with the same count, and the action bar says "This Compact Machine's room is on A. It only works there." No ghost block, no ghost count. Hold right-click: the line does not flicker or repeat more than once a second.
- [ ] The same with the machine in your offhand and the main hand empty.
- [ ] Right-click a chest on B with the A machine in hand: the chest opens (the refusal line may show as well).
- [ ] Put the A machine in a Dank Storage, select it in construction mode, right-click the ground on B: nothing is placed, the machine stays in the dank.
- [ ] Marking inside containers: on A run `/invsync machine clear` on the machine (it is now unmarked), put it in a shulker box (and, separately, in a backpack), save or switch server so A saves you, carry it to B, take it out and try to place it: refused, naming A.
- [ ] Go back to A: it places, and the Personal Shrinking Device enters your own room with everything in it.
- [ ] An unbound machine (fresh from crafting) places on B and makes its room there; break it: its tooltip now says "Room on B".
- [ ] Give a bound machine to another player on A: it places for them on A.
- [ ] On B, holding the A machine: `/invsync machine` says its room is on A; `/invsync machine home Bx` (a typo) warns that Bx is not a network server; `/invsync machine home A` sets it back quietly.
- [ ] A Create deployer on B holding the A machine does not place it (it is refused at its own right click; nothing is logged).
- [ ] Die on A with a bound machine somewhere a grave cannot stand (the void), then on B `/invsync grave return <you> <id>` (or `/grave` [Recover] on B): the machine comes back saying "Room on A".
- [ ] `/invsync give <you> compactmachines:machine_tiny{room_pos:[I;3,0]}` run on A while you are on B: the machine arrives saying "Room on A".
- [ ] Each server's `bsp_inventorysync-server.toml`: add `compactmachines:room_history` to `sync.excludeCapabilities` (existing files keep their old list).


## 2026-11-18: graves keep inside the world border (GB-1, with the AUD-9 audit fixes)

Covered headlessly (15 new GameTests, 233 in all, run twice; Region Guard is not in the dev run, so its border is set through `RegionGuard.borderForTests`; each test that sets a border runs in a batch of its own and puts it back):
- **Minecraft's border:** a death 2 blocks from the edge puts the grave at the nearest spot with 5 whole blocks to the edge; a death 4 blocks past the edge still gets a standing grave, inside with the margin; a dry, free spot on stone 4 blocks from the edge is not a grave's spot, 7 is. A shrinking border counts at the size it is shrinking to.
- **Region Guard's border**, on its north side: a death 1 block inside puts the grave 5 whole blocks in. With Minecraft's edge far off and Region Guard's close by, Region Guard's decides; when the two do not overlap, Region Guard's alone.
- **The column's top:** a death past the edge inside solid rock, with no room within the search radius there, puts the grave on top of the nearest column inside. **The Nether:** the same death there, sealed in netherrack, gives a grave with no block, never one on the roof.
- **Far away:** a death 3,000 blocks past a border, in land nobody had loaded, loads that land and keeps a grave that never stands outside the border. What stands there comes from the world's seed (a fresh test world takes a random one, so it may be ocean or solid rock), so the test then lays its own ground there: the same death gets a standing grave at the nearest columns inside.
- **The margin** follows `graves.borderMargin` (2 in one test); the arithmetic counts whole blocks (half-block edges round inwards, a border too narrow for the margin keeps its middle blocks).
- **Standing graves:** one too close is moved to the nearest spot far enough in, written at its revision, its old headstone gone, the new one keeping its facing, public time, network flag and head; one far enough in is left alone; a second run moves nothing. The real start (`GraveService.restart`, as at server start and `/invsync reload`) reads the margin again and moves a grave in the End. With the store answering late: two graves headed for one spot each get their own, each headstone holding its own grave; a death that takes the spot meanwhile keeps its headstone and the moved grave is kept without a block. In the Nether, a grave with no spot inside loses its block. On a synced server, graves in the database and one still waiting in the world's data all move, and the owner gets one notice naming all three.

17 rules checked broken from a backup, each failing its own test: the spot rule, the start moved inside, the column-top step, Region Guard's border, the whole-block arithmetic, moving only graves too close, the old headstone removed, the public time kept, the facing kept, the death path using the new search, the new place written; and from the audit: one grave at a time, the spot checked again before placing, the waiting graves included, the shrinking border, the non-overlapping borders, the taken spot written as no block.

Not covered headlessly: MySQL (`updateGrave` now also writes `dimension`, `x`, `y`, `z`; `placedGraves` is a new query); a store answer that is lost (the read-back) and the old chunk loaded again before its headstone is removed (both need a database that answers late or not at all); two notices for one owner at once (the in-memory store cannot race); the real Region Guard api (its 0.6.0 jar on the servers has `RegionGuardApi.regions().border(ServerLevel)`, checked with javap); a linked edge; a real client.

With this jar on a test server with Region Guard, in survival, as an admin with Region Guard's bypass **on** (without it Region Guard moves you back inside before you can die outside; the grave rule ignores bypass). A border is set with `/rg border set <width> [<centerX> <centerZ>]` while standing in that world; `/rg border` shows it.

- [ ] Walk outside the Overworld border and die there (`/kill`). Chat names a grave position inside the border; it stands there, at least 5 blocks from the wall, and opens with a right-click. The log line ends "...so the grave was put inside".
- [ ] Die 2 blocks inside the edge: the grave is 5 or more blocks in, not where you fell.
- [ ] The same in the Nether and in the End with Region Guard borders set there: the grave is inside Region Guard's border. In the Nether it is never on the roof.
- [ ] At an edge linked to another server: die at the edge; walking to the grave does not ask about travelling.
- [ ] Die far outside the border (100+ blocks) underground: the grave stands at the nearest place inside, on the surface if there is no room at your height.
- [ ] Before updating, note graves standing outside or next to a border (`/invsync graves <player>` shows where), ideally two of one player close together. After the update and a restart: each stands inside at its own spot, facing the same way with the same head; the owner gets one notice listing them (at once, or within a minute on another server); one log line "moved from ... to ..." each. A grave far from any border is not touched.
- [ ] `graves.borderMargin = 10` in `bsp_inventorysync-server.toml`, `/invsync reload`, die at the edge: the grave is 10 blocks in.


## 2026-11-24: each server keeps its own known waystones (WS-1, 0.8.2)

Covered headlessly (1 new GameTest, 234 in all, run twice): `PlayerPersisted.BalmData.WaystonesData` is not saved even with an empty `sync.excludeForgeData`, the rest of `PlayerPersisted` and of `BalmData` still is; a snapshot saved before 0.8.2, still holding the list, leaves the arriving server's own list untouched; the same through the registered module. The test fails without the rule (checked before the fix). Read in Waystones 14.1.21's and Balm 7.3.34's bytecode (the jars on all seven servers), and confirmed on real player files from BSP-Spawn and BSP-Sanctuary: the list is `ForgeData.PlayerPersisted.BalmData.WaystonesData.Waystones` (Waystones goes through Balm's persistent data), and `PersistentPlayerWaystoneData.getWaystones` removes every id its server's `WaystoneManager` does not have, called from the login handler and every use of the list.

Not covered headlessly: the real Waystones mod (not in the dev run), two servers.

With 0.8.2 on two servers (A and B, both with waystones) and the client:

- [ ] On A, activate two waystones. Go to B, activate one there and use it. Back on A: both A waystones are still in the menu.
- [ ] On B again: B's waystone is still known there.
- [ ] A warp stone used on A and then on B at once: the cooldown is per server now (expected).

## 2026-11-24: a BSP-Core player reset (PR18)

Covered headlessly (6 new GameTests in `PlayerResetTests`, run twice; the handler is called directly, since this repo builds against a BSP-Core without the event, and once through a stand-in event class registered by name and posted on the bus): on the origin, the player's waiting gives, their Cancel, `grave_notice` and `grave_return` go and their graves on every server become empty markers (another player's rows, and an extra of another kind with the same key, stay; an old copy of a grave sent again is refused), a headstone of theirs standing here is removed, a grave in this world's data becomes a marker, the snapshot history stays and the reset is recorded in the world data; a late server forgets gives, the Cancel and graves from before the reset (not one given inside the 5 s grace or after, not a later grave) and removes their headstone there, but leaves the notices and hints; the same reset heard twice forgets nothing made after it; with the sync off, the server's own gives and Cancel go wherever the reset was typed, and a Cancel made after the reset stays; a grave write refused once is read again and retried; a grave whose write keeps failing keeps its headstone, is not listed by `/grave`, is refused by `/grave recover`, opens as empty for its owner and for others (its block then goes), and is still not offered once its block is gone; a stack and a queued grave return from before the reset whose deletes failed are not handed over at the next login, even with this server's record gone, from the `bsp_core:ResetAt` the player carries, while stacks given after the reset or inside the grace are; the world-data record survives a save and load; `/invsync restore` of a snapshot from before the reset onto the reset player brings the items back and keeps their `bsp_core:ResetAt`, and the admin save that follows carries it; a missing event class (or a class that is not an event) registers nothing.

Not covered headlessly: BSP-Core's real event (its class, its Redis notice to other servers, its late read after downtime), BSP-Core's `PlayerResetLedger` read by reflection (absent from the dev run's BSP-Core), BSP-Core's clear and `saveNow` at the settle, MySQL, two servers.

With a BSP-Core that has `/bsp player reset` on two servers (A and B) sharing the database:

- [ ] On A, `/invsync give` an offline test player some items that wait; kill them on B so a grave stands there; queue a grave return for them. Reset them on A with `/bsp player reset <name> confirm`.
- [ ] A's log: "BSP-InventorySync: <name> was reset here: ... forgotten; their snapshots are kept", with the emptied grave and dropped stacks listed. B's log: "was reset on another server".
- [ ] The headstone on B is gone (or, if B heard of the reset after A had emptied the grave, it disappears when right-clicked: "This grave is empty").
- [ ] Restart B, then have the player log in there: still nothing from before the reset.
- [ ] The player logs in: an empty inventory, no waiting-items popup, no grave returned, no grave notice; `/grave` lists nothing.
- [ ] `/invsync snapshots <name>` still lists the old snapshots; `/invsync restore <name> <version>` of one from before the reset (they are online) brings the old inventory back. They log out and in, on A and then on B: the old inventory stays (BSP-Core does not wipe them again).
- [ ] A new `/invsync give` after the reset reaches them as usual.

## 2026-11-24: a BSP-Core season reset (SR10, 0.8.4)

Covered headlessly (5 new GameTests in `SeasonResetTests`, 245 in all, run twice after the audit; the handler is called directly, since this repo builds against a BSP-Core without the season reset, and once through stand-in event classes registered by name and posted on the bus): on the origin, every player's waiting gives, Cancels, `grave_notice` and `grave_return` go and every grave on every server becomes an empty marker (an extra of another kind stays; a stack given inside the 5 s grace stays; an old copy of a grave sent again is refused), a headstone standing here is removed, a grave in this world's data becomes a marker, every snapshot stays, the reset is recorded in the world data and holds for any player; the same reset heard again keeps what came after it, grave notices and return hints included; another server changes none of the database's rows but removes its old headstones (not one from after the reset) and empties its own copy, and afterwards hands over no old stack or queued grave return, lists and recovers no old grave, while a stack given after the reset is handed over; a Cancel from before the reset left in the database does not count at a switch, one made after it does; the record survives a save and load beside the players' own resets; with the sync off the server's own stacks, Cancels and graves go wherever the reset was typed, a Cancel made after it stays; `/invsync restore` of a snapshot from before the reset keeps the live player's `bsp_core:SeasonReset` and `bsp_core:ResetAt`, already when `InventoryRestoredEvent` is heard (with the restored items in place), and a snapshot with a higher season mark keeps its own; an event without `isSeasonReset()`, or answering false, changes nothing; missing getters read as false or 0; BSP-Core's own `SeasonEvent$Ended` of a full reset reads as no season reset; the reset time is the event's own `getResetMs()`, else BSP-Core's season start, and only the origin falls back to now; a missing event class, or one that is not an event, registers nothing.

Not covered headlessly: BSP-Core's real season reset (its event with the new getters, the Redis notice to other servers, a server that hears of it after downtime, its wipe at the login settle after this mod's restore), MySQL (two new reads: every waiting stack, and every extra key of a kind), headstones in unloaded chunks, two servers.

With BSP-InventorySync 0.8.4 and a BSP-Core that has `/bsp season reset` on two servers (A and B) sharing the database:

- [ ] Before: `/invsync give` an offline test player items that wait; kill a second test player on B so a grave stands there; queue a grave return for a third. Note `/invsync snapshots <name>` for one of them.
- [ ] Run the season reset on A. A's log: "BSP-InventorySync: season reset typed here: ... forgotten ... every snapshot is kept", with the emptied graves and dropped stacks listed. B's log: "season reset heard from another server", with a headstone taken down.
- [ ] The headstone on B is gone (if its chunk was not loaded, it opens as empty when right-clicked later).
- [ ] Each test player logs in: an empty inventory (BSP-Core's wipe), no waiting-items popup, no grave returned, no grave notice; `/grave` lists nothing.
- [ ] Restart B, log in there: still nothing from before the reset.
- [ ] `/invsync snapshots <name>` still lists the old snapshots; `/invsync restore <name> <version>` of one from before the reset (they are online) brings the old inventory back. They log out and in, on A and then on B: the old inventory stays (BSP-Core does not wipe them again).
- [ ] A new `/invsync give` and a new death after the reset work as usual.

## 2026-12-08: graves open at once in arena battles (RG-IS1, 0.9.0)

Covered headlessly (7 new GameTests in `ArenaGraveTests` and 1 in `GraveBorderTests`, 253 in all, run twice; five deliberate breaks each caught; Region Guard's answer comes from a test hook, since the dev run has no Region Guard): a fall death where Region Guard says "open" gives a grave public from the death, its headstone public from the death and reading "Right-click to open" for anyone, the "Anyone may open it now." line, opened by someone else by id and by a right-click, kept through a save and load of the world's data, and still open when its headstone shows a later time; Region Guard is asked once, at the death spot, also when the grave stands elsewhere (a death in water), and for a void death at the same x and z at the world's floor; the same death outside a battle keeps the private hour (refused to others by id, nothing new written); a PvP death in a battle makes no grave, leaves the drops and does not ask Region Guard; a battle's grave moved inside the world border keeps its time (its new headstone public from the death); a battle's grave made on server a is open to anyone on server b, its time kept in the shared store and through an opening; Region Guard missing, older (no `gravesOpen`), failing or with no service all read as "not open", and an older grave (no time of its own) follows the setting.

Not covered headlessly: the real Region Guard (API 12, its `graves-open` flag and battles), MySQL (the new column, adding it to an existing table, a database user without the right to add it), the client headstone text in game, two real servers.

With BSP-InventorySync 0.9.0 and BSP-Region Guard with API 12 on a server with an arena:

- [ ] Start the server against the existing database: the log says "added the column public_at to <prefix>graves" once; a second start says nothing about it.
- [ ] Start an arena battle. A player dies to a fall or a mob inside the arena: a grave appears, the player is told "... Anyone may open it now.", and a second player sees "Right-click to open" on the headstone and can open it at once.
- [ ] The second player can also open it after a restart of the server, and (network) the owner's `/grave` on another server lists it as usual.
- [ ] A PvP kill in the battle: no grave, the drops lie on the ground.
- [ ] A player knocked into the void under a running arena: their grave (or `/grave` entry) is open to others at once (Region Guard 0.11.1 counts the floor of an arena's column as inside it).
- [ ] After the battle ends, a death in the arena gives a grave that others must wait for ("Public in 59:..").
- [ ] A death outside any arena during the battle: the usual private hour.

## 2026-12-10: raid kit gear in graves (0.9.1)

Covered headlessly (7 new GameTests in `KitGearTests`, 260 in all, run twice after the audit AUD-14, against BSP-Core 1.31.0, calling BSP-Core's own `RaidKitGuard.ejectFromForeignSlots` as its player tick does; before the fix the grave test showed 6 marked copies handed out after three ticks with redraws, the grave still holding both originals; each of the four fixes undone fails its test): a grave holding a marked sword and a box holding marked apples shows unmarked pictures (the box keeps its contents), BSP-Core hands out nothing after ticks and redraws, Take all gives the real marked stacks and BSP-Core leaves them in the inventory; the waiting-items popup shows a marked chestplate unmarked, hands out nothing, and Deposit gives the real one; the admin editor on a raider shows their marked sword unmarked and the admin gets no copy; taking from a grave made on another server leaves its raid kit gear behind (removed) and hands over the rest, while a grave of this server hands kit gear over; with a full inventory the kit gear (a box holding marked pearls) is still removed and the rest waits; an admin return of such a grave reports only what arrived; an admin who disconnects holding an item on the editor's cursor keeps nothing (inventory and saved snapshot) and the edited player keeps it. Seven fixes, each undone, fail their test.

Not covered headlessly: the real client (the picture tooltip has no BSP-Core raid kit line), Region Guard's raids, two real servers, kit gear inside a Sophisticated Backpack or a dank (left to BSP-Core: request RK-IS1).

With BSP-InventorySync 0.9.1, BSP-Core 1.31.0 and Region Guard 0.11.1 on a raid server:

- [ ] A raider dies to a mob or a fall carrying raid kit gear: another raider opens the grave and sees the gear; no copy appears in their inventory while the screen is open, however often they click.
- [ ] Taking the gear (one stack, or Take all) gives the real gear; the grave no longer shows it.
- [ ] On a main server, `/grave recover` on a raid grave that still holds kit gear: everything else is handed over, and "N stacks of raid kit gear stayed behind" is shown.
- [ ] `/invsync edit` on a raider who carries kit gear: no copy reaches the admin's inventory.
- [ ] An admin opens `/invsync edit <player>`, picks a stack up onto the cursor and disconnects: on rejoining, the admin does not have it, and the player still does.
