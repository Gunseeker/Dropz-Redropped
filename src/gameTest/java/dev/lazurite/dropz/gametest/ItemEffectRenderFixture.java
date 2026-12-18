package dev.lazurite.dropz.gametest;

import dev.lazurite.dropz.effect.ItemEffects;
import dev.lazurite.dropz.physics.EmbeddedArrows;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class ItemEffectRenderFixture {
    static final String NAME = "Dropz smoke effect subject";

    private ItemEffectRenderFixture() {}

    static ItemEntity spawn(ServerPlayer player) {
        var level = player.serverLevel();
        level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(12),
                entity -> entity.getItem().getHoverName().getString().equals(NAME)).forEach(ItemEntity::discard);
        var floor = player.blockPosition().offset(-3, 1, 4);
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        level.removeBlock(floor.above(), false);
        var stack = new ItemStack(Items.WHITE_WOOL);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(NAME));
        var item = new ItemEntity(level, floor.getX() + 0.5, floor.getY() + 1.22, floor.getZ() + 0.5, stack, 0, 0, 0);
        item.setNeverPickUp();
        ((EmbeddedArrows.Holder) item).dropz$setArrows(List.of(
                new EmbeddedArrows.Attachment(new ItemStack(Items.SPECTRAL_ARROW), false,
                        new Vec3(-0.125, 0, 0), new Vec3(1, 0, 0))));
        ItemEffects.apply(item, new MobEffectInstance(MobEffects.GLOWING, 155));
        ItemEffects.apply(item, new MobEffectInstance(MobEffects.INVISIBILITY, 180, 0, true, true));
        ItemEffects.apply(item, new MobEffectInstance(MobEffects.SLOW_FALLING, 155, 0, false, false));
        var fence = floor.offset(-1, 1, 1);
        level.setBlockAndUpdate(fence.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(fence, Blocks.OAK_FENCE.defaultBlockState());
        ((Leashable) item).setLeashedTo(LeashFenceKnotEntity.getOrCreateKnot(level, fence), false);
        if (!level.addFreshEntity(item)) throw new IllegalStateException("Could not spawn the effect smoke subject");
        return item;
    }
}
