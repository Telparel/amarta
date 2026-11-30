package com.amarthaloe.ai;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

@EventBusSubscriber(modid = "amarthaloe", bus = EventBusSubscriber.Bus.GAME)
public class AdaptiveAiEvents {

    private static int ambushCheckTicks = 0;

    // Строгий фильтр: только ванильные враждебные мобы (без боссов и модовых мобов)
    public static boolean isEligibleVanillaMob(Entity entity) {
        if (!(entity instanceof Monster mob)) return false;
        EntityType<?> type = mob.getType();
        if (type == EntityType.WITHER || type == EntityType.ENDER_DRAGON || type == EntityType.WARDEN) return false;
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return key != null && "minecraft".equals(key.getNamespace());
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;

        // 1. Стрельба на упреждение для ванильных стрелков
        if (event.getEntity() instanceof AbstractArrow arrow && arrow.getOwner() instanceof Monster shooter) {
            if (isEligibleVanillaMob(shooter) && shooter.getTarget() instanceof ServerPlayer target) {
                Vec3 targetVel = target.getDeltaMovement();
                double dist = shooter.distanceTo(target);
                double flightTime = Math.min(25.0, dist / 1.6);
                Vec3 predicted = target.position().add(targetVel.scale(flightTime * 0.65));
                Vec3 dir = predicted.add(0, target.getBbHeight() * 0.5, 0).subtract(arrow.position()).normalize();
                double speed = arrow.getDeltaMovement().length();
                arrow.setDeltaMovement(dir.scale(Math.max(1.4, speed)));
            }
            return;
        }

        // 2. Инъекция адаптивного ИИ в ванильных мобов
        if (isEligibleVanillaMob(event.getEntity())) {
            Monster mob = (Monster) event.getEntity();
            mob.goalSelector.addGoal(1, new TacticalRetreatGoal(mob));
            mob.goalSelector.addGoal(2, new TacticalFlankAndRushGoal(mob));
        }
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide()) return;

        // Игрок заблокировал удар щитом
        if (event.getEntity() instanceof ServerPlayer sp && sp.isBlocking()) {
            PlayerCombatProfile.recordShieldBlock(sp.getUUID());
            return;
        }

