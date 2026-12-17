package dev.lazurite.dropz.physics;

import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import dev.lazurite.dropz.network.EmbeddedArrowNetworking;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.bullet.math.Convert;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.SpectralArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class EmbeddedArrows {
    public static final int LIMIT = 8;
    private static final String SAVE_KEY = "DropzEmbeddedArrows";

    private EmbeddedArrows() {}

    public interface Holder {
        List<Attachment> dropz$arrows();
        void dropz$setArrows(List<Attachment> attachments);
        Player dropz$arrowCollector();
        boolean dropz$allowArrowRecovery();
    }

    /** Float coordinates are relative to the rigid-body pivot, in blocks. */
    public record Attachment(ItemStack stack, boolean recoverable, Vec3 contact, Vec3 direction) {
        public boolean valid() {
            return (stack.is(Items.ARROW) || stack.is(Items.SPECTRAL_ARROW) || stack.is(Items.TIPPED_ARROW))
                    && stack.getCount() == 1 && contact.lengthSqr() <= 16
                    && direction.lengthSqr() >= 0.81 && direction.lengthSqr() <= 1.21;
        }
    }

    public static List<Attachment> get(ItemEntity item) {
        return ((Holder) item).dropz$arrows();
    }

    public static void embed(ItemEntity item, AbstractArrow arrow, Vec3 contact, Vec3 velocity) {
        var body = EntityPhysicsElement.get(item).getRigidBody();
        if (body == null || !body.isInWorld()) {
            return;
        }
        var frame = body.getFrame();
        var rotation = frame.getRotation(new Quaternion(), 1).inverse();
        var origin = frame.getLocation(new Vector3f(), 1);
        var center = toVec(origin);
        var original = arrow.getPickupItemStackOrigin();
        var fallback = arrow instanceof SpectralArrow ? Items.SPECTRAL_ARROW : Items.ARROW;
        var stack = (original.is(Items.ARROW) || original.is(Items.TIPPED_ARROW) || original.is(Items.SPECTRAL_ARROW))
                ? original.copyWithCount(1) : new ItemStack(fallback);
        boolean recoverable = !original.isEmpty() && arrow.pickup == AbstractArrow.Pickup.ALLOWED
                && !(arrow.getOwner() instanceof Player owner && owner.hasInfiniteMaterials());
        var attachment = new Attachment(stack, recoverable,
                toVec(rotation.mult(Convert.toBullet(contact.subtract(center)), new Vector3f())),
                toVec(rotation.mult(Convert.toBullet(velocity.normalize()), new Vector3f())));
        if (!attachment.valid()) {
            release(item, null, attachment);
            return;
        }
        var attachments = get(item);
        if (attachments == null) {
            attachments = new ArrayList<>(2);
            ((Holder) item).dropz$setArrows(attachments);
        }
        // Keep established attachments. A recoverable overflow becomes a loose arrow stack.
        if (attachments.size() == LIMIT) {
            release(item, null, attachment);
            return;
        }
        attachments.add(attachment);
        EmbeddedArrowNetworking.broadcast(item, attachments);
    }

    private static Vec3 toVec(Vector3f point) {
        return new Vec3(point.x, point.y, point.z);
    }

    public static boolean canMerge(ItemEntity a, ItemEntity b) {
        var first = get(a);
        var second = get(b);
        return first == null || second == null || first.size() + second.size() <= LIMIT;
    }

    public static void transfer(ItemEntity receiver, ItemEntity donor) {
        var inherited = get(donor);
        if (inherited == null) {
            return;
        }
        ((Holder) donor).dropz$setArrows(null);
        var current = get(receiver);
        if (current == null) {
            current = inherited;
            ((Holder) receiver).dropz$setArrows(current);
        } else {
            current.addAll(inherited);
        }
        EmbeddedArrowNetworking.broadcast(receiver, current);
    }

    public static void onRemoved(ItemEntity item, boolean recover) {
        var attached = get(item);
        if (attached == null) {
            return;
        }
        var host = (Holder) item;
        host.dropz$setArrows(null);
        if (recover && host.dropz$allowArrowRecovery() && item.level() instanceof ServerLevel) {
            var player = host.dropz$arrowCollector();
            attached.forEach(arrow -> release(item, player, arrow));
        }
    }

    private static void release(ItemEntity item, Player player, Attachment attachment) {
        if (!attachment.recoverable()) {
            return;
        }
        var stack = attachment.stack().copy();
        if (player != null) {
            player.getInventory().add(stack);
        }
        if (!stack.isEmpty()) {
            var loose = new ItemEntity(item.level(), item.getX(), item.getY() + 0.08, item.getZ(), stack, 0, 0.06, 0);
            loose.setPickUpDelay(20);
            item.level().addFreshEntity(loose);
        }
    }

    public static void save(ItemEntity item, CompoundTag entity) {
        var attachments = get(item);
        if (attachments == null) {
            return;
        }
        var list = new ListTag();
        for (var arrow : attachments) {
            var tag = new CompoundTag();
            tag.put("Stack", arrow.stack().save(item.registryAccess()));
            tag.putBoolean("Recoverable", arrow.recoverable());
            tag.putDouble("X", arrow.contact().x);
            tag.putDouble("Y", arrow.contact().y);
            tag.putDouble("Z", arrow.contact().z);
            tag.putDouble("DX", arrow.direction().x);
            tag.putDouble("DY", arrow.direction().y);
            tag.putDouble("DZ", arrow.direction().z);
            list.add(tag);
        }
        entity.put(SAVE_KEY, list);
    }

    public static void load(ItemEntity item, CompoundTag entity) {
        if (!entity.contains(SAVE_KEY, Tag.TAG_LIST)) {
            ((Holder) item).dropz$setArrows(null);
            return;
        }
        var list = entity.getList(SAVE_KEY, Tag.TAG_COMPOUND);
        var attachments = new ArrayList<Attachment>(Math.min(LIMIT, list.size()));
        for (int i = 0; i < Math.min(LIMIT, list.size()); i++) {
            var tag = list.getCompound(i);
            var stack = ItemStack.parseOptional(item.registryAccess(), tag.getCompound("Stack"));
            var contact = new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
            var direction = new Vec3(tag.getDouble("DX"), tag.getDouble("DY"), tag.getDouble("DZ"));
            var attachment = new Attachment(stack, tag.getBoolean("Recoverable"), contact, direction);
            if (attachment.valid()) {
                attachments.add(attachment);
            }
        }
        ((Holder) item).dropz$setArrows(attachments.isEmpty() ? null : attachments);
    }
}
