# Dropz: Redropped 1.7.0-alpha

Dropz: Redropped continues Lazurite's Dropz for Minecraft 1.21.1 on NeoForge. Dropped stacks use Rayon rigid bodies and react to terrain and water.

## Install

Use Java 21 and NeoForge 21.1.268 or a later 21.1.x build. Install the single `Dropz-Redropped-1.7.0-alpha+mc1.21.1.jar` in each client and server mods folder. It bundles Rayon 1.14.0 and its native Bullet dependencies through NeoForge Jar-in-Jar. Clients connecting to servers without Dropz use vanilla drop controls.

## Controls and settings

Use the configured Minecraft **Drop**, **Sneak**, and **Use Item** controls. Normal drops are immediate and repeat while held. The vanilla entire-stack modifier also works with a charged throw. Hold Drop while sneaking, then release to throw at one of five strengths. Level 4 matches the previous immediate sneak throw and level 5 reaches 125%. If the host disables charging, sneaking performs a level 4 throw immediately.

Open **Dropz Settings** from the pause menu or the NeoForge Mods screen. The menu has Throwing, Pickup, Physics, Impacts, Motion, and Actions tabs. Personal settings can be changed on a compatible server. Gameplay settings in the menu are editable from the main menu or the singleplayer host.

| Scope | Setting | Default |
| --- | --- | --- |
| Host | Normal Drop Strength | 1.0 |
| Host | Sneaking Throws | On |
| Host | Charged Throwing | On |
| Host | Charge Tick Interval | 5 ticks (0.25 seconds) |
| Personal | Show Charge Indicator | On |
| Personal | Play Charge Sounds | On |
| Personal | Pickup Mode | Automatic (Vanilla) |
| Host | Allow Personal Pickup Modes | On |
| Host | Combine Items | On |
| Host | Item Buoyancy | On |
| Host | Enable Entity Interactions | On |
| Host | Enable Projectile Interactions | On |
| Host | Projectile Interception | On |
| Host | Redstone Interactions | On |
| Host | Special Item Physics | On |
| Host | Item Status Effects | On |
| Host | Enable Variable Item Mass | On |
| Host | Mass-Based Water Buoyancy | On |
| Host | Mass-Based Lava Buoyancy | On |
| Host | Slow Motion Speed | 50% |
| Host | Enable Thrown Item Knockback | On |
| Host | Enable Item Punching | On |
| Host | Enable Item Leashing | On |
| Host | Enable Dispenser Launching | On |
| Host | Dispenser Launch Strength | 1.20 blocks/tick |

Pickup modes include Automatic (Vanilla), Sneak to Pick Up, Use to Pick Up, Sneak or Use to Pick Up, Sneak and Use to Pick Up, and Disabled. Sneak and Use requires both controls while aiming at a drop. Disabled prevents direct player pickup. Hoppers and mobs can still collect drops. The server checks reach, solid blocks, ownership, pickup delay, and inventory capacity. Existing preferences carry over.

Dedicated hosts can edit `config/dropz.json` before startup. Gameplay fields are `normalDropStrength`, `enableSneakingThrows`, `enableChargedThrowing`, `chargeTickInterval`, `allowPersonalPickupModes`, `doItemCombination`, `doBuoyancy`, `enableEntityInteractions`, `enableProjectileInteractions`, `specialItemPhysics`, `itemStatusEffects`, `projectileInterception`, and `redstoneInteractions`. The original combination and buoyancy keys are preserved. An old `yeetMultiplier` of zero migrates to disabled sneak throws. Positive legacy multipliers are retained in the file for reference, and the five fixed throw levels use the original default strength. The new host keys are `variableItemMass`, `massBasedWaterBuoyancy`, `massBasedLavaBuoyancy`, `slowMotionSpeed`, `thrownItemKnockback`, `itemPunching`, `itemLeashing`, `dispenserLaunching`, and `dispenserLaunchStrength`. Slow motion accepts 0.25–1.0. Dispenser launch speed accepts 0.2–2.5 blocks per tick. Personal settings live in `config/dropz-client.json`.

## Physical item controls

Aim at a drop and press **Attack** to punch it. Attack cooldown scales the impulse. Charged throws and dispenser launches can knock entities back on a hard impact without dealing damage. The server checks reach and intervening terrain.

Use a lead on a drop to attach it. Use an empty hand on a fence to tie a held lead to a vanilla knot. Sneak and use an empty hand on your tethered drop or on a drop tied to a knot to detach it. While tethered, drops stay out of player pickup, hopper pickup, merging and natural despawn. Mods that bypass vanilla collection checks may handle tethered drops differently. Fishing uses the vanilla hook and durability rules and pulls lighter drops more readily.