        // Игрок наносит урон мобу
        if (event.getEntity() instanceof Monster mob && isEligibleVanillaMob(mob)
                && event.getSource().getEntity() instanceof ServerPlayer attacker) {

            boolean isProj = event.getSource().is(DamageTypeTags.IS_PROJECTILE);
            boolean isFire = event.getSource().is(DamageTypeTags.IS_FIRE);
            PlayerCombatProfile.recordHit(attacker.getUUID(), isProj, isFire, event.getAmount());

            // Оповещаем отряд в радиусе 20 блоков
            alertSquad(mob, attacker);

            // Адаптивные сопротивления Немезиды
            if (NemesisManager.isNemesis(mob)) {
                Set<String> traits = NemesisManager.getTraits(mob);
                if (isFire && traits.contains("FIRE_PROOF")) {
                    event.setCanceled(true);
                    return;
                }
                if (isProj && traits.contains("ARROW_PROOF")) {
                    event.setAmount(event.getAmount() * 0.45f);
                }
                if (!isProj && traits.contains("THORNS_MELEE")) {
                    attacker.hurt(mob.damageSources().thorns(mob), 2.0f + NemesisManager.getLevel(mob) * 0.5f);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide()) return;

        // 1. Моб убил игрока -> становится Немезидой или повышает уровень
        if (event.getEntity() instanceof ServerPlayer victim && event.getSource().getEntity() instanceof Monster killer) {
            if (isEligibleVanillaMob(killer)) {
                NemesisManager.promoteOrLevelUp(killer, victim, "одолел вас");
            }
            return;
        }

        // 2. Игрок убил Немезиду -> 25% шанс «обмануть смерть» и вернуться позже ещё сильнее
        if (event.getEntity() instanceof Monster deadMob && NemesisManager.isNemesis(deadMob)
                && event.getSource().getEntity() instanceof ServerPlayer killer) {
            if (deadMob.level() instanceof ServerLevel sl) {
                String name = deadMob.getPersistentData().getString(NemesisManager.TAG_BASE_NAME);
                int lvl = NemesisManager.getLevel(deadMob);
                if (sl.random.nextFloat() < 0.25f) {
                    NemesisManager.archiveForReturn(deadMob, sl, killer.getStringUUID(), 1);
                    killer.sendSystemMessage(Component.literal("§4☠ [Немезида] §eВы повергли §c" + name + " §6[Ур." + lvl + "]§e... но его тело исчезло в тени."));
                } else {
                    killer.sendSystemMessage(Component.literal("§6⚔ [Немезида] §aВы окончательно уничтожили §c" + name + " §6[Ур." + lvl + "]§a!"));
                }
            }
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        ambushCheckTicks++;
        if (ambushCheckTicks % 400 != 0) return; // Проверка раз в 20 секунд

        NemesisStorage storage = NemesisStorage.get(event.getServer());
        for (ServerPlayer sp : event.getServer().getPlayerList().getPlayers()) {
            if (sp.isCreative() || sp.isSpectator()) continue;
            // Засады чаще происходят ночью или вдали от спавна
            if (sp.level().isDay() && sp.level().random.nextFloat() < 0.7f) continue;

            NemesisStorage.NemesisRecord ready = storage.popReadyAmbush(sp.getStringUUID(), sp.level().getGameTime());
            if (ready != null) {
                NemesisManager.spawnReturningNemesis(sp, ready);
            }
        }
    }

    private static void alertSquad(Monster source, ServerPlayer target) {
        AABB box = source.getBoundingBox().inflate(20.0);
        List<Monster> allies = source.level().getEntitiesOfClass(Monster.class, box, m -> m != source && isEligibleVanillaMob(m));
        for (Monster ally : allies) {
            if (ally.getTarget() == null) {
                ally.setTarget(target);
            }
        }
    }

    // --- GOAL 1: ТАКТИЧЕСКОЕ ОТСТУПЛЕНИЕ (ПРИМАНКА К СОЮЗНИКАМ + ПОБЕГ НЕМЕЗИДЫ) ---
    private static class TacticalRetreatGoal extends Goal {
        private final Monster mob;
        private int cooldown = 0;

        TacticalRetreatGoal(Monster mob) {
            this.mob = mob;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (cooldown > 0) {
                cooldown--;
                return false;
            }
            LivingEntity target = mob.getTarget();
            if (!(target instanceof ServerPlayer sp)) return false;
            float hpRatio = mob.getHealth() / mob.getMaxHealth();
            return hpRatio < 0.35f && PlayerCombatProfile.get(sp.getUUID()).prefersMelee();
        }

        @Override
        public void tick() {
            LivingEntity target = mob.getTarget();
            if (!(target instanceof ServerPlayer sp)) return;

            // Если Немезида смогла оторваться на 22+ блока при низком ХП — она сбегает и усиливается
            if (NemesisManager.isNemesis(mob) && mob.distanceTo(sp) > 22.0 && mob.level() instanceof ServerLevel sl) {
                NemesisManager.archiveForReturn(mob, sl, sp.getStringUUID(), 1);
                sp.sendSystemMessage(Component.literal("§4☠ [Немезида] §c" + mob.getPersistentData().getString(NemesisManager.TAG_BASE_NAME) + " §fскрылся в тенях, запомнив ваш стиль боя!"));
                mob.discard();
                return;
            }

            if (mob.tickCount % 12 != 0) return;

            // Ищем ближайшую группу союзников, чтобы заманить туда игрока
            List<Monster> allies = mob.level().getEntitiesOfClass(Monster.class, mob.getBoundingBox().inflate(24.0),
                    m -> m != mob && m.getHealth() / m.getMaxHealth() > 0.6f);

            Vec3 dest;
            if (!allies.isEmpty()) {
                dest = allies.get(0).position();
            } else {
                Vec3 away = mob.position().subtract(sp.position()).normalize().scale(12.0);
                dest = mob.position().add(away);
            }
            mob.getNavigation().moveTo(dest.x, dest.y, dest.z, 1.3);
        }

        @Override
        public void stop() {
            cooldown = 60;
        }
    }

    // --- GOAL 2: СКРЫТНОСТЬ, ФЛАНКИНГ, ОБХОД ЩИТА И ЗИГЗАГ-РАШ ---
    private static class TacticalFlankAndRushGoal extends Goal {
        private final Monster mob;
        private int flankSide;

        TacticalFlankAndRushGoal(Monster mob) {
            this.mob = mob;
            this.flankSide = (mob.getId() % 2 == 0) ? 1 : -1;
        }

        @Override
        public boolean canUse() {
            return mob.getTarget() instanceof ServerPlayer;
        }

        @Override
        public void tick() {
            if (!(mob.getTarget() instanceof ServerPlayer sp)) return;

            // 1. Скрытность: молчим, пока находимся за спиной игрока
            Vec3 playerLook = sp.getLookAngle().normalize();
            Vec3 toMob = mob.position().subtract(sp.position()).normalize();
            boolean behindPlayer = playerLook.dot(toMob) < -0.15;
            mob.setSilent(behindPlayer && mob.distanceTo(sp) > 3.5);

            if (mob.tickCount % 12 != 0) return;

            double dist = mob.distanceTo(sp);
            PlayerCombatProfile.Stats prof = PlayerCombatProfile.get(sp.getUUID());

            // 2. Зигзаг-раш против лучников
            if ((sp.isUsingItem() || prof.prefersRanged()) && dist > 4.5 && dist < 24.0) {
                flankSide = -flankSide;
                Vec3 toPlayer = sp.position().subtract(mob.position()).normalize();
                Vec3 side = new Vec3(-toPlayer.z, 0, toPlayer.x).scale(flankSide * 3.0);
                Vec3 zig = mob.position().add(toPlayer.scale(5.0)).add(side);
                mob.getNavigation().moveTo(zig.x, zig.y, zig.z, 1.35);
                return;
            }

            // 3. Обход с фланга / за спину (если игрок со щитом или рядом есть союзники)
            if (dist > 3.2 && dist < 14.0 && (sp.isBlocking() || mob.getId() % 3 != 0)) {
                Vec3 sideVec = new Vec3(-playerLook.z, 0, playerLook.x).scale(flankSide * 3.5);
                Vec3 backOffset = sp.isBlocking() ? playerLook.scale(-2.5) : Vec3.ZERO;
                Vec3 flankPos = sp.position().add(sideVec).add(backOffset);
                mob.getNavigation().moveTo(flankPos.x, flankPos.y, flankPos.z, 1.2);
            }
        }

        @Override
        public void stop() {
            mob.setSilent(false);
        }
    }
}
