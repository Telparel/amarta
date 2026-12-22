package com.amarthaloe.hunt;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = "amarthaloe", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class HuntClientEvents {

    // Клавиша '.' / '>' (в русской раскладке 'Ю')
    public static final KeyMapping OPEN_HUNT_KEY = new KeyMapping(
            "Меню Охоты",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_PERIOD,
            "Амарталоэ"
    );

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(OPEN_HUNT_KEY);
    }

    @EventBusSubscriber(modid = "amarthaloe", bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static class GameEvents {
        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            while (OPEN_HUNT_KEY.consumeClick()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null && mc.screen == null) {
                    PacketDistributor.sendToServer(new HuntNetworking.HuntActionPayload("REQ_SYNC", "", ""));
                    mc.setScreen(new HuntScreen());
                }
            }
        }
    }
}
