package dev.lazurite.dropz.gametest;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.util.ItemStorage;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.Rayon;
import dev.lazurite.rayon.impl.bullet.collision.space.MinecraftSpace;
import dev.lazurite.rayon.impl.model.ClientModelCapture;
import dev.lazurite.rayon.impl.model.ModelPatterns;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

final class DropzClientSmoke {
    private final long started = System.nanoTime();
    private volatile List<Fixture> fixtures = List.of();
    private volatile Map<Integer, Vector3f> serverPositions = Map.of();
    private final Set<Integer> verified = new HashSet<>();
    private final ChargeClientSmoke charge = new ChargeClientSmoke();
    private final ConfigScreenClientSmoke config = new ConfigScreenClientSmoke();
    private final CreativeDropClientSmoke creative = new CreativeDropClientSmoke();
    private final RestingDropClientSmoke resting = new RestingDropClientSmoke();
    private final PistonFrameClientSmoke piston = new PistonFrameClientSmoke();
    private final ItemEffectClientSmoke effects = new ItemEffectClientSmoke();
    private final ParticlePerformanceClientSmoke particlePerformance = new ParticlePerformanceClientSmoke();
    private ClientLevel testLevel;
    private boolean disconnecting;
    private boolean completed;

    static void register() {
        var smoke = new DropzClientSmoke();
        NeoForge.EVENT_BUS.addListener(smoke::tick);
    }

