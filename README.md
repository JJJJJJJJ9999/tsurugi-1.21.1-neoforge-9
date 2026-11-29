# Tsurugi (Muramasa-style power armor) – Forge 1.20.1 + NeoForge 1.21.1

Two sibling projects with identical gameplay:

- `tsurugi-forge-1.20.1/` – Forge 47.3.0, Java 17, ForgeGradle 6
- `tsurugi-neoforge-1.21.1/` – NeoForge 21.1.172, Java 21, ModDevGradle

## Build

```
cd tsurugi-forge-1.20.1      # or tsurugi-neoforge-1.21.1
gradle wrapper --gradle-version 8.8   # once, if you have no wrapper
./gradlew build               # jar ends up in build/libs/
./gradlew runClient           # to test
```

**Not compiled yet.** I had no network access, so neither project has been built or run.
Expect to fix a few API mismatches. The plugin versions (`net.neoforged.moddev` 1.0.21,
NeoForge 21.1.172) may also need bumping to current ones.

## Gameplay

**Crafting**
- **Tsurugi Core**: 4 iron ingots (corners), 4 redstone (edges), 1 diamond (center).
- **Tsurugi Briefcase (Mass-Produced)**: the core surrounded by 8 leather. The briefcase is the item you carry and use.

**Carrying the briefcase** (anywhere in the inventory) turns on the sensors, range 40 blocks (64 when piloting).
Flagged entities get a see-through outline box, plus an action-bar summary and a chime for new threats:

| Colour | Meaning |
|---|---|
| Orange | Hostile (`Enemy` or MONSTER category, so modded mobs are included) |
| Red | Any mob targeting a player, or aggressive |
| Yellow | Acting: swinging its arm (mining/attacking, including other players and modded miners), a player who just broke a block, an Enderman carrying a block |
| Magenta | Danger: fusing creeper, lit TNT |
| Green | Passive / peaceful mobs (animals, villagers, calm neutrals), plus your own pets, allies and golems. Shown with their name, never in the action-bar summary or alerts |
| Purple | Any living entity added by another mod (not `minecraft:`), hostile or not. Turns **red** if it is targeting a player or flagged aggressive |

Your own pets, team members and player-made iron golems show as green (peaceful), never as threats.

**Keys**: `B` open Tsurugi storage, `V` call/dismiss the Tsurugi, `R` hold for flight and thrusters, `G` cycle the sensor ESP: entities through walls, entities in line of sight, chests only, off (then back to the start; default through walls), `X` hold to fire the arm cannons.

**Boarding**: right-click the briefcase, or press `V`. The suit engages and you get the Type-00 blade. Your own armour is
left exactly as it is. Disengage the same way. Suit pieces cannot be dropped, and the suit dissolves if you lose the
briefcase or die (your night vision / diagnosis settings are remembered).

**Size and camera**: a piloted player is 20% bigger (model, hitbox and camera height), so you stand taller than normal and need to crouch through 2-high gaps.

**Movement**: +50% speed, a jump of about 5.6 blocks (clears 5), and 2 blocks of step height. All of it needs power.

**Boosters**:  and four booster pods sit on the back. Whenever you are flying (gliding or thrusting), they shoot flame and smoke.

**Armor**: the Tsurugi armour is **separate from the armour you wear**. It is not in your armour slots: it is a layer drawn
over your own armour (you see your helmet, chestplate etc. under it) and you can equip any armour normally. Its defense
**stacks on top** of the real armour's: +24 armor points, +4 toughness, +0.2 knockback resistance (vanilla caps the armor
attribute at 30 points, and damage reduction at 80%). Unbreakable. You can see the four pieces in the first four slots of
Tsurugi Storage (display only). Fall damage is cut heavily (first 20 blocks free, then 25%). Wall crashes while gliding do 25% damage.

**Fire immunity**: while the suit is engaged you take no fire, lava, hot-floor or fireball damage and you don't burn. Free.

**Gliding**: jump again while airborne, or hold `R` in the air, to start gliding (the suit has its own glide, it does not need an elytra).

**Flight and thrusters**: hold `R`. On the ground you launch upward; once airborne you enter glide flight and the thrusters accelerate you in the direction you look (releasing `R` keeps you gliding). Flame, smoke and sound effects play.

**Tsurugi storage**: while the suit is engaged, a **Tsurugi Storage** button appears above the top-right of your inventory
screen (or press `B`). It opens a private 54-slot inventory (`ROWS` in `TsurugiStorage`); the first 4 slots show your Tsurugi
armour (display only), the rest are storage. A **Back to Inventory** button on that screen returns you to your normal inventory.
Free: no hunger cost. Contents are saved with the player, survive logout/respawn, and drop on death unless `keepInventory` is on.
It closes when the suit is dismissed; suit items can't be stored in it.

**Diagnosis**: say `run diagnosis on` / `run diagnosis off` in chat. While it is on and the suit is engaged, the Tsurugi keeps
scanning you for every harmful effect (blindness, poison, slowness, wither, hunger, nausea, weakness, mining fatigue, levitation,
darkness, unluck, plus harmful modded effects) and removes them the moment they land, reporting in chat what it cleared. Turning
it on also does one detailed sweep. Free: no hunger cost. Neutral effects such as Bad Omen are left alone. `run diagnosis` on its
own shows whether it is on. The setting is remembered.

