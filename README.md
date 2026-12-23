# Dropz: Redropped

Dropz: Redropped gives dropped items physical mass and lets them bounce, slide, float, tumble, and react to the world. It continues Lazurite's Dropz for Minecraft 1.21.1 on NeoForge.

## Install

Use **Java 21** and **NeoForge 21.1.268 or later in the 21.1.x series**. Put the single `Dropz-Redropped-1.7.0-alpha+mc1.21.1.jar` in the client and server `mods` folders. It includes Rayon and Bullet. Use the same build on both ends of a Dropz multiplayer session. A Dropz client on a vanilla server uses vanilla drop controls. [GitHub Releases](https://github.com/Gunseeker/Dropz-Redropped/releases)

## Play

- Tap **Drop** for an ordinary drop, or hold it to repeat. Hold **Sneak** and **Drop**, then release **Drop** to throw at one of five strengths. The charge indicator and rising sounds are optional. The vanilla entire-stack modifier also works.
- Aim at an item and press **Attack** to punch it. Hard impacts from charged throws or dispensers can knock mobs back without damaging them.
- **Use** a lead on an item to attach it. Use an empty hand on a fence to tie a held lead to a knot. Sneak and use an empty hand on your leashed item, or on an item tied to a knot, to detach it. Tethered items resist pickup, merging, and natural despawn.
- Fishing rods can hook and reel in physical drops. Dispensers launch ordinary stacks along their facing. Droppers eject gently, and specialized dispenser actions still work.
- Arrows can embed in an item and be recovered. Potions can apply Glowing, Invisibility, Slow Falling, Levitation, and Fire Resistance. Physical impacts can trigger targets, wooden buttons, and bells.

## Settings

Open **Dropz Settings** in the pause menu or the NeoForge Mods screen. Changes to gameplay rules are controlled by the host. Dedicated servers read `config/dropz.json`, and personal preferences are stored in `config/dropz-client.json`.

| Setting | Default |
| --- | --- |
| Normal Drop Strength | 1.0 |
| Sneaking Throws and Charged Throwing | On |
| Charge Tick Interval | 5 ticks |
| Show Charge Indicator and Play Charge Sounds | On |
| Pickup Mode | Automatic |
| Allow Personal Pickup Modes | On |
| Combine Items and Item Buoyancy | On |
| Entity Interactions and Projectile Interactions | On |
| Projectile Interception and Redstone Interactions | On |
| Special Item Physics and Item Status Effects | On |
| Variable Item Mass | On |
| Mass-Based Water Buoyancy and Mass-Based Lava Buoyancy | On |
| Slow Motion Speed | 50%, adjustable from 25% to 100% |
| Thrown Item Knockback, Item Punching, Item Leashing, and Dispenser Launching | On |
| Dispenser Launch Strength | 1.20 blocks/tick, adjustable from 0.20 to 2.50 |

Pickup modes are **Automatic**, **Sneak**, **Use**, **Sneak or Use**, **Sneak and Use**, and **Disabled**. Use pickup requires aiming at the drop. Host settings can force Automatic. Disabling personal pickup leaves ordinary automation available.

## Item properties

| Mass class | Tag | Multiplier | Examples |
| --- | --- | ---: | --- |
| Very Light | `dropz:very_light` | 0.25× | Feather, paper, maps, dried kelp |
| Light | `dropz:light` | 0.50× | Small flowers, wood, leather armor, wool |
| Normal | Untagged | 1.00× | Stone, shields, glass, most machinery |
| Heavy | `dropz:heavy` | 2.00× | Iron and diamond blocks, obsidian, mace |
| Very Heavy | `dropz:very_heavy` | 4.00× | Gold and netherite blocks, anvils, bedrock |

The heaviest matching tag wins, and the class applies to the entire stack. Very Light through Normal float in still water. Heavy can also float in lava if the item survives it. Very Heavy sinks in both. Upward bubble columns lift through Heavy. Downward columns affect all five classes.

| Property tag | Effect |
| --- | --- |
| `dropz:slippery` | Reduced friction, as on dropped ice |
| `dropz:bouncy` | Stronger rebounds, as on slime and magma cream |
| `dropz:sticky` | Higher grip and impact absorption, as on honey and cobwebs |
| `dropz:fluttering` | Mass-sensitive aerial wobble, as on paper, dried kelp, discs, or shields |
| `dropz:slow_motion` | Local slow motion, as on eyes of ender, wind charges, and phantom membranes |

Properties can be combined with any mass. Sticky takes precedence for grip and bounce. See [the built-in tag files](src/main/resources/data/dropz/tags/item) for exact assignments. In a datapack, create `data/dropz/tags/item/fluttering.json` to add an item.

```json
{
  "replace": false,
  "values": ["example:foil"]
}
```

KubeJS can assign the same tags on the server.

```js
ServerEvents.tags('item', event => {
  event.add('dropz:very_light', 'example:foil')
  event.add('dropz:fluttering', 'example:foil')
})
```

Slow-motion items share collisions with the rest of the world, so moving supports and mixed-speed contacts can change their trajectories. Mob colliders approximate the vanilla bounding box. Server collision geometry is shared by base item type, so a component-driven visual can differ from its collider. Mods that bypass normal item pickup checks can interact differently with tethered drops.

## Build

Clone [Rayon](https://github.com/Gunseeker/Rayon/tree/neoforge-1.21.1) and [Dropz: Redropped](https://github.com/Gunseeker/Dropz-Redropped/tree/neoforge-1.21.1) into sibling directories named `Rayon` and `Dropz-Redropped`. Set `JAVA_HOME` to a Java 21 JDK. Dropz resolves `rayon-1.14.0+1.21.1.jar` from Rayon's `build/libs` and checks that it was built from the sibling source. The Rayon source checkpoint for this release is `96a68b5e0cb60a525a873111086401e8403ed897`. Use `-PrayonArtifacts=/path/to/rayon/build/libs` to select a matching prebuilt artifact explicitly.

```sh
cd Rayon
./gradlew clean build
cd ../Dropz-Redropped
./gradlew clean build
```

```powershell
Set-Location Rayon
.\gradlew.bat clean build
Set-Location ..\Dropz-Redropped
.\gradlew.bat clean build
```

The installable JAR is in `build/libs`. The packaged fixtures run with `runGameTestServer` and `runClientSmoke`. For the local multiplayer check, start `runDedicatedSmokeServer`, wait for it to listen on loopback, then run `runDedicatedSmokeClient`.

## Credits

Original Dropz and Rayon by the Lazurite team. NeoForge continuation by Gunseeker. Dropz is MIT-licensed under [LICENSE](LICENSE). The bundled Rayon includes the Libbulletjme and Bullet notices.
