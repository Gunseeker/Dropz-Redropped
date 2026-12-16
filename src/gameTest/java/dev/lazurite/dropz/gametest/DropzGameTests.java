package dev.lazurite.dropz.gametest;

import com.jme3.math.Vector3f;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@Mod("dropz_test")
@GameTestHolder("dropz_test")
@PrefixGameTestTemplate(false)
public final class DropzGameTests {
    public DropzGameTests() {
        if (FMLEnvironment.dist.isClient() && Boolean.getBoolean("dropz.clientSmoke")) {
            DropzClientSmoke.register();
        } else if (Boolean.getBoolean("dropz.dedicatedSmoke")) {
            if (FMLEnvironment.dist.isClient()) {
                DropzLoopbackClientSmoke.register();
            } else {
                DropzDedicatedSmoke.register();
            }
        }
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void droppedItemFallsAndCanBePickedUp(GameTestHelper helper) {
        makeFloor(helper);
        var ground = helper.absolutePos(new BlockPos(2, 0, 2));
        var item = spawn(helper, new BlockPos(2, 4, 2), new ItemStack(Items.DIAMOND, 3));
        var body = EntityPhysicsElement.get(item).getRigidBody();
        helper.assertTrue(body != null && body.getMass() == 2.5f, "Dropz did not attach the expected Rayon body");

        helper.startSequence()
                .thenWaitUntil(() -> {
                    helper.assertTrue(body.isInWorld(), "Dropped item body was never added");
                    helper.assertTrue(item.getY() > ground.getY() + 0.95 && item.getY() < ground.getY() + 1.35,
                            "Dropped item has not reached the stone surface: " + item.getY());
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    helper.assertTrue(item.getY() > ground.getY() + 0.95 && item.getY() < ground.getY() + 1.35,
                            "Dropped item did not stay above the floor");
                    var player = FakePlayerFactory.getMinecraft(helper.getLevel());
                    int previous = player.getInventory().countItem(Items.DIAMOND);
                    player.setPos(item.position());
                    item.playerTouch(player);
                    helper.assertTrue(item.isRemoved(), "Vanilla pickup did not remove the item");
                    helper.assertValueEqual(player.getInventory().countItem(Items.DIAMOND) - previous, 3, "Picked-up diamonds");
                })
                .thenWaitUntil(() -> helper.assertTrue(!body.isInWorld(), "Pickup left a body in the space"))
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void collisionsMergeOnlyMatchingStacks(GameTestHelper helper) {
        makeFloor(helper);
        var mergePosition = new BlockPos(2, 2, 2);
        var first = spawn(helper, mergePosition, new ItemStack(Items.IRON_INGOT, 2));
        var second = spawn(helper, mergePosition, new ItemStack(Items.IRON_INGOT, 3));

        var componentPosition = new BlockPos(6, 2, 6);
        var named = new ItemStack(Items.IRON_INGOT, 2);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Marked"));
        var namedEntity = spawn(helper, componentPosition, named);
        var plainEntity = spawn(helper, componentPosition, new ItemStack(Items.IRON_INGOT, 2));

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(first.isRemoved() != second.isRemoved(), "Matching stacks did not merge"))
                .thenIdle(25)
                .thenExecute(() -> {
                    var survivor = first.isRemoved() ? second : first;
                    helper.assertValueEqual(survivor.getItem().getCount(), 5, "Merged stack count");
                    helper.assertTrue(!namedEntity.isRemoved() && !plainEntity.isRemoved(), "Stacks with different components merged");
                    helper.assertValueEqual(namedEntity.getItem().getCount() + plainEntity.getItem().getCount(), 4,
                            "Component stack count");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty")
    public static void sneakingIncreasesThrowSpeed(GameTestHelper helper) {
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        var position = helper.absolutePos(new BlockPos(3, 4, 3));
        player.setPos(position.getX() + 0.5, position.getY(), position.getZ() + 0.5);
        player.setXRot(0);
        player.setYRot(0);
        player.setShiftKeyDown(false);
        var regular = player.drop(new ItemStack(Items.STICK), false, true);
        helper.assertTrue(regular != null, "Regular throw did not spawn an item");
        var regularVelocity = EntityPhysicsElement.get(regular).getRigidBody().getLinearVelocity(new Vector3f());
        regular.discard();

        player.setShiftKeyDown(true);
        var thrown = player.drop(new ItemStack(Items.STICK), false, true);
        player.setShiftKeyDown(false);
        helper.assertTrue(thrown != null, "Sneak throw did not spawn an item");
        var thrownVelocity = EntityPhysicsElement.get(thrown).getRigidBody().getLinearVelocity(new Vector3f());
        thrown.discard();
        helper.assertTrue(Math.abs(regularVelocity.length() - 2) < 0.01f, "Regular throw speed changed");
        helper.assertTrue(Math.abs(thrownVelocity.length() - 16) < 0.01f, "Sneak throw speed changed");
        helper.assertTrue(regularVelocity.dot(thrownVelocity) > 0, "Both throws should follow the player's aim");
        helper.succeed();
    }

    private static void makeFloor(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static ItemEntity spawn(GameTestHelper helper, BlockPos position, ItemStack stack) {
        var absolute = helper.absolutePos(position);
        var item = new ItemEntity(helper.getLevel(), absolute.getX() + 0.5, absolute.getY(), absolute.getZ() + 0.5,
                stack, 0, 0, 0);
        item.setNoPickUpDelay();
        helper.assertTrue(helper.getLevel().addFreshEntity(item), "Could not spawn item fixture");
        return item;
    }
}

