package dev.lazurite.dropz;

import dev.lazurite.dropz.mixin.common.access.ItemEntityAccess;
import dev.lazurite.dropz.network.DropzNetwork;
import dev.lazurite.dropz.pickup.ServerPickup;
import dev.lazurite.dropz.physics.ProjectileInteractions;
import dev.lazurite.dropz.physics.InteractiveImpacts;
import dev.lazurite.dropz.physics.ItemImpacts;
import dev.lazurite.dropz.physics.ItemPhysicsMaterial;
import net.neoforged.neoforge.common.NeoForge;
import dev.lazurite.dropz.throwing.ServerThrowing;
import dev.lazurite.dropz.util.Config;
import dev.lazurite.rayon.api.PhysicsElement;
import dev.lazurite.rayon.api.event.collision.ElementCollisionEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.function.BooleanSupplier;

@Mod(Dropz.MODID)
public final class Dropz {
    public static final String MODID = "dropz";
    public static final Logger LOGGER = LogManager.getLogger("Dropz");
    private static BooleanSupplier clientEnabled = () -> false;

    public Dropz(IEventBus modBus, ModContainer container) {
        Config.read();
        modBus.addListener(DropzNetwork::register);
        DropzNetwork.registerEvents();
        ServerThrowing.register();
        ServerPickup.register();
        ProjectileInteractions.register();
        InteractiveImpacts.register();
        ItemImpacts.register();
        NeoForge.EVENT_BUS.addListener(ItemPhysicsMaterial::onTagsUpdated);
        ElementCollisionEvents.ELEMENT_COLLISION.register(Dropz::onCollision);
        if (FMLEnvironment.dist.isClient()) {
            DropzClient.initialize(container);
            clientEnabled = DropzClient::serverSupportsDropz;
        }
    }

    public static Config.Gameplay rules(Level level) {
        var server = level.isClientSide() ? DropzNetwork.serverRules() : null;
        return server == null ? Config.gameplay() : server;
    }

    public static boolean isEnabled(Level level) {
        return !level.isClientSide() || clientEnabled.getAsBoolean();
    }

    private static void onCollision(PhysicsElement<?> first, PhysicsElement<?> second, float impulse) {
        if (!Config.gameplay().doItemCombination() || !(first.cast() instanceof ItemEntity item)
                || !(second.cast() instanceof ItemEntity other)) {
            return;
        }
        var body = first.getRigidBody();
        if (body == null || !body.getSpace().isServer()) {
            return;
        }
        var space = body.getSpace();
        space.getWorkerThread().getParentExecutor().execute(() -> {
            var firstAccess = (ItemEntityAccess) item;
            var secondAccess = (ItemEntityAccess) other;
            if (Config.gameplay().doItemCombination() && !space.isClosed()
                    && item.level() == space.getLevel() && other.level() == item.level()
                    && firstAccess.invokeIsMergable() && secondAccess.invokeIsMergable()) {
                firstAccess.invokeTryToMerge(other);
            }
        });
    }

    /** Negotiated before play so client item bodies can be created as entities arrive. */
    public enum Capability implements CustomPacketPayload {
        INSTANCE;

        public static final Type<Capability> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MODID, "physics"));
        public static final StreamCodec<FriendlyByteBuf, Capability> CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<Capability> type() {
            return TYPE;
        }
    }
}