    private void tick(ClientTickEvent.Post event) {
        if (completed) {
            return;
        }
        var client = Minecraft.getInstance();
        if (System.nanoTime() - started > TimeUnit.SECONDS.toNanos(Boolean.getBoolean("dropz.particleBenchmark") ? 140 : 90)) {
            throw new IllegalStateException("Dropz client smoke timed out. Verified " + verified
                    + ", expected " + fixtures + ", server positions " + serverPositions);
        }
        if (disconnecting) {
            if (client.level == null && MinecraftSpace.get(testLevel) == null
                    && Rayon.getThread(true) == null && Rayon.getThread(false) == null) {
                completed = true;
                Dropz.LOGGER.info("DROPZ CLIENT SMOKE PASS: packaged collision geometry, rendered ground pose, model upload, and world cleanup");
                client.stop();
            }
            return;
        }

        var server = client.getSingleplayerServer();
        if (client.level == null || client.player == null || server == null || !Dropz.isEnabled(client.level)) {
            return;
        }
        boolean effectsVerified = effects.tick(client);
        var playerId = client.player.getUUID();
        if (testLevel == null) {
            testLevel = client.level;
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(playerId);
                var level = player.serverLevel();
                var origin = player.blockPosition().offset(3, -1, 2);
                for (int x = -1; x <= 5; x++) {
                    for (int z = -1; z <= 5; z++) {
                        level.setBlockAndUpdate(origin.offset(x, 0, z), Blocks.STONE.defaultBlockState());
                    }
                }
                var items = List.of(Items.STONE_BUTTON, Items.SHIELD, Items.TRIDENT, Items.DRAGON_HEAD, Items.DIAMOND,
                        Items.IRON_PICKAXE, Items.COBBLESTONE, Items.OAK_SLAB, DropzGameTests.OFFSET_PROBE.get());
                var spawned = new ArrayList<Fixture>();
                for (int index = 0; index < items.size(); index++) {
                    var floor = origin.offset(2 * (index % 3), 0, 2 * (index / 3));
                    var itemType = items.get(index);
                    var item = new ItemEntity(level, floor.getX() + 0.5, floor.getY() + 3, floor.getZ() + 0.5,
                            new ItemStack(itemType), 0, 0, 0);
                    item.setNeverPickUp();
                    if (!level.addFreshEntity(item)) {
                        throw new IllegalStateException("Could not add the Dropz item fixture");
                    }
                    spawned.add(new Fixture(item.getId(), itemType, floor.getY() + 1));
                }
                fixtures = List.copyOf(spawned);
            });
            return;
        }

        if (fixtures.isEmpty()) {
            return;
        }
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player == null) {
                return;
            }
            var level = player.serverLevel();
            var positions = new HashMap<Integer, Vector3f>();
            for (var fixture : fixtures) {
                var item = level.getEntity(fixture.id());
                if (Rayon.isSimulated(item) && ModelPatterns.getItem(level, fixture.type()) != null) {
                    var body = EntityPhysicsElement.get(item).getRigidBody();
                    positions.put(fixture.id(), body.getFrame().getLocation(new Vector3f(), 1));
                }
            }
            serverPositions = Map.copyOf(positions);
        });

        for (var fixture : fixtures) {
            if (!verified.contains(fixture.id()) && verify(client, fixture)) {
                verified.add(fixture.id());
            }
        }
        if (verified.size() == fixtures.size() && charge.tick(client) && config.tick(client, fixtures.getFirst().id())
                && creative.tick(client) && resting.tick(client) && piston.tick(client) && effectsVerified && particlePerformance.tick(client)) {
            server.submit(() -> {
                var player = server.getPlayerList().getPlayer(playerId);
                if (player != null) {
                    for (var fixture : fixtures) {
                        var item = player.serverLevel().getEntity(fixture.id());
                        if (item != null) {
                            item.discard();
                        }
                    }
                }
            }).join();
            disconnecting = true;
            client.level.disconnect();
            server.halt(false);
            client.disconnect(new TitleScreen());
        }
    }

    private boolean verify(Minecraft client, Fixture fixture) {
        var entity = client.level.getEntity(fixture.id());
        var serverPosition = serverPositions.get(fixture.id());
        if (!(entity instanceof ItemEntity item) || !Rayon.isSimulated(item) || serverPosition == null
                || ((ItemStorage) item).getBox() == null) {
            return false;
        }
        var body = EntityPhysicsElement.get(item).getRigidBody();
        var frame = body.getFrame();
        var localPosition = frame.getLocation(new Vector3f(), 1);
        if (body.isActive() || localPosition.distance(serverPosition) > 0.14f || Math.abs(localPosition.y - fixture.floorY()) > 0.6f
                || body.getLinearVelocity(new Vector3f()).length() > 0.06f
                || body.getAngularVelocity(new Vector3f()).length() > 0.12f) {
            return false;
        }

        var renderer = client.getEntityRenderDispatcher().getRenderer(item);
        var rendered = ClientModelCapture.capture(buffers -> renderer.render(item, 0, 1, new PoseStack(), buffers, LightTexture.FULL_BRIGHT));
        var name = BuiltInRegistries.ITEM.getKey(fixture.type());
        if (rendered == null) {
            throw new IllegalStateException("No submitted ground vertices for " + name);
        }
        var collider = body.getCollisionShape().boundingBox(Vector3f.ZERO, frame.getRotation(new Quaternion(), 1), new BoundingBox());
        var min = collider.getMin(new Vector3f());
        var max = collider.getMax(new Vector3f());
        double lowest = Double.POSITIVE_INFINITY;
        for (var quad : rendered.quads()) {
            for (var point : quad.getPoints()) {
                lowest = Math.min(lowest, point.y);
                if (point.x < min.x - 0.018 || point.x > max.x + 0.018 || point.y < min.y - 0.018
                        || point.y > max.y + 0.018 || point.z < min.z - 0.018 || point.z > max.z + 0.018) {
                    throw new IllegalStateException("Rendered vertex outside the collider for " + name + ": " + point
                            + " vs " + min + " " + max);
                }
            }
        }
        double clearance = localPosition.y + lowest - fixture.floorY();
        if (clearance < -0.026 || clearance > 0.04) {
            throw new IllegalStateException("Incorrect rendered floor clearance for " + name + ": " + clearance);
        }
        Dropz.LOGGER.info("DROPZ GEOMETRY PASS {} with floor clearance {}", name, clearance);
        return true;
    }

    private record Fixture(int id, Item type, double floorY) {}
}
