# Dropz: Redropped 1.4.0-alpha

Dropz: Redropped continues Lazurite's Dropz for Minecraft 1.21.1 on NeoForge. Dropped stacks use Rayon rigid bodies and react to terrain and water.

## Install

Use Java 21 and NeoForge 21.1.268 or a later 21.1.x build. Install the single `Dropz-Redropped-1.4.0-alpha+mc1.21.1.jar` in each client and server mods folder. It bundles Rayon 1.11.0 and its native Bullet dependencies through NeoForge Jar-in-Jar. Clients connecting to servers without Dropz use vanilla drop controls.

## Controls and settings

Use the configured Minecraft **Drop**, **Sneak**, and **Use Item** controls. Normal drops are immediate and repeat while held. The vanilla entire-stack modifier also works with a charged throw. Hold Drop while sneaking, then release to throw at one of five strengths. Level 4 matches the previous immediate sneak throw and level 5 reaches 125%. If the host disables charging, sneaking performs a level 4 throw immediately.

Open **Dropz Settings** from the pause menu or the NeoForge Mods screen. The menu has Throwing, Pickup, and Physics tabs. Personal settings can be changed on a compatible server. Gameplay settings in the menu are editable from the main menu or the singleplayer host.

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
| Host | Special Item Physics | On |

Pickup modes include Automatic (Vanilla), Sneak to Pick Up, Use to Pick Up, Sneak or Use to Pick Up, Sneak and Use to Pick Up, and Disabled. Sneak and Use requires both controls while aiming at a drop. Disabled prevents direct player pickup. Hoppers and mobs can still collect drops. The server checks reach, solid blocks, ownership, pickup delay, and inventory capacity. Existing preferences carry over.

Dedicated hosts can edit `config/dropz.json` before startup. Gameplay fields are `normalDropStrength`, `enableSneakingThrows`, `enableChargedThrowing`, `chargeTickInterval`, `allowPersonalPickupModes`, `doItemCombination`, `doBuoyancy`, `enableEntityInteractions`, `enableProjectileInteractions`, and `specialItemPhysics`. The original combination and buoyancy keys are preserved. An old `yeetMultiplier` of zero migrates to disabled sneak throws. Positive legacy multipliers are retained in the file for reference, and the five fixed throw levels use the original default strength. Personal settings live in `config/dropz-client.json`.

## Entity and projectile interactions

Players, mobs, boats and minecarts impart momentum based on their measured speed and contact angle. Drops gain traction on moving tops and can slide off when the support turns, accelerates, or disappears. Entity colliders approximate the vanilla bounding box. Arrows, spectral arrows, tridents, snowballs, eggs and compatible thrown entities transfer momentum based on their speed and effective mass. Wind charges move items through their explosions. [Entity geometry design notes](docs/entity-collision-design.md)

Placing a block over drops clears the overlap and gives the drops outward momentum. Moving pistons lift or push drops, and pistons moving slime blocks can launch them. Drops can carry downward momentum into deep water or lava before buoyancy brings them back to the surface. Fire-resistant drops rise gradually in lava. Upward bubble columns lift and can eject drops from the surface, while downward columns drag them toward the bottom. Their currents act during vertical entry, including when only part of a drop enters the column.

## Surface and item materials

Normal and packed ice have equal terrain friction. Blue ice has lower friction. Placed slime cushions low-speed contacts and allows harder impacts to bounce. Moving slime blocks transfer piston momentum separately.

With **Special Item Physics** enabled, dropped ice and packed ice have low friction, and dropped blue ice has even lower friction. Slime blocks and slimeballs have high and moderate impact restitution. Phantom membranes, elytra, and feathers have extra downward air resistance, with the strongest effect on feathers. The server applies changes to current and newly spawned drops. The setting leaves terrain and piston materials unchanged.

Datapacks can extend the profiles through Dropz item tags. The tags are `dropz:slippery`, `dropz:extra_slippery`, `dropz:elastic`, `dropz:bouncy`, `dropz:slow_falling`, and `dropz:featherweight`.

## Automation and block contacts

The drop remains the original Minecraft item entity, with its world position, collision bounds, motion, and stack visible to other mods. Dropz forwards block contacts and applies external movement requests through Rayon. Hoppers and other automated collection use Minecraft's normal inventory and removal lifecycle. Burnt and Create are optional.

## Creative inventory drops

Both Creative inventory drop paths use vanilla's rate-limited Creative slot packet. The server accepts up to ten requests from an empty throttle in one tick and recovers one request's quota per second. The client can show a drop animation, or update a Creative inventory slot, even when the server rejects the world drop. Ordinary hotbar drops with the screen closed use a separate packet.

The server sends the settled position and rotation of a drop to compatible clients. This keeps equipment in view when the client is temporarily missing the support the server simulated. Use the same version on both ends for this behavior, synchronized charge feedback, and host interaction settings.

## Build and test locally

Build the NeoForge branch of the [Rayon repository](https://github.com/Gunseeker/Rayon) first. Dropz resolves `rayon-1.11.0+1.21.1.jar` from `../Rayon/build/libs`. Use `-PrayonArtifacts=/path/to/build/libs` to select a different checkout. Run the wrapper with a Java 21 JDK.

```sh
./gradlew clean build
./gradlew runGameTestServer
./gradlew runCreativeControl
./gradlew runClientSmoke
```

The installable JAR is `build/libs/Dropz-Redropped-1.4.0-alpha+mc1.21.1.jar`. The GameTest server covers item lifecycle, water and lava, high-speed terrain contact, placement, charging, pickup, entity interactions, projectiles, and the terrain and dropped-item materials. The graphical smoke tests use the packaged JAR, including normal vertical and sticky horizontal piston rendering with the client capped at 30 FPS. The Creative control run uses the same Minecraft and NeoForge versions without Dropz or Rayon.

For optional integration tests, pass `-PcompatibilityMods=/path/to/test-mod-jars` to the wrapper. This copies the supplied JARs into separate test run directories. The fixtures exercise replacement fire with Burnt 1.10.5.4, belt insertion, partial collection, ejection, and fan movement with Create 6.0.10, and vacuum collection with Ender IO 8.2.14-beta. Include their dependencies in the directory.

For the dedicated smoke test, start `./gradlew runDedicatedSmokeServer`, wait until it is ready, then run `./gradlew runDedicatedSmokeClient`. The development server listens on `127.0.0.1:25594` and shuts down after the test client disconnects. On Windows use `gradlew.bat`.

Rayon stores uploaded server collider geometry by base item type. Component-driven items can use different visual pivots on the client and share a collider on the server. The server uses a fallback shape until model data arrives.

Dropz and Rayon retain their original MIT notices. The bundled Rayon JAR includes the Libbulletjme and Bullet notices.