Dispensers launch ordinary items along their facing. Droppers keep their usual ejection. Specialized dispenser actions continue to use their original behavior.

## Entity and projectile interactions

Players, mobs, boats and minecarts impart momentum based on their measured speed and contact angle. Drops gain traction on moving tops and can slide off when the support turns, accelerates, or disappears. Entity colliders approximate the vanilla bounding box. Arrows, spectral arrows, tridents, snowballs, eggs and compatible thrown entities transfer momentum based on their speed and effective mass. Full arrows and spectral arrows transfer about 50% more momentum than in 1.4.0-alpha. A representative thrown trident transfers more momentum than a full bow shot. Fired wind charges move items through their explosions. [Entity geometry design notes](docs/entity-collision-design.md)

**Projectile Interception** resolves the nearest physical hit before damage, using the drop's rotated bounds and the vanilla terrain and entity hit limits. Standard arrows, tipped arrows and spectral arrows stop and embed. Snowballs and eggs break on the drop, with vanilla egg hatching. Splash and lingering potions and experience bottles use their native impact behavior. Fishing bobbers hook physical drops. Shulker bullets break and apply their normal Levitation duration when **Item Status Effects** is enabled. Tridents keep their normal flight, pickup and Loyalty behavior. Wind charges continue to use their explosions. Unrecognized projectiles keep their native flight and can still use the existing momentum and supported potion-effect paths.

Switching off interception leaves momentum and supported status effects under their original options. It also leaves existing attachments available for normal recovery.

A drop can carry up to eight attached arrows. The attachments rotate with the stack, synchronize to clients tracking the item and persist with the item. Partial pickup leaves the attachments on the remaining stack. Fully collected items give recoverable arrows to a player when there is room and release the remainder beside the item. Full automated collection releases recoverable arrows beside the item. Merging transfers attachments only when the donor fully merges and the result fits within the attachment limit. Recoverable overflow drops as a loose arrow. Destruction, despawn, Creative and Infinity do not grant arrow recovery.

Placing a block over drops clears the overlap and gives the drops outward momentum. Moving pistons lift or push drops, and pistons moving slime blocks can launch them. Drops can carry downward momentum into deep water or lava before buoyancy brings them back to the surface. Liquid buoyancy and bubble column response depend on the drop’s mass category. Their currents act during vertical entry, including when only part of a drop enters the column.

## Surface and item materials

Normal and packed ice have equal terrain friction. Blue ice has lower friction. Placed slime cushions low-speed contacts and allows harder impacts to bounce. Placed honey has high contact friction and absorbs bounce energy, including impacts from elastic drops. Moving slime blocks transfer piston momentum separately.

## Mass, air, and liquids

| Mass tag | Multiplier | Default assignments |
| --- | --- | --- |
| `dropz:very_light` | 0.25× | Feather, paper, maps, banner patterns, name tag, pink petals, dried kelp |
| `dropz:light` | 0.50× | Small flowers, grasses, ferns, saplings, kelp, lily pads, dry sponges, cobwebs, sculk and veins, wood and wooden construction, leather armor, wooden equipment, bows, rods, leads, arrows, common food and dyes, wool and carpets, banners, paintings, frames, discs, candles, and small redstone components |
| Untagged | 1.00× | Stone, sand, glass, common minerals and ores, copper, stone and metal tools below netherite, chainmail, shields, wet sponges, machinery, and unknown modded items |
| `dropz:heavy` | 2.00× | Iron, diamond and emerald blocks, both obsidians, reinforced deepslate, iron/gold/diamond/netherite armor, netherite tools, mace, heavy core |
| `dropz:very_heavy` | 4.00× | Gold blocks, netherite blocks, bedrock, and all three anvils |

