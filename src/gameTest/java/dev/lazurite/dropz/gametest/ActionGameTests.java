package dev.lazurite.dropz.gametest;

import com.jme3.math.Vector3f;
import com.mojang.authlib.GameProfile;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.effect.ItemEffects;
import dev.lazurite.dropz.network.DropzNetwork;
import dev.lazurite.dropz.physics.ItemImpacts;
import dev.lazurite.dropz.pickup.PickupMode;
import dev.lazurite.dropz.pickup.ServerPickup;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static dev.lazurite.dropz.gametest.MaterialGameTests.body;

@GameTestHolder("dropz_test")
@PrefixGameTestTemplate(false)
public final class ActionGameTests {
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void punchAndThrownKnockbackPreserveHealthAndStacks(GameTestHelper helper) {
        var p = new BlockPos(1650, 148, -730);
        var level = helper.getLevel();
        var area = new MaterialGameTests.Fixture(helper, p, "item_action");
        for (int x = -2; x < 13; x++) {
            for (int z = -2; z <= 5; z++) area.floor(p.offset(x, 0, z), Blocks.STONE);
        }
        var punched = area.drop(p.east(2), Items.STONE, 1.3);
        var launched = area.drop(p.south(4), Items.IRON_BLOCK, 1.43);
        area.cleanOldDrops();
        var player = player(helper, p, "DropzPunch");
        level.getEntitiesOfClass(net.minecraft.world.entity.animal.Pig.class, new AABB(p).inflate(14)).forEach(pig -> pig.discard());
        var pig = EntityType.PIG.create(level);
        pig.goalSelector.removeAllGoals(goal -> true);
        pig.targetSelector.removeAllGoals(goal -> true);
        pig.setPos(p.getX() + 4.5, p.getY() + 1, p.getZ() + 4.5);
        helper.assertTrue(level.addFreshEntity(pig), "Could not spawn the target pig");
        double startX = pig.getX();
        helper.startSequence().thenIdle(20).thenWaitUntil(() -> helper.assertTrue(body(punched).isInWorld() && !body(punched).isActive()
                        && body(launched).isInWorld(), "Punch probe must be asleep"))
                .thenExecute(() -> {
                    var aim = punched.getBoundingBox().getCenter().subtract(player.getEyePosition());
                    player.setYRot((float) (Math.toDegrees(Math.atan2(aim.z, aim.x)) - 90));
                    player.setXRot((float) -Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance())));
                    var aimed = dev.lazurite.dropz.pickup.ItemTargeting.find(player);
                    helper.assertTrue(aimed != null && aimed.item() == punched,
                            "Physical item aim should resolve the target at " + punched.position() + " from " + player.getEyePosition()
                                    + " direction " + player.getLookAngle() + ", reach " + player.entityInteractionRange());
                    ItemImpacts.handle(player, new DropzNetwork.PhysicalAction(DropzNetwork.PhysicalAction.Action.PUNCH,
                            punched.getId(), InteractionHand.MAIN_HAND));
                    ItemImpacts.markThrown(launched, null);
                    var body = body(launched);
                    body.getSpace().updateEntityBody(body, live -> {
                        live.setLinearVelocity(new Vector3f(16, 0, 0));
                        live.activate();
                    });
                }).thenWaitUntil(() -> {
                    helper.assertTrue(punched.getX() > p.getX() + 2.7 && punched.getItem().getCount() == 1, "Punch must move and preserve the stack");
                    helper.assertTrue(pig.getX() > startX + 0.12 && pig.getHealth() == pig.getMaxHealth(), "Intentional collision must move the pig without damage, position " + pig.position() + " launch " + launched.position());
                }).thenExecute(() -> {
                    Dropz.LOGGER.info("DROPZ ACTION PASS: punched stack conserved, pig shifted {} blocks with full health", pig.getX() - startX);
                    pig.discard();
                    player.discard();
                    area.close();
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 420)
    public static void bottlesUseNativeImpactEffectsAndFishingHooksPhysicalItems(GameTestHelper helper) {
        var p = new BlockPos(1710, 147, -735);
        var level = helper.getLevel();
        var area = new MaterialGameTests.Fixture(helper, p, "native_projectiles");
        for (int x = -2; x <= 8; x++) {
            for (int z = -1; z <= 17; z++) area.floor(p.offset(x, 0, z), Blocks.STONE);
        }
        var hosts = List.of(area.drop(p.east(2), Items.STONE, 1.3),
                area.drop(p.east(2).south(5), Items.STONE, 1.3),
                area.drop(p.east(2).south(10), Items.STONE, 1.3),
                area.drop(p.east(2).south(15), Items.STONE, 1.3));
        area.cleanOldDrops();
        var caster = player(helper, p.south(15).west(2), "DropzFish");
        var rod = new ItemStack(Items.FISHING_ROD);
        caster.setItemInHand(InteractionHand.MAIN_HAND, rod);
        var splash = EntityType.POTION.create(level);
        var lingering = EntityType.POTION.create(level);
        var experience = EntityType.EXPERIENCE_BOTTLE.create(level);
        var delays = new int[1];
        var shots = List.of(splash, lingering, experience);
        var cloudZone = new AABB(p.east(2).south(5)).inflate(2.5);
        var xpZone = new AABB(p.east(2).south(10)).inflate(2.5);
        level.getEntitiesOfClass(AreaEffectCloud.class, cloudZone).forEach(AreaEffectCloud::discard);
        level.getEntitiesOfClass(ExperienceOrb.class, xpZone).forEach(ExperienceOrb::discard);
        var hook = new FishingHook(caster, level, 0, 0);
        var spawnedXp = new java.util.concurrent.atomic.AtomicInteger();
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.EntityJoinLevelEvent> capture = event -> {
            if (event.getLevel() == level && event.getEntity() instanceof ExperienceOrb orb && xpZone.contains(orb.position())) {
                spawnedXp.addAndGet(orb.getValue());
            }
        };
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(hosts.stream().allMatch(item -> body(item).isInWorld()
                        && !body(item).isActive()), "Projectile probes must be resting"))
                .thenExecute(() -> {
                    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(capture);
                    helper.runAfterDelay(25, () -> net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(capture));
                    setPotion(splash, new ItemStack(Items.SPLASH_POTION));
                    setPotion(lingering, new ItemStack(Items.LINGERING_POTION));
                    for (int i = 0; i < shots.size(); i++) {
                        var shot = shots.get(i);
                        var center = hosts.get(i).getBoundingBox().getCenter();
                        fire(helper, shot, new Vec3(p.getX() + 0.5, center.y, center.z), 3f);
                    }
                    var center = hosts.getLast().getBoundingBox().getCenter();
                    fire(helper, hook, new Vec3(p.getX() + 0.65, center.y, center.z), 0.65f);
                }).thenWaitUntil(() -> {
                    helper.assertTrue(shots.stream().allMatch(Projectile::isRemoved), "Intercepted bottles should be consumed");
                    helper.assertTrue(ItemEffects.has(hosts.getFirst(), ItemEffects.GLOWING), "Intercepted splash potion should affect its host");
                    helper.assertValueEqual(level.getEntitiesOfClass(AreaEffectCloud.class, cloudZone).size(), 1,
                            "A lingering bottle should make exactly one native cloud");
                    helper.assertTrue(spawnedXp.get() >= 3 && spawnedXp.get() <= 11,
                            "An experience bottle should release one vanilla XP award, got " + spawnedXp.get());
                    helper.assertTrue(hook.getHookedIn() == hosts.getLast(), "The bobber must track the physical item");
                }).thenExecute(() -> {
                    int expectedCost = hook.onGround() ? 2 : 3;
                    delays[0] = hook.retrieve(rod);
                    helper.assertTrue(delays[0] == expectedCost && hook.isRemoved(), "Vanilla fishing cost was " + delays[0] + "; expected " + expectedCost);
                }).thenWaitUntil(() -> helper.assertTrue(hosts.getLast().getX() < p.getX() + 2.33, "Reeling must pull the rigid body toward the player"))
                .thenExecute(() -> {
                    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(capture);
                    level.getEntitiesOfClass(AreaEffectCloud.class, cloudZone).forEach(AreaEffectCloud::discard);
                    level.getEntitiesOfClass(ExperienceOrb.class, xpZone).forEach(ExperienceOrb::discard);
                    caster.discard();
                    area.close();
                }).thenSucceed();
    }

    private static void fire(GameTestHelper helper, Projectile shot, Vec3 start, float speed) {
        shot.setPos(start.x, start.y, start.z);
        shot.setDeltaMovement(speed, 0, 0);
        helper.assertTrue(helper.getLevel().addFreshEntity(shot), "Could not fire action probe");
    }

    private static void setPotion(ThrownPotion potion, ItemStack stack) {
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.empty(),
                List.of(new MobEffectInstance(MobEffects.GLOWING, 200))));
        potion.setItem(stack);
    }

    private static FakePlayer player(GameTestHelper helper, BlockPos floor, String name) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name)) {
            // FakePlayer does not tick its attack-strength timer.
            @Override public float getAttackStrengthScale(float partialTick) { return 1; }
        };
        player.setNoGravity(true);
        player.setPos(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5);
        helper.getLevel().addNewPlayer(player);
        ServerPickup.setPreference(player, PickupMode.DISABLED);
        return player;
    }
}
