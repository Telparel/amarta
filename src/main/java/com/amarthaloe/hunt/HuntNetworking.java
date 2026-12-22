package com.amarthaloe.hunt;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

@EventBusSubscriber(modid = "amarthaloe", bus = EventBusSubscriber.Bus.MOD)
public class HuntNetworking {

    public static HuntStorage.HuntProfile CLIENT_PROFILE = new HuntStorage.HuntProfile();
    public static long CLIENT_SYNC_VERSION = 0;

    public record SyncHuntDataPayload(CompoundTag data) implements CustomPacketPayload {
        public static final Type<SyncHuntDataPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath("amarthaloe", "hunt_sync"));

        public static final StreamCodec<ByteBuf, SyncHuntDataPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.COMPOUND_TAG, SyncHuntDataPayload::data,
                SyncHuntDataPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record HuntActionPayload(String action, String arg1, String arg2) implements CustomPacketPayload {
        public static final Type<HuntActionPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath("amarthaloe", "hunt_action"));

        public static final StreamCodec<ByteBuf, HuntActionPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, HuntActionPayload::action,
                ByteBufCodecs.STRING_UTF8, HuntActionPayload::arg1,
                ByteBufCodecs.STRING_UTF8, HuntActionPayload::arg2,
                HuntActionPayload::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(SyncHuntDataPayload.TYPE, SyncHuntDataPayload.STREAM_CODEC, HuntNetworking::handleClientSync);
        registrar.playToServer(HuntActionPayload.TYPE, HuntActionPayload.STREAM_CODEC, HuntNetworking::handleServerAction);
    }

    public static void syncToPlayer(ServerPlayer player) {
        HuntStorage storage = HuntStorage.get(player.server);
        CompoundTag tag = storage.getProfile(player.getUUID()).toTag();
        PacketDistributor.sendToPlayer(player, new SyncHuntDataPayload(tag));
    }

    private static void handleClientSync(SyncHuntDataPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            CLIENT_PROFILE = HuntStorage.HuntProfile.fromTag(payload.data());
            CLIENT_SYNC_VERSION++;
        });
    }

    private static void handleServerAction(HuntActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp)) return;
            HuntStorage storage = HuntStorage.get(sp.server);
            HuntStorage.HuntProfile profile = storage.getProfile(sp.getUUID());

            if ("REQ_SYNC".equals(payload.action())) {
                syncToPlayer(sp);
                return;
            }

            String[] parts = payload.arg1().split(":");
            if (parts.length != 2) return;
            HuntSpecies species = HuntSpecies.byName(parts[0]);
            HuntElement elem = HuntElement.byName(parts[1]);
            if (species == null || elem == null) return;

            if ("CRAFT_ARMOR".equals(payload.action())) {
                EquipmentSlot slot = parseArmorSlot(payload.arg2());
                if (slot == null) return;

                int[] cost = HuntGearFactory.getArmorCost(slot);
                if (profile.consumeMaterials(species, elem, cost[0], cost[1], cost[2], cost[3])) {
                    ItemStack crafted = HuntGearFactory.createArmor(sp.registryAccess(), species, elem, slot);
                    if (!sp.getInventory().add(crafted)) sp.drop(crafted, false);
                    profile.craftsDone++;
                    storage.markUpdated();
                    sp.level().playSound(null, sp.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.8f, 1.15f);
                    sp.sendSystemMessage(Component.literal("§6[Охота] §aВы выковали ").append(crafted.getHoverName()).append("§a!"));
                    syncToPlayer(sp);
                }
            } else if ("CRAFT_WEAPON".equals(payload.action())) {
                int[] cost = HuntGearFactory.getWeaponCost();
                if (profile.consumeMaterials(species, elem, cost[0], cost[1], cost[2], cost[3])) {
                    ItemStack crafted = HuntGearFactory.createWeapon(species, elem);
                    if (!sp.getInventory().add(crafted)) sp.drop(crafted, false);
                    profile.craftsDone++;
                    storage.markUpdated();
                    sp.level().playSound(null, sp.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.9f, 1.0f);
                    sp.sendSystemMessage(Component.literal("§6[Охота] §aВы выковали ").append(crafted.getHoverName()).append("§a!"));
                    syncToPlayer(sp);
                }
            }
        });
    }

    private static EquipmentSlot parseArmorSlot(String s) {
        return switch (s) {
            case "HEAD" -> EquipmentSlot.HEAD;
            case "CHEST" -> EquipmentSlot.CHEST;
            case "LEGS" -> EquipmentSlot.LEGS;
            case "FEET" -> EquipmentSlot.FEET;
            default -> null;
        };
    }
}
