# Dropz: Redropped 1.2.0-alpha

Dropz: Redropped continues Lazurite's Dropz for Minecraft 1.21.1 on NeoForge. Dropped stacks use Rayon rigid bodies and react to terrain and water.

## Install

Use Java 21 and NeoForge 21.1.268 or a later 21.1.x build. Install the single `Dropz-Redropped-1.2.0-alpha+mc1.21.1.jar` in each client and server mods folder. It bundles Rayon 1.9.0 and its native Bullet dependencies through NeoForge Jar-in-Jar. Clients connecting to servers without Dropz use vanilla drop controls.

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

Pickup modes include Automatic, Sneak to Pick Up, Use to Pick Up, and Sneak or Use to Pick Up. Using the configured Use Item/Place Block control aims at a drop's physical collider. The server checks reach, solid blocks, ownership, pickup delay, and inventory capacity.

Dedicated hosts can edit `config/dropz.json` before startup. Gameplay fields are `normalDropStrength`, `enableSneakingThrows`, `enableChargedThrowing`, `chargeTickInterval`, `allowPersonalPickupModes`, `doItemCombination`, `doBuoyancy`, `enableEntityInteractions`, and `enableProjectileInteractions`. The original combination and buoyancy keys are preserved. An old `yeetMultiplier` of zero migrates to disabled sneak throws. Positive legacy multipliers are retained in the file for reference, and the five fixed throw levels use the original default strength. Personal settings live in `config/dropz-client.json`.

## Entity and projectile interactions

Players, mobs, boats and minecarts can push drops. Slow-moving tops can carry supported items. Arrows, spectral arrows, tridents, snowballs, eggs and compatible thrown entities impart an impulse while keeping their normal flight and block collisions. Wind charges continue to move items through their explosions. [Entity geometry design notes](docs/entity-collision-design.md)

Use the same alpha build on both ends for synchronized charge feedback and host interaction settings.

## Build and test locally

Build the NeoForge branch of the [Rayon repository](https://github.com/Gunseeker/Rayon) first. Dropz resolves `rayon-1.9.0+1.21.1.jar` from `../Rayon/build/libs`. Use `-PrayonArtifacts=/path/to/build/libs` to select a different checkout. Run the wrapper with a Java 21 JDK.

```sh
./gradlew clean build
./gradlew runGameTestServer
./gradlew runClientSmoke
```

The installable JAR is `build/libs/Dropz-Redropped-1.2.0-alpha+mc1.21.1.jar`. The GameTest server covers item lifecycle, stacking, chunk reload, water and lava, high-speed terrain contact, placement recovery, charge velocities, pickup, entity proxies, and projectiles. The graphical integrated test uses the packaged JAR to check rendered item geometry, charging feedback, and settings.

For the dedicated smoke test, start `./gradlew runDedicatedSmokeServer`, wait until it is ready, then run `./gradlew runDedicatedSmokeClient`. The development server listens on `127.0.0.1:25594` and shuts down after the test client disconnects. On Windows use `gradlew.bat`.

Rayon stores uploaded server collider geometry by base item type. Component-driven items can use different visual pivots on the client and share a collider on the server. The server uses a fallback shape until model data arrives.

Dropz and Rayon retain their original MIT notices. The bundled Rayon JAR includes the Libbulletjme and Bullet notices.
