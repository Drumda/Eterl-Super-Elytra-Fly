package dev.eterl.client.modules;

import dev.eterl.client.Loader;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import meteordevelopment.meteorclient.events.entity.player.PlayerMoveEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.PlaySoundEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.player.ChestSwap;
import meteordevelopment.meteorclient.systems.modules.world.Timer;
import meteordevelopment.meteorclient.utils.misc.input.Input;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.network.HashedPatchMap;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class ESuperElytraFly extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> bounce = sgGeneral.add(new BoolSetting.Builder()
        .name("bounce")
        .description("Automatically does bounce elytra fly.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> maxSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-speed")
        .description("Hard cap in blocks per second. Speed will never be allowed to exceed this, which keeps you below most server limits.")
        .defaultValue(300.0)
        .range(20.0, 600.0)
        .sliderRange(20.0, 600.0)
        .visible(this.bounce::get)
        .build()
    );

    private final Setting<Boolean> dontGoIntoUnloadedChunks = sgGeneral.add(new BoolSetting.Builder()
        .name("no-unloaded-chunks")
        .description("Slows you down before flying into unloaded chunks, which is the most common cause of being rubberbanded.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> adaptiveSpeed = sgGeneral.add(new BoolSetting.Builder()
        .name("adaptive-speed")
        .description("Lowers the speed cap automatically when the server rubberbands you, then recovers slowly.")
        .defaultValue(true)
        .visible(this.bounce::get)
        .build()
    );

    private final Setting<Double> bounceBoost = sgGeneral.add(new DoubleSetting.Builder()
        .name("bounce-boost")
        .description("Multiplies horizontal speed every tick while gliding, letting you pass the vanilla 108.8 bps cap. Higher values are more likely to be rubberbanded.")
        .defaultValue(1.015)
        .range(1.0, 1.1)
        .sliderRange(1.0, 1.1)
        .visible(this.bounce::get)
        .build()
    );

    private final Setting<Integer> restartDelay = sgGeneral.add(new IntSetting.Builder()
        .name("restart-delay")
        .description("Ticks to wait before restarting the elytra after being rubberbanded.")
        .defaultValue(5)
        .range(0, 20)
        .sliderRange(0, 20)
        .visible(this.bounce::get)
        .build()
    );

    private final Setting<Boolean> lockPitch = sgGeneral.add(new BoolSetting.Builder()
        .name("lock-pitch")
        .description("Whether to lock your pitch when bounce is enabled.")
        .defaultValue(false)
        .visible(this.bounce::get)
        .build()
    );

    private final Setting<Double> pitch = sgGeneral.add(new DoubleSetting.Builder()
        .name("pitch")
        .description("The pitch to set when bounce is enabled.")
        .defaultValue(90.0)
        .sliderRange(-90.0, 90.0)
        .visible(() -> this.bounce.get() && this.lockPitch.get())
        .build()
    );

    private final Setting<Boolean> lockYaw = sgGeneral.add(new BoolSetting.Builder()
        .name("lock-yaw")
        .description("Whether to lock your yaw when bounce is enabled.")
        .defaultValue(false)
        .visible(this.bounce::get)
        .build()
    );

    private final Setting<Boolean> smartRotation = sgGeneral.add(new BoolSetting.Builder()
        .name("smart-rotation")
        .description("Snaps your yaw to the nearest of the 8 directions (N, S, E, W, NE, NW, SE, SW) while flying.")
        .defaultValue(false)
        .visible(this.bounce::get)
        .build()
    );

    private final Setting<Boolean> useCustomYaw = sgGeneral.add(new BoolSetting.Builder()
        .name("use-custom-yaw")
        .description("Enable this if you want to use a yaw that is not a factor of 45.")
        .defaultValue(false)
        .visible(this.bounce::get)
        .build()
    );

    private final Setting<Double> yaw = sgGeneral.add(new DoubleSetting.Builder()
        .name("yaw")
        .description("The yaw to set when bounce is enabled. It is auto set to the closest 45 degree angle to you unless use-custom-yaw is enabled.")
        .defaultValue(0.0)
        .sliderRange(0.0, 359.0)
        .visible(() -> this.bounce.get() && this.useCustomYaw.get())
        .build()
    );

    private final Setting<Boolean> fakeFly = sgGeneral.add(new BoolSetting.Builder()
        .name("chestplate-fakefly")
        .description("Lets you fly using a chestplate to use almost 0 elytra durability. Must have elytra in hotbar.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> toggleElytra = sgGeneral.add(new BoolSetting.Builder()
        .name("toggle-elytra")
        .description("Equips an elytra on activate, and a chestplate on deactivate.")
        .defaultValue(false)
        .visible(() -> !this.fakeFly.get())
        .build()
    );

    private boolean startSprinting;
    private boolean elytraToggled;
    private Vec3 lastPos;
    private boolean rubberbanded;
    private int restartTicks;
    private double adaptiveBoost = 1.0;
    private int calmTicks;
    private double currentSpeedBps;
    private boolean chunkWarned;
    private boolean rubberbandNotified;

    public ESuperElytraFly() {
        super(Loader.ETERL_CATEGORY, "E Super Elytra Fly", "Powered by omsent");
    }

    @Override
    public void onActivate() {
        if (mc.player == null || mc.player.getAbilities().mayfly) {
            return;
        }
        startSprinting = mc.player.isSprinting();
        elytraToggled = false;
        lastPos = mc.player.position();
        rubberbanded = false;
        restartTicks = 0;
        adaptiveBoost = 1.0;
        calmTicks = 0;
        currentSpeedBps = 0.0;
        chunkWarned = false;
        rubberbandNotified = false;
        if (bounce.get() && !useCustomYaw.get() && mc.player.position().multiply(1.0, 0.0, 1.0).length() >= 100.0) {
            yaw.set(nearestAxisAngle(mc.player.getYRot()));
        }
        if (!(fakeFly.get() || mc.player.getItemBySlot(EquipmentSlot.CHEST).getItem() == Items.ELYTRA || toggleElytra.get() || InvUtils.findInHotbar(Items.ELYTRA).found())) {
            ChatUtils.info("No elytra equipped and none found in hotbar.");
        }
    }

    @Override
    public void onDeactivate() {
        if (mc.player == null) {
            return;
        }
        setPressed(mc.options.keyJump, false);
        setPressed(mc.options.keyUp, false);
        mc.player.setSprinting(startSprinting);
        if (toggleElytra.get() && !fakeFly.get() && !mc.player.getItemBySlot(EquipmentSlot.CHEST).getItem().toString().contains("chestplate")) {
            Modules.get().get(ChestSwap.class).swap();
        }
    }

    private void setPressed(KeyMapping key, boolean pressed) {
        key.setDown(pressed);
        Input.setKeyState(key, pressed);
    }

    @EventHandler
    private void onPlayerMove(PlayerMoveEvent event) {
        if (mc.player == null || event.type != MoverType.SELF || !flyingEnabled() || !bounce.get()) {
            return;
        }
        if (lastPos != null) {
            double speedBps;
            currentSpeedBps = speedBps = mc.player.position().subtract(lastPos).multiply(20.0, 0.0, 20.0).length();
            Timer timer = Modules.get().get(Timer.class);
            if (timer.isActive()) {
                speedBps *= timer.getMultiplier();
            }
            if (mc.player.isFallFlying() && speedBps < maxSpeed.get()) {
                Vec3 velocity = mc.player.getDeltaMovement();
                double horizontal = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
                if (horizontal > 0.05) {
                    double maxPerTick = maxSpeed.get() / 20.0;
                    double newHorizontal = Math.min(maxPerTick, horizontal * effectiveBoost());
                    double scale = newHorizontal / horizontal;
                    mc.player.setDeltaMovement(velocity.x * scale, velocity.y, velocity.z * scale);
                }
            }
        }
        lastPos = mc.player.position();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Vec3 velocity;
        if (mc.player == null || mc.player.getAbilities().mayfly) {
            return;
        }
        if (toggleElytra.get() && !fakeFly.get() && !elytraToggled) {
            if (mc.player.getItemBySlot(EquipmentSlot.CHEST).getItem() != Items.ELYTRA) {
                Modules.get().get(ChestSwap.class).swap();
            } else {
                elytraToggled = true;
            }
        }
        if (flyingEnabled()) {
            mc.player.setSprinting(true);
        }
        if (flyingEnabled()) {
            tickAdaptiveSpeed();
            if (bounce.get()) {
                tickRubberbandRecovery();
            }
        }
        if (bounce.get() && flyingEnabled()) {
            if (dontGoIntoUnloadedChunks.get() && !aheadChunkLoaded()) {
                velocity = mc.player.getDeltaMovement();
                mc.player.setDeltaMovement(velocity.x * 0.5, velocity.y, velocity.z * 0.5);
                if (!chunkWarned) {
                    chunkWarned = true;
                    ChatUtils.warning("Slowdown: unloaded chunk ahead.");
                }
            } else {
                chunkWarned = false;
            }
            if (!fakeFly.get()) {
                setPressed(mc.options.keyJump, true);
                setPressed(mc.options.keyUp, true);
            }
            if (smartRotation.get()) {
                float snappedYaw = (float) nearestAxisAngle(mc.player.getYRot());
                if (Math.abs(mc.player.getYRot() - snappedYaw) > 0.05f) {
                    mc.player.setYRot(snappedYaw);
                }
            } else if (lockYaw.get()) {
                mc.player.setYRot(yaw.get().floatValue());
            }
            if (lockPitch.get()) {
                mc.player.setXRot(pitch.get().floatValue());
            }
        }
        if (flyingEnabled()) {
            if (fakeFly.get()) {
                doGrimEflyStuff();
            } else if (!mc.player.onGround() && !mc.player.isFallFlying()) {
                mc.player.startFallFlying();
                sendStartFlyingPacket();
            }
        }
    }

    private boolean flyingEnabled() {
        return isActive() && mc.player != null && (fakeFly.get() || mc.player.getItemBySlot(EquipmentSlot.CHEST).getItem() == Items.ELYTRA);
    }

    private double effectiveBoost() {
        return 1.0 + (bounceBoost.get() - 1.0) * adaptiveBoost;
    }

    private boolean aheadChunkLoaded() {
        if (mc.level == null || mc.player == null) {
            return true;
        }
        Vec3 velocity = mc.player.getDeltaMovement();
        Vec3 ahead = mc.player.position().add(velocity.scale(2.0));
        ChunkPos chunkPos = ChunkPos.containing(BlockPos.containing(ahead));
        return mc.level.hasChunk(chunkPos.x(), chunkPos.z());
    }

    private void tickAdaptiveSpeed() {
        if (!adaptiveSpeed.get()) {
            adaptiveBoost = 1.0;
            return;
        }
        if (rubberbanded) {
            return;
        }
        if (++calmTicks >= 80) {
            calmTicks = 0;
            if (adaptiveBoost < 1.0) {
                adaptiveBoost = Math.min(1.0, adaptiveBoost + 0.05);
            }
        }
    }

    private void tickRubberbandRecovery() {
        if (!rubberbanded) {
            return;
        }
        if (restartTicks > 0) {
            restartTicks--;
            return;
        }
        if (mc.player.onGround()) {
            mc.player.jumpFromGround();
            return;
        }
        if (!mc.player.isFallFlying()) {
            recastElytra();
        }
        rubberbanded = false;
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (!(mc.player != null && isActive() && bounce.get() && flyingEnabled())) {
            return;
        }
        if (!(event.packet instanceof ClientboundPlayerPositionPacket)) {
            return;
        }
        rubberbanded = true;
        restartTicks = restartDelay.get();
        calmTicks = 0;
        if (adaptiveSpeed.get()) {
            adaptiveBoost = Math.max(0.0, adaptiveBoost - 0.15);
        }
        if (!rubberbandNotified) {
            rubberbandNotified = true;
            ChatUtils.warning(String.format("Rubberbanded. Boost scaled to %.2f.", effectiveBoost()));
        }
    }

    public boolean shouldRecastOnLand() {
        return isActive() && bounce.get() && !fakeFly.get() && flyingEnabled() && mc.player != null && !mc.player.onGround();
    }

    public boolean recastElytra() {
        if (mc.player == null || mc.player.onGround()) {
            return false;
        }
        sendStartFlyingPacket();
        return true;
    }

    private double nearestAxisAngle(double angle) {
        double snapped = Math.round(angle / 45.0) * 45.0;
        return (snapped % 360.0 + 360.0) % 360.0;
    }

    private void doGrimEflyStuff() {
        FindItemResult itemResult = InvUtils.findInHotbar(Items.ELYTRA);
        if (!itemResult.found()) {
            return;
        }
        swapToItem(itemResult.slot());
        sendStartFlyingPacket();
        if (bounce.get() && mc.player.onGround()) {
            mc.player.jumpFromGround();
        }
        swapToItem(itemResult.slot());
    }

    @EventHandler
    private void onPlaySound(PlaySoundEvent event) {
        if (!fakeFly.get()) {
            return;
        }
        List<Identifier> armorEquipSounds = List.of(
            Identifier.parse("minecraft:item.armor.equip_generic"),
            Identifier.parse("minecraft:item.armor.equip_netherite"),
            Identifier.parse("minecraft:item.armor.equip_elytra"),
            Identifier.parse("minecraft:item.armor.equip_diamond"),
            Identifier.parse("minecraft:item.armor.equip_gold"),
            Identifier.parse("minecraft:item.armor.equip_iron"),
            Identifier.parse("minecraft:item.armor.equip_chain"),
            Identifier.parse("minecraft:item.armor.equip_leather"),
            Identifier.parse("minecraft:item.elytra.flying")
        );
        for (Identifier identifier : armorEquipSounds) {
            if (!identifier.equals(event.sound.getIdentifier())) continue;
            event.cancel();
            break;
        }
    }

    private void swapToItem(int slot) {
        ItemStack chestItem = mc.player.getInventory().getItem(38);
        ItemStack hotbarSwapItem = mc.player.getInventory().getItem(slot);
        Int2ObjectOpenHashMap<ItemStack> changedSlots = new Int2ObjectOpenHashMap<>();
        changedSlots.put(6, hotbarSwapItem);
        changedSlots.put(slot + 36, chestItem);
        sendSwapPacket(changedSlots, slot);
    }

    private void sendStartFlyingPacket() {
        if (mc.player == null) {
            return;
        }
        mc.player.connection.send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
    }

    private void sendSwapPacket(Int2ObjectMap<ItemStack> changedSlots, int buttonNum) {
        HashedPatchMap.HashGenerator hashGenerator = mc.player.connection.decoratedHashOpsGenenerator();
        Int2ObjectMap<HashedStack> hashedSlots = new Int2ObjectOpenHashMap<>();
        for (Int2ObjectMap.Entry<ItemStack> entry : changedSlots.int2ObjectEntrySet()) {
            hashedSlots.put(entry.getIntKey(), HashedStack.create(entry.getValue(), hashGenerator));
        }
        int containerId = mc.player.containerMenu.containerId;
        int stateId = mc.player.containerMenu.getStateId();
        mc.player.connection.send(new ServerboundContainerClickPacket(containerId, stateId, (short) 6, (byte) buttonNum, ContainerInput.SWAP, hashedSlots, HashedStack.EMPTY));
    }
}
