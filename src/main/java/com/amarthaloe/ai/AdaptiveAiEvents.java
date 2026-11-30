package com.amarthaloe.ai;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;
import java.util.Set;

@EventBusSubscriber(modid = "amarthaloe", bus = EventBusSubscriber.Bus.GAME)
public class AdaptiveAiEvents {

    private static final String TAG_BUFFED = "amarthaloe_ai_buffed";
    private static int ambushCheckTicks = 0;

    // Строгий фильтр: только ванильные враждебные мобы (без боссов и модовых мобов)
    public static boolean isEligibleVanillaMob(Entity entity) {
        if (!(entity instanceof Monster mob)) return false;
        EntityType<?> type = mob.getType();
        if (type == EntityType.WITHER || type == EntityType.ENDER_DRAGON || type == EntityType.WARDEN) return false;
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return key != null && "minecraft".equals(key.getNamespace());
    }

    public static boolean isRangedMob(Monster mob) {
        return mob instanceof AbstractSkeleton || mob instanceof Pillager;
    }

    private static void applyBaselineBuff(Monster mob) {
        CompoundTag data = mob.getPersistentData();
        if (data.getBoolean(TAG_BUFFED) || NemesisManager.isNemesis(mob)) return;
        data.putBoolean(TAG_BUFFED, true);

        if (mob.getAttribute(Attributes.MAX_HEALTH) != null) {
            double hp = mob.getAttribute(Attributes.MAX_HEALTH).getBaseValue() * 1.35;
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp);
            mob.setHealth((float) hp);
        }
        if (mob.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
            double dmg = mob.getAttribute(Attributes.ATTACK_DAMAGE).getBaseValue() * 1.30;
            mob.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(dmg);
        }
        if (mob.getAttribute(Attributes.MOVEMENT_SPEED) != null) {
            double spd = mob.getAttribute(Attributes.MOVEMENT_SPEED).getBaseValue() * 1.12;
            mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(Math.min(0.36, spd));
        }
        if (mob.getAttribute(Attributes.FOLLOW_RANGE) != null) {
            double range = Math.max(32.0, mob.getAttribute(Attributes.FOLLOW_RANGE).getBaseValue());
            mob.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(range);
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;

        // 1. Стрельба на упреждение для ванильных стрелков
        if (event.getEntity() instanceof AbstractArrow arrow && arrow.getOwner() instanceof Monster shooter) {
            if (isEligibleVanillaMob(shooter) && shooter.getTarget() instanceof ServerPlayer target) {
                Vec3 targetVel = target.getDeltaMovement();
                double dist = shooter.distanceTo(target);
                double flightTime = Math.min(25.0, dist / 1.7);
                Vec3 predicted = target.position().add(targetVel.scale(flightTime * 0.75));
                Vec3 dir = predicted.add(0, target.getBbHeight() * 0.5, 0).subtract(arrow.position()).normalize();
                double speed = Math.max(1.6, arrow.getDeltaMovement().length());
                arrow.setDeltaMovement(dir.scale(speed));
            }
            return;
        }

        // 2. Усиление и инъекция адаптивного ИИ
        if (isEligibleVanillaMob(event.getEntity())) {
            Monster mob = (Monster) event.getEntity();
            applyBaselineBuff(mob);
            mob.goalSelector.addGoal(3, new AdaptiveCombatGoal(mob));
        }
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide()) return;

        // Игрок блокирует удар щитом -> записываем профиль + шанс сбить щит
        if (event.getEntity() instanceof ServerPlayer sp && sp.isBlocking()) {
            PlayerCombatProfile.recordShieldBlock(sp.getUUID());
            if (event.getSource().getEntity() instanceof Monster attacker && isEligibleVanillaMob(attacker)
                    && !event.getSource().is(DamageTypeTags.IS_PROJECTILE)) {
                float breakChance = NemesisManager.isNemesis(attacker) ? 0.65f : 0.35f;
                if (sp.level().random.nextFloat() < breakChance) {
                    sp.getCooldowns().addCooldown(Items.SHIELD, 50);
                    sp.stopUsingItem();
                    sp.level().playSound(null, sp.blockPosition(), SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 0.9f, 1.0f);
                }
            }
            return;
        }

        // Игрок наносит урон мобу
        if (event.getEntity() instanceof Monster mob && isEligibleVanillaMob(mob)
                && event.getSource().getEntity() instanceof ServerPlayer attacker) {

            boolean isProj = event.getSource().is(DamageTypeTags.IS_PROJECTILE);
            boolean isFire = event.getSource().is(DamageTypeTags.IS_FIRE);
            PlayerCombatProfile.recordHit(attacker.getUUID(), isProj, isFire, event.getAmount());

            // Оповещаем отряд в радиусе 24 блоков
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
                    attacker.hurt(mob.damageSources().thorns(mob), 2.5f + NemesisManager.getLevel(mob) * 0.6f);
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

        // 2. Игрок убил Немезиду -> 25% шанс «обмануть смерть»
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
        if (ambushCheckTicks % 400 != 0) return;

        NemesisStorage storage = NemesisStorage.get(event.getServer());
        for (ServerPlayer sp : event.getServer().getPlayerList().getPlayers()) {
            if (sp.isCreative() || sp.isSpectator()) continue;
            if (sp.level().isDay() && sp.level().random.nextFloat() < 0.7f) continue;

            NemesisStorage.NemesisRecord ready = storage.popReadyAmbush(sp.getStringUUID(), sp.level().getGameTime());
            if (ready != null) {
                NemesisManager.spawnReturningNemesis(sp, ready);
            }
        }
    }

