package dev.lazurite.dropz.audit;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.UUID;
import java.util.function.Consumer;

@Mod("creative_audit")
@GameTestHolder("creative_audit")
@PrefixGameTestTemplate(false)
public final class VanillaCreativeAudit {
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void measuresCreativeAndSurvivalPacketAcceptance(GameTestHelper helper) {
        var world = helper.getLevel();
        var floor = helper.absolutePos(new BlockPos(4, 2, 4));
        for (int x = -6; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) {
                world.setBlockAndUpdate(floor.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            }
        }
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "CreativeControl"));
        player.setPos(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5);
        player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
        var handler = new ServerGamePacketListenerImpl(world.getServer(), new Connection(PacketFlow.SERVERBOUND),
                player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
        var drops = new ArrayList<ItemEntity>();
        Consumer<ItemTossEvent> observer = event -> {
            if (event.getPlayer() == player) {
                event.getEntity().setNeverPickUp();
                drops.add(event.getEntity());
            }
        };
        NeoForge.EVENT_BUS.addListener(observer);
        try {
            for (int i = 0; i < 20; i++) {
                var equipment = new ItemStack(i % 2 == 0 ? Items.NETHERITE_SWORD : Items.TRIDENT);
                equipment.setDamageValue(i);
                handler.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket(-1, equipment));
            }
            helper.assertValueEqual(drops.size(), 10, "Creative selection packets accepted");
            handler.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket(36, new ItemStack(Items.CLAY_BALL, 21)));
            handler.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket(-1, new ItemStack(Items.CLAY_BALL)));
            handler.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket(36, new ItemStack(Items.CLAY_BALL, 20)));
            helper.assertValueEqual(drops.size(), 10, "Creative inventory drop was rate limited");
            helper.assertValueEqual(player.getMainHandItem().getCount(), 20, "Creative inventory slot edit was accepted");

            dropFromHotbar(handler, 3);
            helper.assertValueEqual(drops.size(), 14, "Creative hotbar accepts singles and entire stacks");
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.getInventory().setItem(0, new ItemStack(Items.SNOWBALL, 16));
            handler.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket(-1, new ItemStack(Items.CLAY_BALL)));
            helper.assertValueEqual(drops.size(), 14, "Survival ignored the Creative packet");
            dropFromHotbar(handler, 12);
            helper.assertValueEqual(drops.size(), 27, "Survival hotbar accepts singles and entire stacks");
            player.getInventory().setItem(0, new ItemStack(Items.SNOWBALL, 16));
            for (int i = 0; i <= 12; i++) {
                int remaining = i == 12 ? 0 : 15 - i;
                var changed = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<ItemStack>();
                changed.put(36, remaining == 0 ? ItemStack.EMPTY : new ItemStack(Items.SNOWBALL, remaining));
                var menu = player.inventoryMenu;
                handler.handleContainerClick(new net.minecraft.network.protocol.game.ServerboundContainerClickPacket(
                        menu.containerId, menu.getStateId(), 36, i == 12 ? 1 : 0, net.minecraft.world.inventory.ClickType.THROW,
                        ItemStack.EMPTY, changed));
            }
            helper.assertValueEqual(drops.size(), 40, "Survival inventory accepts singles and entire stacks");
            helper.assertTrue(player.getMainHandItem().isEmpty(), "Survival inventory stack drop emptied its slot");
        } finally {
            NeoForge.EVENT_BUS.unregister(observer);
        }

        helper.startSequence().thenIdle(110).thenExecute(() -> {
            helper.assertTrue(drops.subList(0, 10).stream().allMatch(ItemEntity::isAlive),
                    "Accepted unstackable equipment should all remain in the world");
            var worldDrops = world.getEntitiesOfClass(ItemEntity.class, new AABB(floor).inflate(12));
            helper.assertValueEqual(worldDrops.stream().mapToInt(item -> item.getItem().getCount()).sum(), 62,
                    "Items are conserved if entities merge");
            worldDrops.forEach(ItemEntity::discard);
            org.slf4j.LoggerFactory.getLogger("CreativeAudit").info(
                    "CREATIVE CONTROL PASS: selection 20/10, saturated inventory 1/0, Creative hotbar 4/4,"
                            + " Survival hotbar and inventory each 13/13, equipment retained 10/10, items conserved 62/62");
        }).thenSucceed();
    }

    private static void dropFromHotbar(ServerGamePacketListenerImpl handler, int singles) {
        for (int i = 0; i < singles; i++) {
            handler.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.DROP_ITEM,
                    BlockPos.ZERO, Direction.DOWN));
        }
        handler.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS,
                BlockPos.ZERO, Direction.DOWN));
    }
}
