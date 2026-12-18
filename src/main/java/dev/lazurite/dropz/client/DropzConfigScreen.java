package dev.lazurite.dropz.client;

import dev.lazurite.dropz.network.DropzNetwork;
import dev.lazurite.dropz.pickup.PickupMode;
import dev.lazurite.dropz.util.ClientConfig;
import dev.lazurite.dropz.util.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

public final class DropzConfigScreen extends Screen {
    private final Screen parent;
    private final boolean editGameplay;
    private Page page = Page.THROWING;

    private float normalStrength;
    private boolean sneakingThrows;
    private boolean chargedThrowing;
    private int chargeInterval;
    private boolean mergeItems;
    private boolean buoyancy;
    private boolean allowPersonalPickup;
    private boolean entityInteractions;
    private boolean projectileInteractions;
    private boolean specialItemPhysics;
    private boolean itemStatusEffects;
    private boolean interception;
    private boolean redstone;
    private boolean variableMass;
    private boolean waterMass;
    private boolean lavaMass;
    private boolean knockback;
    private boolean punching;
    private boolean leashing;
    private boolean dispensing;
    private float slowMotionSpeed;
    private float dispenserStrength;

    private boolean showCharge;
    private boolean chargeSounds;
    private PickupMode pickupMode;
    private boolean saveFailed;
    private int row;
    private int left;
    private int contentWidth;

    public DropzConfigScreen(Screen parent) {
        super(label("title"));
        this.parent = parent;
        var client = Minecraft.getInstance();
        editGameplay = client.getConnection() == null || client.hasSingleplayerServer();
        var rules = DropzNetwork.serverRules();
        setGameplay(editGameplay || rules == null ? Config.gameplay() : rules);
        setPreferences(ClientConfig.preferences());
    }