The heaviest matching tag wins. The category applies to the whole stack. The [built-in tag files](src/main/resources/data/dropz/tags/item) list the exact assignments. The built-in tags optionally recognize the vanilla identifiers for wildflowers, leaf litter, cactus flowers and dry grasses. Copper equipment uses the Normal fallback. [Java Edition 1.21.5 content](https://www.minecraft.net/en-us/article/minecraft-java-edition-1-21-5) · [Vanilla Backport for NeoForge 1.21.1](https://www.curseforge.com/minecraft/mc-mods/vanillabackport/files/9243543)

Lighter items slow faster in air and respond more quickly to currents and impulses. Very Light, Light and Normal drops float in water and lava. Heavy drops sink in still water and can rise in lava or an upward bubble column. Very Heavy drops sink in both liquids and receive no upward bubble propulsion. Downward columns affect every category. Lava survival uses the item's existing fire immunity and temporary Fire Resistance. Each liquid has its own mass-based buoyancy switch.

**Special Item Physics** controls the independent tags below. A tagged item can combine these properties with any mass class. Sticky takes precedence for friction and bounce. Host settings, changes to the item type and tag reloads update live bodies.

| Canonical property | Default items and effects |
| --- | --- |
| `dropz:slippery` | Ice, packed ice and blue ice share reduced friction |
| `dropz:bouncy` | Slime blocks, slimeballs and magma cream share high impact restitution |
| `dropz:sticky` | Honey blocks and cobwebs absorb impacts and resist rolling and spinning |
| `dropz:fluttering` | Very Light paper, maps, banner patterns, feathers, name tags, pink petals and dried kelp, plus kelp, lily pads, spore blossoms, paintings, frames, music discs, wool carpets, shields and elytra |
| `dropz:slow_motion` | Eyes of Ender, wind charges and phantom membranes use a localized trajectory clock |

At 50% slow motion the isolated launch starts at half speed and experiences one quarter of ordinary gravitational acceleration. Air and liquid forces use the same local clock approximation. Mixed-speed contacts, externally moving supports and piston geometry still share Bullet's world solver. Age, effects and the Minecraft clock advance normally.

Legacy tags still work. Their members receive the corresponding canonical properties, while the new built-in defaults come from the canonical tags.

| Deprecated tag | Equivalent properties |
| --- | --- |
| `dropz:extra_slippery` | Slippery |
| `dropz:elastic` | Bouncy |
| `dropz:adhesive` | Sticky |
| `dropz:slow_falling`, `dropz:light_membranes` | Legacy downward air resistance |
| `dropz:paper_like`, `dropz:fluttering_tags`, `dropz:gliding`, `dropz:featherweight` | Slow Falling and Fluttering |

In a datapack, create `data/dropz/tags/item/slippery.json` and `data/dropz/tags/item/fluttering.json` with the same contents to give a modded item both properties. Use a mass tag for ordinary aerodynamic behavior or `slow_motion.json` for a localized trajectory clock.

```json
{
  "replace": false,
  "values": ["example:foil"]
}
```

An optional KubeJS server script can assign the same tags.

```js
ServerEvents.tags('item', event => {
  event.add('dropz:slippery', 'example:foil')
  event.add('dropz:fluttering', 'example:foil')
})
```

## Item status effects

**Item Status Effects** independently enables Glowing, Invisibility, Slow Falling, Levitation, and Fire Resistance on dropped entities. Splash and lingering potions read their base and custom contents. Tipped arrows, spectral arrows, and shulker projectiles can apply supported effects on physical contact. Standard potion-bearing projectile implementations can use the same path. Other effects are ignored, and the projectile momentum setting is independent.

Glowing uses vanilla outlines. Invisible drops stay physical and collectible, and can display an outline or particles when applicable. Slow Falling uses the stronger bounded resistance of the intrinsic profile and the temporary effect. Levitation raises items toward a capped speed, with Slow Falling still resisting downward motion. Temporary Fire Resistance grants fire and lava immunity while keeping the stack's own components intact.

Finite effects expire against the world's game clock, including while their chunk is unloaded and the server runs. The clock pauses when the world is closed. Infinite command durations stay infinite. A stronger application replaces a weaker one, and equal strength refreshes the effect when its duration is at least as long. Stacks with matching active effects, amplifier and visibility settings can merge if their expiry times are within one second. The merged state uses the earlier expiry. Temporary effects leave with the entity on collection, and partial collection retains them on the remainder. Disabling the setting clears Dropz effects and invalidates saved ones, while preserving independent entity flags and intrinsic materials.

## Automation and block contacts

With **Redstone Interactions** on, a hard physical hit can pulse a target block, press a wooden button, or ring a properly mounted bell. Targets grade the contact point and use vanilla's eight-tick pulse. Wooden buttons use their vanilla duration and emit the vanilla button activation event. Bell direction and hit height respect vanilla constraints. Wooden and weighted pressure plates and tripwire still see ordinary item entities. Impact activation leaves the item available and does not use its held-item action. Wooden buttons and bells send their vanilla game events, which sculk sensors can detect. Target output changes do not emit a separate impact vibration.

The drop remains the original Minecraft item entity, with its world position, collision bounds, motion, and stack visible to other mods. Dropz forwards block contacts and applies external movement requests through Rayon. Hoppers and other automated collection use Minecraft's normal inventory and removal lifecycle. Burnt and Create are optional.

## Creative inventory drops

Both Creative inventory drop paths use vanilla's rate-limited Creative slot packet. The server accepts up to ten requests from an empty throttle in one tick and recovers one request's quota per second. The client can show a drop animation, or update a Creative inventory slot, even when the server rejects the world drop. Ordinary hotbar drops with the screen closed use a separate packet.

The server sends the settled position and rotation of a drop to compatible clients. This keeps equipment in view when the client is temporarily missing the support the server simulated. Use the same version on both ends for this behavior, synchronized charge feedback, and host interaction settings.

## Build and test locally

Build the NeoForge branch of the [Rayon repository](https://github.com/Gunseeker/Rayon) first. Dropz resolves `rayon-1.14.0+1.21.1.jar` from `../Rayon/build/libs`. Use `-PrayonArtifacts=/path/to/build/libs` to select a different checkout. Run the wrapper with a Java 21 JDK.

```sh
./gradlew build
./gradlew runGameTestServer
./gradlew runCreativeControl
./gradlew runClientSmoke
```

The installable JAR is `build/libs/Dropz-Redropped-1.7.0-alpha+mc1.21.1.jar`. The GameTest server covers item lifecycle, water and lava, high-speed terrain contact, placement, charging, pickup, entity interactions, projectiles, and the terrain and dropped-item materials. The graphical smoke tests use the packaged JAR, including normal vertical and sticky horizontal piston rendering with the client capped at 30 FPS. The Creative control run uses the same Minecraft and NeoForge versions without Dropz or Rayon. Use `runPerformanceServer` for controlled 100, 500, and 1,000-item runs. Supply `-PbaselinePackage=build/libs/Dropz-Redropped-1.6.0-alpha+mc1.21.1.jar` to run the comparison against a retained 1.6.0-alpha package in a separate test directory. The server reports active and sleeping counts, server and physics-worker allocation, tick timings, and effect cleanup. Pass `-PparticleBenchmark` to `runClientSmoke` for a graphical frame and particle comparison on the same pile before and during visible effects.

For optional integration tests, pass `-PcompatibilityMods=run/compatibility-mods` to the wrapper. This copies the supplied JARs into separate test run directories. The fixtures exercise replacement fire with Burnt 1.10.5.4, belt insertion, partial collection, ejection, and fan movement with Create 6.0.10, and vacuum collection with Ender IO 8.2.14-beta. Include their dependencies in the directory.

For the dedicated smoke test, start `./gradlew runDedicatedSmokeServer`, wait until it is ready, then run `./gradlew runDedicatedSmokeClient`. The development server listens on `127.0.0.1:25594` and shuts down after the test client disconnects. On Windows use `gradlew.bat`.

## Manual playtest

- Drop a poppy, feather, music disc, shield, wind charge and gold block from one height. Compare descent and sway. Reload a datapack that gives a drop both a material tag and a different mass tag, then check the already spawned drop.
- Launch otherwise identical normal and slow-motion drops from a slime piston. Compare peak, flight time and range at 50% and 100%. Repeat with a moving support and a mixed-speed collision.
- Drop all five masses into water and lava. Use fire-resistant probes in lava, compare Heavy and Very Heavy in both bubble directions, then toggle each liquid's mass-based buoyancy setting.
- Rebind Attack and punch a resting stack, an airborne stack and a submerged stack. Try from beyond reach and through a wall. Throw at a mob and check that the mob moves with its health intact.
- Attach leads in Survival and Creative. Check all pickup modes, a hopper, a stack-merging attempt and a full inventory. Transfer to a fence, then repeat after saving and reopening the world. Break the fence or exceed the tether range and count the recovered leads. Repeat with another player observing.
- Hook a light and a heavy drop with a fishing rod, then reel them through water and around an obstruction. Try hooking a tethered drop and check the tether and inventory afterward.
- Compare a dispenser with a dropper at several launch settings. Put a target block in the launch path and try a specialized arrow or potion behavior.
- Fire ordinary, tipped and spectral arrows, an egg, a snowball, splash and lingering potions, an experience bottle and a shulker bullet at drops. Check single impacts and arrow recovery, then repeat with a mob and a wall in the projectile path. Compare with trident and wind-charge behavior.

Rayon stores uploaded server collider geometry by base item type. Component-driven items can use different visual pivots on the client and share a collider on the server. The server uses a fallback shape until model data arrives.

Dropz and Rayon retain their original MIT notices. The bundled Rayon JAR includes the Libbulletjme and Bullet notices.
