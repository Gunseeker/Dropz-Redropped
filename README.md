# Dropz: Redropped

Dropz: Redropped continues Lazurite's Dropz for Minecraft 1.21.1 on NeoForge. Dropped items use Rayon rigid bodies, rest on the ground, and can be thrown farther by sneaking while dropping them.

## Install

Use Java 21 and NeoForge 21.1.268 or a later 21.1.x build. Put the Dropz: Redropped JAR in the client and server mods folders. It bundles Rayon 1.8.0 and Rayon's Bullet binding through NeoForge Jar-in-Jar. Compatible clients negotiate Dropz physics on each connection. Clients connecting to servers that lack the Dropz channel use vanilla item behavior.

## Build locally

Build the NeoForge branch of the [Rayon repository](https://github.com/Gunseeker/Rayon) first. The Dropz build uses the binary `rayon-1.8.0+1.21.1.jar` from `../Rayon/build/libs`. Override the directory with `-PrayonArtifacts=/path/to/build/libs` when using a different checkout. Keep the filename created by Rayon. Run the Gradle wrapper with a Java 21 JDK.

```sh
./gradlew clean build
```

The installable JAR is `build/libs/dropz-redropped-2.3.0+1.21.1.jar`.

## Test the packaged mod

```sh
./gradlew runGameTestServer
./gradlew runClientSmoke
```

The headless GameTest server checks falling and pickup, collision merging and component equality, and regular and sneak throws. The graphical smoke test opens a disposable integrated world and checks item state, model transport, tracking, and cleanup. Both launch the built Dropz JAR from a dedicated mods folder with a development-only test fixture.

For a separate dedicated-server and client test, start `./gradlew runDedicatedSmokeServer`, wait until it is ready, then run `./gradlew runDedicatedSmokeClient` in another terminal. This test uses an isolated, offline development server bound to `127.0.0.1:25594`. It shuts down after the test client disconnects.

Use `gradlew.bat` on Windows.

## Configuration

Dropz reads `config/dropz.json` on startup. The legacy settings keep their names and defaults.

| Key | Default |
| --- | --- |
| `yeetMultiplier` | `1.0` |
| `doItemCombination` | `true` |
| `doBuoyancy` | `true` |

Block item geometry is uploaded from compatible clients when the model is available. Rayon currently stores the server model by item type within a level, so items of that type with different component-driven models can share a collider. Servers use the default body shape while model data is unavailable.

Dropz and Rayon retain their original MIT notices. The bundled Rayon JAR includes the Libbulletjme and Bullet notices.