    @Override
    protected void init() {
        contentWidth = Math.min(360, width - 32);
        left = (width - contentWidth) / 2;
        int tabWidth = (contentWidth - 4 * (Page.values().length - 1)) / Page.values().length;
        int tabX = left;
        for (var tab : Page.values()) {
            var button = Button.builder(label(tab.id), widget -> {
                page = tab;
                rebuildWidgets();
            }).bounds(tabX, 30, tabWidth, 20).build();
            button.active = page != tab;
            addRenderableWidget(button);
            tabX += tabWidth + 4;
        }
        row = 68;
        switch (page) {
            case THROWING -> throwing();
            case PICKUP -> pickup();
            case PHYSICS -> physics();
            case IMPACTS -> impacts();
            case MOTION -> motion();
            case ACTIONS -> actions();
        }
        int actionWidth = (contentWidth - 8) / 3;
        int footer = height - 29;
        addRenderableWidget(Button.builder(label("reset"), button -> resetPage()).bounds(left, footer, actionWidth, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(left + actionWidth + 4, footer, actionWidth, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> save())
                .bounds(left + 2 * (actionWidth + 4), footer, actionWidth, 20).build());
    }

    private void throwing() {
        boolean canCharge = sneakingThrows && chargedThrowing;
        slider("normal_strength", normalStrength, Config.MIN_DROP_STRENGTH, Config.MAX_DROP_STRENGTH,
                value -> String.format(Locale.ROOT, "%.2f×", value), value -> normalStrength = (float) Math.round(value * 100) / 100, editGameplay);
        toggle("sneaking_throws", sneakingThrows, editGameplay, value -> {
            sneakingThrows = value;
            rebuildWidgets();
        });
        toggle("charged_throwing", chargedThrowing, editGameplay && sneakingThrows, value -> {
            chargedThrowing = value;
            rebuildWidgets();
        });
        slider("charge_interval", chargeInterval, Config.MIN_CHARGE_TICKS, Config.MAX_CHARGE_TICKS,
                value -> String.format(Locale.ROOT, "%.2f s", Math.round(value) / 20d),
                value -> chargeInterval = (int) Math.round(value), editGameplay && canCharge);
        toggle("charge_indicator", showCharge, canCharge, value -> showCharge = value);
        toggle("charge_sounds", chargeSounds, canCharge, value -> chargeSounds = value);
    }

    private void pickup() {
        var button = CycleButton.builder((PickupMode mode) -> label("pickup." + mode.id()))
                .withValues(PickupMode.values()).withInitialValue(pickupMode)
                .withTooltip(mode -> tooltip(switch (mode) {
                    case SNEAK_AND_USE, DISABLED -> "pickup." + mode.id();
                    default -> "pickup_mode";
                }))
                .create(left, nextRow(), contentWidth, 20, label("pickup_mode"), (widget, mode) -> pickupMode = mode);
        button.active = allowPersonalPickup || minecraft.getConnection() == null;
        addRenderableWidget(button);
        toggle("allow_pickup_preferences", allowPersonalPickup, editGameplay, value -> {
            allowPersonalPickup = value;
            rebuildWidgets();
        });
    }

    private void physics() {
        toggle("combine_items", mergeItems, editGameplay, value -> mergeItems = value);
        toggle("buoyancy", buoyancy, editGameplay, value -> buoyancy = value);
        toggle("entity_interactions", entityInteractions, editGameplay, value -> entityInteractions = value);
        toggle("special_item_physics", specialItemPhysics, editGameplay, value -> specialItemPhysics = value);
        toggle("item_status_effects", itemStatusEffects, editGameplay, value -> itemStatusEffects = value);
    }

    private void impacts() {
        toggle("projectile_interactions", projectileInteractions, editGameplay, value -> projectileInteractions = value);
        toggle("projectile_interception", interception, editGameplay, value -> interception = value);
        toggle("redstone_interactions", redstone, editGameplay, value -> redstone = value);
    }

    private void motion() {
        toggle("variable_item_mass", variableMass, editGameplay, value -> variableMass = value);
        toggle("mass_water", waterMass, editGameplay, value -> waterMass = value);
        toggle("mass_lava", lavaMass, editGameplay, value -> lavaMass = value);
        slider("slow_motion_speed", slowMotionSpeed, 0.25, 1, value -> Math.round(value * 100) + "%",
                value -> slowMotionSpeed = Math.round(value * 100) / 100f, editGameplay);
    }

    private void actions() {
        toggle("thrown_knockback", knockback, editGameplay, value -> knockback = value);
        toggle("item_punching", punching, editGameplay, value -> punching = value);
        toggle("item_leashing", leashing, editGameplay, value -> leashing = value);
        toggle("dispenser_launching", dispensing, editGameplay, value -> {
            dispensing = value;
            rebuildWidgets();
        });
        slider("dispenser_strength", dispenserStrength, 0.2, 2.5, value -> String.format(Locale.ROOT, "%.2f", value),
                value -> dispenserStrength = Math.round(value * 100) / 100f, editGameplay && dispensing);
    }

    private void toggle(String key, boolean current, boolean enabled, java.util.function.Consumer<Boolean> onChange) {
        var toggle = CycleButton.onOffBuilder(current).withTooltip(value -> tooltip(key))
                .create(left, nextRow(), contentWidth, 20, label(key), (button, value) -> onChange.accept(value));
        toggle.active = enabled;
        addRenderableWidget(toggle);
    }

    private void slider(String key, double current, double min, double max, DoubleFunction<String> format,
                        DoubleConsumer onChange, boolean enabled) {
        var slider = new AbstractSliderButton(left, nextRow(), contentWidth, 20, CommonComponents.EMPTY, (current - min) / (max - min)) {
            private double actualValue() {
                return min + value * (max - min);
            }

            @Override
            protected void updateMessage() {
                setMessage(Component.translatable("options.generic_value", label(key), format.apply(actualValue())));
            }

            @Override
            protected void applyValue() {
                onChange.accept(actualValue());
            }
        };
        slider.setMessage(Component.translatable("options.generic_value", label(key), format.apply(current)));
        slider.setTooltip(tooltip(key));
        slider.active = enabled;
        addRenderableWidget(slider);
    }

    private int nextRow() {
        int y = row;
        row += 22;
        return y;
    }

    private void resetPage() {
        var gameplay = Config.Gameplay.DEFAULT;
        var preferences = ClientConfig.Preferences.DEFAULT;
        switch (page) {
            case THROWING -> {
                if (editGameplay) {
                    normalStrength = gameplay.normalDropStrength();
                    sneakingThrows = gameplay.enableSneakingThrows();
                    chargedThrowing = gameplay.enableChargedThrowing();
                    chargeInterval = gameplay.chargeTickInterval();
                }
                showCharge = preferences.showChargeIndicator();
                chargeSounds = preferences.playChargeSounds();
            }
            case PICKUP -> {
                if (editGameplay) {
                    allowPersonalPickup = gameplay.allowPersonalPickupModes();
                }
                pickupMode = preferences.pickupMode();
            }
            case PHYSICS -> {
                if (editGameplay) {
                    mergeItems = gameplay.doItemCombination();
                    buoyancy = gameplay.doBuoyancy();
                    entityInteractions = gameplay.enableEntityInteractions();
                    specialItemPhysics = gameplay.specialItemPhysics();
                    itemStatusEffects = gameplay.itemStatusEffects();
                }
            }
            case IMPACTS -> {
                if (editGameplay) {
                    projectileInteractions = gameplay.enableProjectileInteractions();
                    interception = gameplay.projectileInterception();
                    redstone = gameplay.redstoneInteractions();
                }
            }
            case MOTION -> {
                if (editGameplay) resetMotion(Config.Extensions.DEFAULT);
            }
            case ACTIONS -> {
                if (editGameplay) resetActions(Config.Extensions.DEFAULT);
            }
        }
        saveFailed = false;
        rebuildWidgets();
    }

    private void save() {
        if (editGameplay && !Config.save(new Config.Gameplay(normalStrength, sneakingThrows, chargedThrowing, chargeInterval,
                mergeItems, buoyancy, allowPersonalPickup, entityInteractions, projectileInteractions, specialItemPhysics, itemStatusEffects, interception, redstone,
                new Config.Extensions(variableMass, waterMass, lavaMass, slowMotionSpeed, knockback, punching, leashing, dispensing, dispenserStrength)))) {
            saveFailed = true;
            return;
        }
        if (ClientConfig.save(new ClientConfig.Preferences(showCharge, chargeSounds, pickupMode))) {
            onClose();
        } else {
            saveFailed = true;
        }
    }

    private void setGameplay(Config.Gameplay value) {
        normalStrength = value.normalDropStrength();
        sneakingThrows = value.enableSneakingThrows();
        chargedThrowing = value.enableChargedThrowing();
        chargeInterval = value.chargeTickInterval();
        mergeItems = value.doItemCombination();
        buoyancy = value.doBuoyancy();
        allowPersonalPickup = value.allowPersonalPickupModes();
        entityInteractions = value.enableEntityInteractions();
        projectileInteractions = value.enableProjectileInteractions();
        specialItemPhysics = editGameplay ? value.specialItemPhysics() : DropzNetwork.specialItemPhysics();
        itemStatusEffects = editGameplay ? value.itemStatusEffects() : DropzNetwork.itemStatusEffects();
        interception = editGameplay ? value.projectileInterception() : DropzNetwork.projectileInterception();
        redstone = editGameplay ? value.redstoneInteractions() : DropzNetwork.redstoneInteractions();
        var extensions = editGameplay || DropzNetwork.serverRules() == null ? value.extensions() : DropzNetwork.extensionRules();
        resetMotion(extensions);
        resetActions(extensions);
    }

    private void resetMotion(Config.Extensions value) {
        variableMass = value.variableItemMass();
        waterMass = value.massBasedWaterBuoyancy();
        lavaMass = value.massBasedLavaBuoyancy();
        slowMotionSpeed = value.slowMotionSpeed();
    }

    private void resetActions(Config.Extensions value) {
        knockback = value.thrownItemKnockback();
        punching = value.itemPunching();
        leashing = value.itemLeashing();
        dispensing = value.dispenserLaunching();
        dispenserStrength = value.dispenserLaunchStrength();
    }

    private void setPreferences(ClientConfig.Preferences value) {
        showCharge = value.showChargeIndicator();
        chargeSounds = value.playChargeSounds();
        pickupMode = value.pickupMode();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        graphics.drawCenteredString(font, title, width / 2, 14, 0xFFFFFF);
        graphics.drawCenteredString(font, label(saveFailed ? "save_failed" : editGameplay ? "local_scope" : "remote_scope"),
                width / 2, 55, saveFailed ? 0xFF7777 : 0xBEBEBE);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    public static Component label(String key) {
        return Component.translatable("dropz.config." + key);
    }

    private static Tooltip tooltip(String key) {
        return Tooltip.create(label(key + ".tooltip"));
    }

    private enum Page {
        THROWING("throwing"), PICKUP("pickup"), PHYSICS("physics"), IMPACTS("impacts"), MOTION("motion"), ACTIONS("actions");

        private final String id;

        Page(String id) {
            this.id = id;
        }
    }
}