**Night vision**: say `run nightvision on` / `run nightvision off`. While it is on and the suit is engaged you have night vision
(no particles, no icon, no flicker). Free: no hunger cost. Night vision from a potion is never removed by it. The setting is remembered.

**Names and player boxes**: every ESP box shows the entity's name on top, drawn over blocks. While you carry the briefcase, every other player on screen also gets a continuous blue box (plus the usual flag colour inside it if they are doing something).

**Locate**: type `locate X Y` in chat while suited (no slash). `X` is `feature`, `jigsaw`, `template` or `structure` (as in `/place`), or `poi` (as in `/locate poi`), `Y` is an id of that kind, vanilla or modded, e.g. `locate structure minecraft:stronghold`. Free: no hunger cost. Click the coordinates in the reply to copy them.
- `structure`: the real nearest one (same search as `/locate structure`, 100 chunks).
- `jigsaw`: nearest structure that uses that template pool, directly or through its jigsaw connections.
- `template`: nearest structure that can contain that template (via the pools it is in, or the structure named by its folder).
- `poi`: nearest point of interest of that type (villager workstations, beds, bells, nether portals...), same as `/locate poi`, within 256 blocks. Modded POI types work too.
- `feature`: nearest biome that can generate it (features have no stored positions). Accepts configured or placed feature ids.
- The pool/template index is built the first time a jigsaw or template lookup runs, so that first one can pause briefly on big modpacks.

**Chat autocomplete**: after typing `locate ` a box above the chat bar lists the kinds, and after the kind it lists matching ids (modded ones too). `Tab` completes the highlighted entry, `Up`/`Down` move the highlight. Only active while you carry the briefcase.

**Power**: runs on your hunger bar.
- Wearing the suit: 0.002 exhaustion per tick, which is about 0.6 hunger per minute.
- Gliding: 0.15 exhaustion per second.
- Slash: free (no hunger cost, including the blocks it cuts).
- Storage, diagnosis, night vision, fire immunity and locate: free.
- Arm cannons: 0.15 exhaustion per shot.
- Thruster: 0.02 exhaustion per tick (about 6 hunger per minute of continuous boosting).
- Below 5 hunger points, the thruster, slash and flight shut down. This protects you from starving.
  Armor stays on, and the blade behaves as a normal heavy sword.
- Creative mode is free.

Balance constants are at the top of `TsurugiSuit` and `SlashHandler`.

## Known limitations

- Cannon tracers and booster exhaust ignore the Particles video setting (they show on Minimal). Exhaust within 3.5 blocks of the camera is culled so it never fills the screen.
- Textures are generated placeholders: pixel-art icons and a procedural armor skin.
- Gliding shows no wings: the suit's glide is its own, so the vanilla elytra model is not drawn.
- The Tsurugi armour is drawn slightly larger over real armour so the two don't overlap; the textures are still placeholders.
- Slash direction comes from client mouse movement and is trusted by the server.
- Config uses constants, not config files.

## Extra reworks
- **Tsurugi armour slots**: the storage screen now has four armour slots (helm, frame, greaves, sabatons) to the left of the storage panel. They are display only. "Back to Inventory" sits beside the panel.
- **Glide**: the jump that leaves the ground no longer counts as the second press, so a single tap of jump no longer starts a glide. Press jump again while airborne to glide.
- **Bullets ignite**: arm cannon hits set the target on fire for 5 seconds (not fire-immune mobs).
- **No armour cap**: the armour (30) and toughness (20) attribute maximums are lifted, and vanilla's 80% damage-reduction clamp is removed, so armour above 20 keeps reducing damage. Reduction still can't pass 100% (damage never goes negative). This affects every living entity.

## Flight rework
- **Boosters**: diving is no longer capped at a constant rate. Thrust no longer limits downward speed, so gravity keeps accelerating you (terminal speed 4 blocks/tick). Glide boosting keeps your current speed when you look downwards.
- **Blade damage**: normal swing 20, swing while flying 30, downward strike while flying 50.
- **Flight camera**: while flying (boosting airborne, or gliding) mouse up/down turns the camera through a full 360 (loops), the scroll wheel rolls it, and the roll eases back to level when you stop scrolling. Your body leans and rolls with it (own view). Leaving flight restores the normal camera at once.

## Fixes
- Flight camera: looping past straight up/down no longer stalls at the vanilla pitch clamp.
- Bullets now ignite the target before the hit lands, so animals killed by a bullet drop cooked food (modded animals too, via a smelting fallback).

## Flight orientation fixes
- Other players now see your loops, lean and roll while you fly.
- Boosting into the floor no longer launches you upwards, and flight mode stays on while the boost key is held, so touching the floor or ceiling doesn't snap the camera or body. The same applies to ceilings: flight mode stays on and nothing snaps.
- Any blade strike while flying and looking downwards is a 50-damage dive strike.
