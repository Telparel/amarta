package com.amarthaloe.rp;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

@EventBusSubscriber(modid = "amarthaloe", bus = EventBusSubscriber.Bus.GAME)
public class OocEvents {

    private static final String TEAM_NAME = "amarthaloe_ooc";
    private static final String TAG_OOC = "amarthaloe_is_ooc";
    private static final String TAG_PREV_TEAM = "amarthaloe_ooc_prev_team";

    public static boolean isOoc(ServerPlayer player) {
        return player.getPersistentData().getBoolean(TAG_OOC);
    }

    public static void toggleOoc(ServerPlayer sp) {
        boolean next = !isOoc(sp);
        sp.getPersistentData().putBoolean(TAG_OOC, next);

        if (next) {
            applyOocTeam(sp);
            sp.sendSystemMessage(Component.literal("§8[§7OOC§8] §7Внеролевой режим §fвключён§7. Введите §f/ooc§7, чтобы вернуться в РП."));
        } else {
            removeOocTeam(sp);
            sp.sendSystemMessage(Component.literal("§6[RP] §aВнеролевой режим выключен — вы снова в игре."));
        }

        sp.refreshDisplayName();
        sp.refreshTabListName();
    }

    private static void applyOocTeam(ServerPlayer sp) {
        ServerScoreboard sb = sp.server.getScoreboard();
        String entry = sp.getScoreboardName();

        PlayerTeam current = sb.getPlayersTeam(entry);
        if (current != null && !TEAM_NAME.equals(current.getName())) {
            sp.getPersistentData().putString(TAG_PREV_TEAM, current.getName());
        }

        PlayerTeam oocTeam = sb.getPlayerTeam(TEAM_NAME);
        if (oocTeam == null) {
            oocTeam = sb.addPlayerTeam(TEAM_NAME);
            oocTeam.setPlayerPrefix(Component.literal("§8[§7OOC§8] "));
            oocTeam.setColor(ChatFormatting.GRAY);
            oocTeam.setSeeFriendlyInvisibles(false);
            oocTeam.setAllowFriendlyFire(true);
        }

        sb.addPlayerToTeam(entry, oocTeam);
    }

    private static void removeOocTeam(ServerPlayer sp) {
        ServerScoreboard sb = sp.server.getScoreboard();
        String entry = sp.getScoreboardName();

        PlayerTeam current = sb.getPlayersTeam(entry);
        if (current != null && TEAM_NAME.equals(current.getName())) {
            sb.removePlayerFromTeam(entry, current);
        }

        String prevName = sp.getPersistentData().getString(TAG_PREV_TEAM);
        if (!prevName.isEmpty()) {
            PlayerTeam prev = sb.getPlayerTeam(prevName);
            if (prev != null) {
                sb.addPlayerToTeam(entry, prev);
            }
            sp.getPersistentData().remove(TAG_PREV_TEAM);
        }
    }

    private static boolean isInOocTeam(ServerPlayer sp) {
        PlayerTeam current = sp.server.getScoreboard().getPlayersTeam(sp.getScoreboardName());
        return current != null && TEAM_NAME.equals(current.getName());
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("ooc")
                        .requires(src -> src.getEntity() instanceof ServerPlayer)
                        .executes(ctx -> {
                            toggleOoc((ServerPlayer) ctx.getSource().getEntity());
                            return 1;
                        })
        );
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onServerChat(ServerChatEvent event) {
        ServerPlayer sp = event.getPlayer();
        if (!isOoc(sp)) return;

        // Префикс [OOC] перед ником уже добавляется через команду Scoreboard
        Component styled = event.getMessage().copy().withStyle(ChatFormatting.GRAY);
        event.setMessage(styled);
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;

        if (isOoc(sp)) {
            applyOocTeam(sp);
            sp.refreshDisplayName();
            sp.refreshTabListName();
            sp.sendSystemMessage(Component.literal("§8[§7OOC§8] §7Напоминание: вы всё ещё во внеролевом режиме (§f/ooc§7, чтобы выйти)."));
        } else if (isInOocTeam(sp)) {
            removeOocTeam(sp);
            sp.refreshDisplayName();
            sp.refreshTabListName();
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        CompoundTag oldData = event.getOriginal().getPersistentData();
        CompoundTag newData = event.getEntity().getPersistentData();

        if (oldData.getBoolean(TAG_OOC)) {
            newData.putBoolean(TAG_OOC, true);
            String prev = oldData.getString(TAG_PREV_TEAM);
            if (!prev.isEmpty()) {
                newData.putString(TAG_PREV_TEAM, prev);
            }
            if (event.getEntity() instanceof ServerPlayer sp) {
                applyOocTeam(sp);
            }
        }
    }
}