    private static void alertSquad(Monster source, ServerPlayer target) {
        AABB box = source.getBoundingBox().inflate(24.0);
        List<Monster> allies = source.level().getEntitiesOfClass(Monster.class, box, m -> m != source && isEligibleVanillaMob(m));
        for (Monster ally : allies) {
            if (ally.getTarget() == null) {
                ally.setTarget(target);
            }
        }
    }

    // Единая неблокирующая цель адаптивного боя (не вызывает зависаний!)
    private static class AdaptiveCombatGoal extends Goal {
        private final Monster mob;
        private int flankSide;
        private int lungeCooldown = 40;
        private int tacticalCooldown = 0;

        AdaptiveCombatGoal(Monster mob) {
            this.mob = mob;
            this.flankSide = (mob.getId() % 2 == 0) ? 1 : -1;
        }

        @Override
        public boolean canUse() {
            return mob.getTarget() instanceof ServerPlayer && mob.isAlive();
        }

        @Override
        public void tick() {
            if (!(mob.getTarget() instanceof ServerPlayer sp)) return;

            if (lungeCooldown > 0) lungeCooldown--;
            if (tacticalCooldown > 0) tacticalCooldown--;

            double dist = mob.distanceTo(sp);

            // 1. Скрытность: молчим, пока подкрадываемся за спиной игрока
            Vec3 playerLook = sp.getLookAngle().normalize();
            Vec3 toMob = mob.position().subtract(sp.position()).normalize();
            boolean behindPlayer = playerLook.dot(toMob) < -0.15;
            mob.setSilent(behindPlayer && dist > 3.2);

            // 2. Побег раненой Немезиды, если смогла оторваться
            float hpRatio = mob.getHealth() / mob.getMaxHealth();
            if (NemesisManager.isNemesis(mob) && hpRatio < 0.30f && dist > 20.0 && mob.level() instanceof ServerLevel sl) {
                NemesisManager.archiveForReturn(mob, sl, sp.getStringUUID(), 1);
                sp.sendSystemMessage(Component.literal("§4☠ [Немезида] §c" + mob.getPersistentData().getString(NemesisManager.TAG_BASE_NAME) + " §fскрылся в тенях, запомнив ваш стиль боя!"));
                mob.discard();
                return;
            }

            if (tacticalCooldown > 0) return;
            tacticalCooldown = 14; // Пересчет раз в 0.7 сек — без нагрузки и дерганий

            // Оповещаем ближайших союзников в бою
            if (mob.tickCount % 60 == 0) {
                alertSquad(mob, sp);
            }

            PlayerCombatProfile.Stats prof = PlayerCombatProfile.get(sp.getUUID());
            boolean ranged = isRangedMob(mob);

            // 3. Поведение стрелков: кайт (разрыв дистанции), если игрок подошел близко
            if (ranged) {
                if (dist < 6.5) {
                    Vec3 away = DefaultRandomPos.getPosAway(mob, 12, 4, sp.position());
                    if (away != null) {
                        mob.getNavigation().moveTo(away.x, away.y, away.z, 1.3);
                    }
                }
                return;
            }

            // 4. Тактическое отступление раненого ближника к союзникам (только если есть куда бежать)
            if (hpRatio < 0.28f && prof.prefersMelee() && !(mob instanceof Creeper)) {
                List<Monster> allies = mob.level().getEntitiesOfClass(Monster.class, mob.getBoundingBox().inflate(20.0),
                        m -> m != mob && m.getHealth() / m.getMaxHealth() > 0.65f);
                if (!allies.isEmpty()) {
                    Vec3 allyPos = allies.get(0).position();
                    mob.getNavigation().moveTo(allyPos.x, allyPos.y, allyPos.z, 1.3);
                    return;
                }
                Vec3 safeAway = DefaultRandomPos.getPosAway(mob, 12, 4, sp.position());
                if (safeAway != null && dist < 10.0) {
                    mob.getNavigation().moveTo(safeAway.x, safeAway.y, safeAway.z, 1.25);
                    return;
                }
            }

            // 5. Рывок-прыжок (Lunge) на средней дистанции, чтобы не давать игроку кайтить
            if (lungeCooldown <= 0 && mob.onGround() && dist >= 4.0 && dist <= 7.5 && !(mob instanceof Creeper)) {
                Vec3 dir = sp.position().subtract(mob.position()).normalize();
                double power = NemesisManager.isNemesis(mob) ? 0.62 : 0.48;
                mob.setDeltaMovement(dir.x * power, 0.32, dir.z * power);
                lungeCooldown = NemesisManager.isNemesis(mob) ? 55 : 85;
                return;
            }

            // 6. Зигзаг-раш против лучников или обход с фланга (только на дистанции > 3.8, чтобы не мешать удару!)
            if (dist > 3.8 && dist < 18.0) {
                if (sp.isUsingItem() || prof.prefersRanged()) {
                    flankSide = -flankSide;
                    Vec3 toPlayer = sp.position().subtract(mob.position()).normalize();
                    Vec3 side = new Vec3(-toPlayer.z, 0, toPlayer.x).scale(flankSide * 2.5);
                    Vec3 zig = sp.position().add(side);
                    mob.getNavigation().moveTo(zig.x, zig.y, zig.z, 1.35);
                } else if (sp.isBlocking() || mob.getId() % 3 != 0) {
                    Vec3 sideVec = new Vec3(-playerLook.z, 0, playerLook.x).scale(flankSide * 3.0);
                    Vec3 targetPos = sp.position().add(sideVec);
                    mob.getNavigation().moveTo(targetPos.x, targetPos.y, targetPos.z, 1.22);
                }
            }
        }

        @Override
        public void stop() {
            mob.setSilent(false);
        }
    }
}
