package dev.lazurite.dropz.gametest;

import com.mojang.authlib.GameProfile;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.physics.ItemLeashes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.LeadItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

import static dev.lazurite.dropz.gametest.MaterialGameTests.body;

@GameTestHolder("dropz_test")
@PrefixGameTestTemplate(false)
public final class WorldInteractionGameTests {
    @GameTest(template = "empty", timeoutTicks = 440)
    public static void itemLeadTransfersToVanillaKnotAndBlocksCollection(GameTestHelper helper) {
        var pos = new BlockPos(1560, 145, -711);
        var fixture = new MaterialGameTests.Fixture(helper, pos, "lead_ownership");
        var level = helper.getLevel();
        for (int x = -1; x <= 12; x++) fixture.floor(pos.east(x), Blocks.STONE);
        var item = fixture.drop(pos, Items.GOLD_BLOCK, 1.3);
        fixture.cleanOldDrops();
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "DropzLead"));
        player.setPos(pos.getX() + 2.5, pos.getY() + 1, pos.getZ() + 0.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD));
        level.addNewPlayer(player);
        var fence = pos.east(6).above();
        level.setBlockAndUpdate(fence, Blocks.OAK_FENCE.defaultBlockState());
        var leash = (Leashable) item;
        var restored = new ItemEntity[1];
        var movedToAnotherDimension = new ItemEntity[1];
        var originalKnot = new net.minecraft.world.entity.Entity[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(body(item).isInWorld(), "Lead probe must have a body"))
                .thenExecute(() -> {
                    ItemLeashes.interact(player, item, InteractionHand.MAIN_HAND);
                    helper.assertTrue(leash.getLeashHolder() == player && player.getMainHandItem().isEmpty(), "Attach should consume exactly one lead");
                    var hopper = new SimpleContainer(5);
                    helper.assertTrue(!HopperBlockEntity.addItem(hopper, item) && item.isAlive() && hopper.isEmpty(),
                            "Automation must preserve the tethered stack");
                    player.setPos(fence.getX(), fence.getY(), fence.getZ());
                    LeadItem.bindPlayerMobs(player, level, fence);
                    helper.assertTrue(leash.getLeashHolder() instanceof LeashFenceKnotEntity, "Vanilla fence transfer should resolve a knot");
                }).thenWaitUntil(() -> helper.assertTrue(item.getX() > pos.getX() + 1.2,
                        "The fence tether should drag the item through physics"))
                .thenExecute(() -> {
                    var data = item.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                    helper.assertTrue(data.contains(Leashable.LEASH_TAG), "The item must save its vanilla knot reference");
                    originalKnot[0] = leash.getLeashHolder();
                    // Model an unloaded item returning from its saved entity snapshot.
                    item.setRemoved(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    restored[0] = net.minecraft.world.entity.EntityType.ITEM.create(level);
                    restored[0].load(data);
                    helper.assertTrue(ItemLeashes.restricted(restored[0]) && level.addFreshEntity(restored[0]),
                            "Reloaded lead ownership must be present before the first tick");
                }).thenWaitUntil(() -> helper.assertTrue(((Leashable) restored[0]).getLeashHolder() == originalKnot[0],
                        "Saved knot position must reconnect to the same vanilla knot"))
                .thenExecute(() -> {
                    var data = restored[0].saveWithoutId(new net.minecraft.nbt.CompoundTag());
                    ItemLeashes.detach(restored[0]);
                    ItemLeashes.detach(restored[0]);
                    var leads = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(12), drop -> drop.getItem().is(Items.LEAD));
                    helper.assertTrue(leads.size() == 1 && leads.getFirst().getItem().getCount() == 1
                                    && !ItemLeashes.restricted(restored[0]) && !restored[0].hasPickUpDelay(),
                            "Detaching must restore pickup and release one lead");
                    leads.getFirst().discard();
                    restored[0].discard();
                    // Reproduce vanilla's transfer cleanup after it saves the source entity.
                    data.putUUID("UUID", UUID.randomUUID());
                    var source = net.minecraft.world.entity.EntityType.ITEM.create(level);
                    source.load(data);
                    helper.assertTrue(level.addFreshEntity(source), "Transfer source must be registered");
                    source.setRemoved(net.minecraft.world.entity.Entity.RemovalReason.CHANGED_DIMENSION);
                    ((Leashable) source).dropLeash(true, false);
                    helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(12),
                            drop -> drop.getItem().is(Items.LEAD)).isEmpty(), "The source must not release a second lead");
                    // Model the destination loading the snapshot beside a fence at the same coordinates.
                    data.putUUID("UUID", UUID.randomUUID());
                    data.putString("DropzLeashDimension", "minecraft:the_nether");
                    movedToAnotherDimension[0] = net.minecraft.world.entity.EntityType.ITEM.create(level);
                    movedToAnotherDimension[0].load(data);
                    helper.assertTrue(level.addFreshEntity(movedToAnotherDimension[0]), "Transferred item must spawn");
                }).thenWaitUntil(() -> helper.assertTrue(!ItemLeashes.restricted(movedToAnotherDimension[0]),
                        "A knot reference from another dimension must be cleared"))
                .thenExecute(() -> {
                    var leads = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(12), drop -> drop.getItem().is(Items.LEAD));
                    helper.assertTrue(leads.size() == 1 && leads.getFirst().getItem().getCount() == 1
                                    && !movedToAnotherDimension[0].hasPickUpDelay(),
                            "A dimension transfer must restore pickup and release only the consumed lead");
                    leads.getFirst().discard();
                    movedToAnotherDimension[0].discard();
                    originalKnot[0].discard();
                    player.discard();
                    fixture.close();
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 460)
    public static void dispensersLaunchAndDroppersEjectGently(GameTestHelper helper) {
        var pos = new BlockPos(1590, 146, -755);
        var area = new MaterialGameTests.Fixture(helper, pos, "dispenser_launch");
        var level = helper.getLevel();
        var types = List.of(Blocks.DISPENSER, Blocks.DROPPER);
        var directions = Direction.values();
        for (int j = 0; j < types.size(); j++) {
            for (int i = 0; i < directions.length; i++) {
                var at = pos.offset(j * 16, 0, i * 6);
                for (int x = -2; x <= 4; x++) area.floor(at.offset(x, -4, 0), Blocks.STONE);
                area.force(at);
                level.setBlockAndUpdate(at, types.get(j).defaultBlockState().setValue(DispenserBlock.FACING, directions[i]));
                level.removeBlock(at.relative(directions[i] == Direction.WEST ? Direction.EAST : Direction.WEST), false);
                ((DispenserBlockEntity) level.getBlockEntity(at)).setItem(0, new ItemStack(Items.SMOOTH_STONE));
            }
        }
        var bounds = new AABB(pos).expandTowards(25, 7, 35).inflate(5);
        level.getEntitiesOfClass(ItemEntity.class, bounds).forEach(ItemEntity::discard);
        var launches = new java.util.HashMap<BlockPos, net.minecraft.world.phys.Vec3>();
        var spawned = new java.util.ArrayList<ItemEntity>();
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.EntityJoinLevelEvent> capture = event -> {
            if (event.getLevel() != level || !(event.getEntity() instanceof ItemEntity item)
                    || !bounds.contains(item.position()) || !item.getItem().is(Items.SMOOTH_STONE)) return;
            for (int group = 0; group < types.size(); group++) {
                for (int i = 0; i < directions.length; i++) {
                    var at = pos.offset(group * 16, 0, i * 6);
                    if (item.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(at)) < 1.2) {
                        launches.put(at, item.getDeltaMovement());
                        spawned.add(item);
                    }
                }
            }
        };
        helper.startSequence().thenExecute(() -> {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(capture);
            helper.runAfterDelay(30, () -> net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(capture));
            for (int group = 0; group < types.size(); group++) {
                for (int i = 0; i < directions.length; i++) {
                    var at = pos.offset(group * 16, 0, i * 6);
                    // Invoke the same block tick that a redstone edge schedules.
                    level.getBlockState(at).tick(level, at, level.random);
                }
            }
        }).thenExecute(() -> {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(capture);
            helper.assertValueEqual(launches.size(), 12, "Every device should eject one ordinary stack");
            for (int i = 0; i < directions.length; i++) {
                var direction = directions[i];
                var velocity = launches.get(pos.south(i * 6));
                helper.assertTrue(velocity != null && velocity.dot(net.minecraft.world.phys.Vec3.atLowerCornerOf(direction.getNormal())) > 1,
                        "Dispenser should launch toward " + direction + " at configured strength, got " + velocity);
                var dropper = launches.get(pos.east(16).south(i * 6));
                helper.assertTrue(dropper != null && dropper.length() < 0.6, "Droppers should retain gentle ejection");
            }
            Dropz.LOGGER.info("DROPZ DISPENSER PASS: {} ordinary stacks released in six directions with distinct speeds", launches.size());
            spawned.forEach(ItemEntity::discard);
            area.close();
        }).thenSucceed();
    }
}
