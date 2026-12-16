package dev.lazurite.dropz;

import dev.lazurite.dropz.physics.ShapeGenerator;
import dev.lazurite.dropz.pickup.ClientPickup;
import dev.lazurite.dropz.throwing.ClientThrowing;
import dev.lazurite.dropz.util.ClientConfig;
import dev.lazurite.rayon.impl.Rayon;
import dev.lazurite.rayon.impl.model.ClientModelCapture;
import net.minecraft.client.Minecraft;

final class DropzClient {
    private DropzClient() {}

    static void initialize() {
        ShapeGenerator.setClientCapture(ClientModelCapture::captureGroundItem);
        ClientConfig.read();
        ClientThrowing.register();
        ClientPickup.register();
    }

    static boolean serverSupportsDropz() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(Dropz.Capability.TYPE) && Rayon.serverHasRayon();
    }
}

