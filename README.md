# Dropz: Redropped 1.3.1-alpha

Dropz: Redropped continues Lazurite's Dropz for Minecraft 1.21.1 on NeoForge. Dropped stacks use Rayon rigid bodies and react to terrain and water.

## Install

Use Java 21 and NeoForge 21.1.268 or a later 21.1.x build. Install the single `Dropz-Redropped-1.3.1-alpha+mc1.21.1.jar` in each client and server mods folder. It bundles Rayon 1.10.1 and its native Bullet dependencies through NeoForge Jar-in-Jar. Clients connecting to servers without Dropz use vanilla drop controls.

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

Pickup modes include Automatic (Vanilla), Sneak to Pick Up, Use to Pick Up, Sneak or Use to Pick Up, Sneak and Use to Pick Up, and Disabled. Sneak and Use requires both controls while aiming at a drop. Disabled prevents direct player pickup. Hoppers and mobs can still collect drops. The server checks reach, solid blocks, ownership, pickup delay, and inventory capacity. Existing preferences carry over.

Dedicated hosts can edit `config/dropz.json` before startup. Gameplay fields are `normalDropStrength`, `enableSneakingThrows`, `enableChargedThrowing`, `chargeTickInterval`, `allowPersonalPickupModes`, `doItemCombination`, `doBuoyancy`, `enableEntityInteractions`, and `enableProjectileInteractions`. The original combination and buoyancy keys are preserved. An old `yeetMultiplier` of zero migrates to disabled sneak throws. Positive legacy multipliers are retained in the file for reference, and the five fixed throw levels use the original default strength. Personal settings live in `config/dropz-client.json`.

## Entity and projectile interactions

Players, mobs, boats and minecarts impart momentum based on their measured speed and contact angle. Drops gain traction on moving tops and can slide off when the support turns, accelerates, or disappears. Entity colliders approximate the vanilla bounding box. Arrows, spectral arrows, tridents, snowballs, eggs and compatible thrown entities transfer momentum based on their speed and effective mass. Wind charges move items through their explosions. [Entity geometry design notes](docs/entity-collision-design.md)

Placing a block over drops clears the overlap and gives the drops outward momentum. Moving pistons lift or push drops, and pistons moving slime blocks can launch them. Drops can carry downward momentum into deep water or lava before buoyancy brings them back to the surface. Fire-resistant drops rise gradually in lava. Upward bubble columns lift and can eject drops from the surface, while downward columns drag them toward the bottom. Their currents act during vertical entry, including when only part of a drop enters the column.

## Creative inventory drops

Both Creative inventory drop paths use vanilla's rate-limited Creative slot packet. The server accepts up to ten requests from an empty throttle in one tick and recovers one request's quota per second. The client can show a drop animation, or update a Creative inventory slot, even when the server rejects the world drop. Ordinary hotbar drops with the screen closed use a separate packet.

The server sends the settled position and rotation of a drop to compatible clients. This keeps equipment in view when the client is temporarily missing the support the server simulated. Use the same version on both ends for this behavior, synchronized charge feedback, and host interaction settings.

## Build and test locally

Build the NeoForge branch of the [Rayon repository](https://github.com/Gunseeker/Rayon) first. Dropz resolves `rayon-1.10.1+1.21.1.jar` from `../Rayon/build/libs`. Use `-PrayonArtifacts=/path/to/build/libs` to select a different checkout. Run the wrapper with a Java 21 JDK.

```sh
./gradlew clean build
./gradlew runGameTestServer
./gradlew runCreativeControl
./gradlew runClientSmoke
```

The installable JAR is `build/libs/Dropz-Redropped-1.3.1-alpha+mc1.21.1.jar`. The GameTest server covers item lifecycle, stacking, chunk reload, water and lava, high-speed terrain contact, placement recovery, charge velocities, pickup, entity proxies, and projectiles. The graphical integrated test uses the packaged JAR to check rendered item geometry, charging feedback, settings, Creative UI drops, and sleeping equipment with client-side support missing. The Creative control run uses the same Minecraft and NeoForge versions without Dropz or Rayon.

For the dedicated smoke test, start `./gradlew runDedicatedSmokeServer`, wait until it is ready, then run `./gradlew runDedicatedSmokeClient`. The development server listens on `127.0.0.1:25594` and shuts down after the test client disconnects. On Windows use `gradlew.bat`.

Rayon stores uploaded server collider geometry by base item type. Component-driven items can use different visual pivots on the client and share a collider on the server. The server uses a fallback shape until model data arrives.

Dropz and Rayon retain their original MIT notices. The bundled Rayon JAR includes the Libbulletjme and Bullet notices.
