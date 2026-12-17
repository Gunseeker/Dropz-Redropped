package dev.lazurite.dropz;

import dev.lazurite.dropz.client.DropzConfigScreen;
import dev.lazurite.dropz.client.ItemEffectRendering;
import dev.lazurite.dropz.client.EmbeddedArrowRendering;
import dev.lazurite.dropz.physics.ShapeGenerator;
import dev.lazurite.dropz.pickup.ClientPickup;
import dev.lazurite.dropz.throwing.ClientThrowing;
import dev.lazurite.dropz.util.ClientConfig;
import dev.lazurite.rayon.impl.Rayon;
import dev.lazurite.rayon.impl.model.ClientModelCapture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

final class DropzClient {
    private DropzClient() {}

    static void initialize(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> new DropzConfigScreen(parent));
        NeoForge.EVENT_BUS.addListener(DropzClient::addPauseButton);
        NeoForge.EVENT_BUS.addListener(ItemEffectRendering::particles);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) -> EmbeddedArrowRendering.clear());
        ShapeGenerator.setClientCapture(ClientModelCapture::captureGroundItem);
        ClientConfig.read();
        ClientThrowing.register();
        ClientPickup.register();
    }

    private static void addPauseButton(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof PauseScreen pause && pause.getTitle().equals(Component.translatable("menu.game"))) {
            event.addListener(Button.builder(DropzConfigScreen.label("open"),
                    button -> Minecraft.getInstance().setScreen(new DropzConfigScreen(pause)))
                    .bounds(pause.width - 108, 10, 100, 20).build());
        }
    }

    static boolean serverSupportsDropz() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(Dropz.Capability.TYPE) && Rayon.serverHasRayon();
    }
}

