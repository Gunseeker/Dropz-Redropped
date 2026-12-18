package dev.lazurite.dropz.gametest;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.physics.ItemMass;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.lazurite.dropz.gametest.MaterialGameTests.body;

@GameTestHolder("dropz_test")
@PrefixGameTestTemplate(false)
public final class MassGameTests {
    @GameTest(template = "empty", timeoutTicks = 460)
    public static void resolvesMassAndUpdatesLiveInertia(GameTestHelper helper) {
        verify(helper, ItemMass.VERY_HEAVY, Items.GOLD_BLOCK, Items.NETHERITE_BLOCK, Items.ANVIL);
        verify(helper, ItemMass.HEAVY, Items.DIAMOND_BLOCK, Items.IRON_BLOCK, Items.EMERALD_BLOCK, Items.HEAVY_CORE,
                Items.MACE, Items.IRON_CHESTPLATE, Items.GOLDEN_CHESTPLATE, Items.DIAMOND_CHESTPLATE,
                Items.NETHERITE_CHESTPLATE, Items.NETHERITE_PICKAXE, Items.ECHO_SHARD);
        verify(helper, ItemMass.NORMAL, Items.COPPER_BLOCK, Items.REDSTONE_BLOCK, Items.LAPIS_BLOCK, Items.COAL_BLOCK,
                Items.STONE, Items.SAND, Items.CHAINMAIL_CHESTPLATE, Items.IRON_PICKAXE, Items.DIAMOND_SWORD,
                Items.WET_SPONGE, Items.SHIELD, Items.NETHER_BRICK_FENCE, Items.ELYTRA);
        verify(helper, ItemMass.LIGHT, Items.OAK_PLANKS, Items.STRIPPED_OAK_LOG, Items.LEATHER_CHESTPLATE,
                Items.OAK_FENCE, Items.OAK_FENCE_GATE, Items.SPONGE, Items.POPPY, Items.PHANTOM_MEMBRANE);
        verify(helper, ItemMass.VERY_LIGHT, Items.FEATHER, Items.PAPER, Items.FILLED_MAP, Items.PINK_PETALS);
        var origin = new BlockPos(1320, 145, -730);
        var area = new MaterialGameTests.Fixture(helper, origin, "variable_mass");
        for (var floor : List.of(origin, origin.east(4))) area.floor(floor, Blocks.STONE);
        var normal = area.drop(origin, Items.STONE, 4);
        var heavy = area.drop(origin.east(4), new ItemStack(Items.IRON_BLOCK, 40), 4);
        area.cleanOldDrops();
        var rigid = body(normal);
        var speed = new float[2];
        var oldInertia = new float[1];
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(rigid.isInWorld() && body(heavy).isInWorld(), "Mass fixtures must enter Bullet");
            helper.assertTrue(rigid.getMass() == 2.5f && body(heavy).getMass() == 5, "Mass is independent of stack count");
        }).thenExecute(() -> {
            oldInertia[0] = rigid.getInverseInertiaLocal(new Vector3f()).x;
            var space = rigid.getSpace();
            space.updateEntityBody(rigid, current -> {
                current.setLinearVelocity(Vector3f.ZERO);
                current.applyCentralImpulse(new Vector3f(4, 0, 0));
                speed[0] = current.getLinearVelocity(new Vector3f()).x;
            });
            space.updateEntityBody(body(heavy), current -> {
                current.setLinearVelocity(Vector3f.ZERO);
                current.applyCentralImpulse(new Vector3f(4, 0, 0));
                speed[1] = current.getLinearVelocity(new Vector3f()).x;
            });
        }).thenWaitUntil(() -> helper.assertTrue(speed[0] > 0 && Math.abs(speed[0] - speed[1] * 2) < 0.001f,
                "An equal impulse must yield half the speed on a Heavy drop"))
                .thenExecute(() -> normal.setItem(new ItemStack(Items.GOLD_BLOCK)))
                .thenWaitUntil(() -> helper.assertTrue(body(normal) == rigid && rigid.getMass() == 10f && rigid.isInWorld()
                                && Math.abs(rigid.getInverseInertiaLocal(new Vector3f()).x * 4 - oldInertia[0]) < 0.1f,
                        "Item-type changes must update mass and inertia on the active body"))
                .thenExecute(() -> {
                    Dropz.LOGGER.info("DROPZ MASS PASS: same impulse yielded {} and {} m/s on Normal and Heavy items", speed[0], speed[1]);
                    area.close();
                }).thenSucceed();
    }

    private static void verify(GameTestHelper helper, ItemMass expected, net.minecraft.world.item.Item... items) {
        for (var item : items) {
            var stack = new ItemStack(item);
            helper.assertValueEqual(ItemMass.forStack(stack, true), expected, "Mass of " + item);
            helper.assertValueEqual(ItemMass.forStack(stack, false), ItemMass.NORMAL, "Disabled mass of " + item);
        }
    }
}
