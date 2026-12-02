package com.amarthaloe.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@EventBusSubscriber(modid = "amarthaloe", bus = EventBusSubscriber.Bus.GAME)
public class AdaptiveAiEvents {

    public static final String TAG_LEADER = "amarthaloe_leader";
    private static final String TAG_BUFFED = "amarthaloe_ai_buffed";
    private static final String TAG_PANIC_UNTIL = "amarthaloe_panic_until";

    private record PendingArrowRain(ResourceKey<Level> dim, Vec3 targetPos, long impactTick, int arrowCount, UUID shooterId) {}

    private static final Map<ResourceKey<Level>, Map<BlockPos, Long>> RECENT_BLOCKS = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Map<BlockPos, Long>> TEMP_WEBS = new ConcurrentHashMap<>();
    private static final List<PendingArrowRain> PENDING_RAINS = new ArrayList<>();

    private static int tickCounter = 0;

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

    private static boolean isTorchBlock(Block b) {
        return b == Blocks.TORCH || b == Blocks.WALL_TORCH
                || b == Blocks.SOUL_TORCH || b == Blocks.SOUL_WALL_TORCH
                || b == Blocks.LANTERN || b == Blocks.SOUL_LANTERN;
    }

    @SubscribeEvent
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Player)) return;
        if (event.getLevel() instanceof ServerLevel sl) {
            RECENT_BLOCKS.computeIfAbsent(sl.dimension(), k -> new ConcurrentHashMap<>())
                    .put(event.getPos().immutable(), sl.getGameTime() + 300L);
        }
    }

    private static void applyBaselineBuff(Monster mob) {
        CompoundTag data = mob.getPersistentData();
        if (data.getBoolean(TAG_BUFFED) || NemesisManager.isNemesis(mob)) return;
        data.putBoolean(TAG_BUFFED, true);

        if (mob.getAttribute(Attributes.MOVEMENT_SPEED) != null) {
            double spd = mob.getAttribute(Attributes.MOVEMENT_SPEED).getBaseValue() * 1.12;
            mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(Math.min(0.36, spd));
        }
        if (mob.getAttribute(Attributes.FOLLOW_RANGE) != null) {
            mob.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(32.0);
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;

        if (event.getEntity() instanceof AbstractArrow arrow && arrow.getOwner() instanceof Monster shooter) {
            if (isEligibleVanillaMob(shooter) && shooter.getTarget() instanceof ServerPlayer target) {
                Vec3 targetVel = target.getDeltaMovement();
                double dist = shooter.distanceTo(target);
                double flightTime = Math.min(25.0, dist / 1.75);
                Vec3 predicted = target.position().add(targetVel.scale(flightTime * 0.8));
                Vec3 dir = predicted.add(0, target.getBbHeight() * 0.5, 0).subtract(arrow.position()).normalize();
                double speed = Math.max(1.75, arrow.getDeltaMovement().length());
                arrow.setDeltaMovement(dir.scale(speed));
            }
            return;
        }

        if (isEligibleVanillaMob(event.getEntity())) {
            Monster mob = (Monster) event.getEntity();
            applyBaselineBuff(mob);
            mob.goalSelector.addGoal(3, new AdaptiveCombatGoal(mob));
        }
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide()) return;

        if (event.getEntity() instanceof ServerPlayer sp && event.getSource().getEntity() instanceof Monster attacker && isEligibleVanillaMob(attacker)) {
            boolean isProj = event.getSource().is(DamageTypeTags.IS_PROJECTILE);

            if (sp.isBlocking()) {
                PlayerCombatProfile.recordShieldBlock(sp.getUUID());
                if (!isProj) {
                    float breakChance = NemesisManager.isNemesis(attacker) ? 0.65f : 0.35f;
                    if (sp.level().random.nextFloat() < breakChance) {
                        sp.getCooldowns().addCooldown(Items.SHIELD, 50);
                        sp.stopUsingItem();
                        sp.level().playSound(null, sp.blockPosition(), SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 0.9f, 1.0f);
                    }
                }
                return;
            }

            if (!isProj && attacker instanceof Zombie && sp.level().random.nextFloat() < 0.30f) {
                sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 2));
                sp.level().playSound(null, sp.blockPosition(), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.HOSTILE, 0.6f, 0.7f);
            }
            return;
        }

        if (event.getEntity() instanceof Monster mob && isEligibleVanillaMob(mob)
                && event.getSource().getEntity() instanceof ServerPlayer attacker) {

            boolean isProj = event.getSource().is(DamageTypeTags.IS_PROJECTILE);
            boolean isFire = event.getSource().is(DamageTypeTags.IS_FIRE);
            PlayerCombatProfile.recordHit(attacker.getUUID(), isProj, isFire, event.getAmount());

            alertSquad(mob, attacker, false);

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

        // 1. Игрок погиб от монстра
        if (event.getEntity() instanceof ServerPlayer victim && event.getSource().getEntity() instanceof Monster killer) {
            if (isEligibleVanillaMob(killer)) {
                NemesisManager.promoteOrLevelUp(killer, victim, "одолел вас");

                // Шанс 25% украсть случайный предмет (не оружие и не броню)
                tryStealItemFromVictim(victim, killer);

                // Если убил Зомби — спавним «обращённого» игрока в его невыпадаемом снаряжении
                if (killer instanceof Zombie) {
                    spawnConvertedZombie(victim);
                }
            }
            return;
        }

        // 2. Убит Вожак или Немезида
        if (event.getEntity() instanceof Monster deadMob && isEligibleVanillaMob(deadMob)) {
            boolean wasLeader = deadMob.getPersistentData().getBoolean(TAG_LEADER) || NemesisManager.isNemesis(deadMob);
            if (wasLeader && deadMob.level() instanceof ServerLevel sl) {
                long panicUntil = sl.getGameTime() + 120L;
                List<Monster> allies = sl.getEntitiesOfClass(Monster.class, deadMob.getBoundingBox().inflate(20.0),
                        m -> m != deadMob && isEligibleVanillaMob(m) && !NemesisManager.isNemesis(m));
                for (Monster ally : allies) {
                    ally.getPersistentData().putLong(TAG_PANIC_UNTIL, panicUntil);
                    sl.sendParticles(ParticleTypes.SMOKE, ally.getX(), ally.getY() + 1.8, ally.getZ(), 5, 0.2, 0.2, 0.2, 0.02);
                }
            }

            if (NemesisManager.isNemesis(deadMob) && event.getSource().getEntity() instanceof ServerPlayer killer
                    && deadMob.level() instanceof ServerLevel sl) {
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

    private static void spawnConvertedZombie(ServerPlayer victim) {
        ServerLevel sl = victim.serverLevel();
        Zombie turned = EntityType.ZOMBIE.create(sl);
        if (turned == null) return;

        turned.moveTo(victim.getX(), victim.getY(), victim.getZ(), victim.getYRot(), victim.getXRot());
        turned.setCustomName(Component.literal("§2Обращённый " + victim.getName().getString()));
        turned.setCustomNameVisible(true);
        turned.setPersistenceRequired();

        // Копируем броню и оружие в руках с 0% шансом выпадения
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack copy = victim.getItemBySlot(slot).copy();
            if (!copy.isEmpty()) {
                turned.setItemSlot(slot, copy);
                turned.setDropChance(slot, 0.0f);
            }
        }
        sl.addFreshEntity(turned);
    }

    private static void tryStealItemFromVictim(ServerPlayer victim, Monster killer) {
        if (victim.level().random.nextFloat() > 0.25f) return;

        List<Integer> stealableSlots = new ArrayList<>();
        for (int i = 0; i < victim.getInventory().items.size(); i++) {
            ItemStack st = victim.getInventory().items.get(i);
            if (st.isEmpty()) continue;
            Item item = st.getItem();
            if (item instanceof SwordItem || item instanceof AxeItem || item instanceof BowItem
                    || item instanceof CrossbowItem || item instanceof TridentItem
                    || item instanceof ShieldItem || item instanceof ArmorItem) {
                continue;
            }
            stealableSlots.add(i);
        }

        if (stealableSlots.isEmpty()) return;
        int chosenSlot = stealableSlots.get(victim.level().random.nextInt(stealableSlots.size()));
        ItemStack stack = victim.getInventory().items.get(chosenSlot);
        int amount = Math.min(stack.getCount(), 1 + victim.level().random.nextInt(3));
        ItemStack stolen = stack.split(amount);

        String mobName = killer.hasCustomName() ? killer.getCustomName().getString() : killer.getDisplayName().getString();
        victim.sendSystemMessage(Component.literal(
                "§e[Кража] §7" + mobName + " §fутащил у вас §6" + stolen.getHoverName().getString() + " x" + stolen.getCount() + "§f!"
        ));
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        tickCounter++;

        // 1. Лагеря и подземные бункеры (блок за блоком)
        SiegeCampManager.tick(event.getServer());

        // 2. Ливень стрел скелетов
        if (!PENDING_RAINS.isEmpty()) {
            Iterator<PendingArrowRain> it = PENDING_RAINS.iterator();
            while (it.hasNext()) {
                PendingArrowRain rain = it.next();
                ServerLevel sl = event.getServer().getLevel(rain.dim());
                if (sl == null) { it.remove(); continue; }
                if (sl.getGameTime() >= rain.impactTick()) {
                    spawnArrowRainImpact(sl, rain);
                    it.remove();
                }
            }
        }

        // 3. Очистка временной паутины и 15-секундных блоков
        if (tickCounter % 20 == 0) {
            for (ServerLevel sl : event.getServer().getAllLevels()) {
                long now = sl.getGameTime();
                Map<BlockPos, Long> recent = RECENT_BLOCKS.get(sl.dimension());
                if (recent != null) recent.entrySet().removeIf(e -> now > e.getValue());

                Map<BlockPos, Long> webs = TEMP_WEBS.get(sl.dimension());
                if (webs != null) {
                    webs.entrySet().removeIf(e -> {
                        if (now > e.getValue()) {
                            if (sl.getBlockState(e.getKey()).is(Blocks.COBWEB)) sl.removeBlock(e.getKey(), false);
                            return true;
                        }
                        return false;
                    });
                }
            }
        }

        // 4. Активное выслеживание Немезид (раз в 3 секунды)
        if (tickCounter % 60 == 0) {
            for (ServerLevel sl : event.getServer().getAllLevels()) {
                for (Entity e : sl.getAllEntities()) {
                    if (e instanceof Monster m && NemesisManager.isNemesis(m)) {
                        NemesisManager.tickStalking(m, sl);
                    }
                }
            }
        }

        // 5. Возвращение Немезид из тени
        if (tickCounter % 400 == 0) {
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
    }

    private static void spawnArrowRainImpact(ServerLevel sl, PendingArrowRain rain) {
        Entity owner = sl.getEntity(rain.shooterId());
        for (int i = 0; i < rain.arrowCount(); i++) {
            Arrow arrow = EntityType.ARROW.create(sl);
            if (arrow == null) continue;
            double ox = (sl.random.nextDouble() - 0.5) * 6.0;
            double oz = (sl.random.nextDouble() - 0.5) * 6.0;
            double oy = 14.0 + sl.random.nextDouble() * 5.0;
            arrow.moveTo(rain.targetPos().x + ox, rain.targetPos().y + oy, rain.targetPos().z + oz, 0, 90);
            if (owner != null) arrow.setOwner(owner);
            arrow.setDeltaMovement((sl.random.nextDouble() - 0.5) * 0.15, -1.5 - sl.random.nextDouble() * 0.4, (sl.random.nextDouble() - 0.5) * 0.15);
            arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
            sl.addFreshEntity(arrow);
        }
        sl.playSound(null, BlockPos.containing(rain.targetPos()), SoundEvents.ARROW_SHOOT, SoundSource.HOSTILE, 1.0f, 0.7f);
    }

    // Радиус тревоги снижен до 25 блоков
    private static void alertSquad(Monster source, ServerPlayer target, boolean withHorn) {
        AABB box = source.getBoundingBox().inflate(25.0);
        List<Monster> allies = source.level().getEntitiesOfClass(Monster.class, box, m -> m != source && isEligibleVanillaMob(m));
        int alerted = 0;
        for (Monster ally : allies) {
            if (ally.getTarget() == null) {
                ally.setTarget(target);
                alerted++;
            }
        }
        if (withHorn && alerted > 0 && source.level() instanceof ServerLevel sl) {
            sl.playSound(null, source.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 0.85f, 1.1f);
            sl.sendParticles(ParticleTypes.ANGRY_VILLAGER, source.getX(), source.getY() + 2.0, source.getZ(), 8, 0.4, 0.3, 0.4, 0.05);
        }
    }

    private static class AdaptiveCombatGoal extends Goal {
        private final Monster mob;
        private int flankSide;
        private int lungeCooldown = 30;
        private int specialCooldown = 40;
        private int dodgeCooldown = 0;
        private int barricadeCooldown = 120;
        private int tacticalCooldown = 0;
        private boolean hasAlerted = false;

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
            if (!(mob.level() instanceof ServerLevel sl)) return;

            if (lungeCooldown > 0) lungeCooldown--;
            if (specialCooldown > 0) specialCooldown--;
            if (dodgeCooldown > 0) dodgeCooldown--;
            if (barricadeCooldown > 0) barricadeCooldown--;
            if (tacticalCooldown > 0) tacticalCooldown--;

            double dist = mob.distanceTo(sp);

            if (sl.getGameTime() < mob.getPersistentData().getLong(TAG_PANIC_UNTIL)) {
                if (tacticalCooldown <= 0) {
                    tacticalCooldown = 10;
                    Vec3 away = DefaultRandomPos.getPosAway(mob, 14, 4, sp.position());
                    if (away != null) mob.getNavigation().moveTo(away.x, away.y, away.z, 1.35);
                }
                return;
            }

            if (!hasAlerted) {
                hasAlerted = true;
                alertSquad(mob, sp, true);
            }

            if (mob instanceof Creeper creeper && creeper.getSwellDir() > 0 && dist < 5.0 && mob.onGround()) {
                Vec3 dir = sp.position().subtract(mob.position()).normalize();
                mob.setDeltaMovement(dir.x * 0.45, 0.25, dir.z * 0.45);
                return;
            }

            if (sp.isUsingItem()) {
                UseAnim anim = sp.getUseItem().getUseAnimation();
                Vec3 playerLook = sp.getLookAngle().normalize();
                Vec3 toMob = mob.position().subtract(sp.position()).normalize();

                if ((anim == UseAnim.BOW || anim == UseAnim.CROSSBOW) && dodgeCooldown <= 0 && mob.onGround()
                        && dist > 4.0 && dist < 20.0 && playerLook.dot(toMob) > 0.85) {
                    flankSide = -flankSide;
                    Vec3 side = new Vec3(-toMob.z, 0, toMob.x).scale(flankSide * 0.55);
                    mob.setDeltaMovement(side.x, 0.28, side.z);
                    sl.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.3, mob.getZ(), 6, 0.2, 0.1, 0.2, 0.04);
                    dodgeCooldown = 50;
                    return;
                }

                if ((anim == UseAnim.EAT || anim == UseAnim.DRINK) && lungeCooldown <= 0 && mob.onGround() && dist > 3.5 && dist < 10.0) {
                    Vec3 dir = sp.position().subtract(mob.position()).normalize();
                    mob.setDeltaMovement(dir.x * 0.62, 0.34, dir.z * 0.62);
                    sl.playSound(null, mob.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 0.4f, 1.4f);
                    lungeCooldown = 60;
                    return;
                }
            }

            Vec3 playerLook = sp.getLookAngle().normalize();
            Vec3 toMob = mob.position().subtract(sp.position()).normalize();
            mob.setSilent(playerLook.dot(toMob) < -0.15 && dist > 3.2);

            float hpRatio = mob.getHealth() / mob.getMaxHealth();
            if (NemesisManager.isNemesis(mob) && hpRatio < 0.30f && dist > 20.0) {
                NemesisManager.archiveForReturn(mob, sl, sp.getStringUUID(), 1);
                sp.sendSystemMessage(Component.literal("§4☠ [Немезида] §c" + mob.getPersistentData().getString(NemesisManager.TAG_BASE_NAME) + " §fскрылся в тенях, запомнив ваш стиль боя!"));
                mob.discard();
                return;
            }

            if (tacticalCooldown > 0) return;
            tacticalCooldown = 14;

            if (mob.getPersistentData().getBoolean(TAG_LEADER) || NemesisManager.isNemesis(mob)) {
                sl.sendParticles(ParticleTypes.FLAME, mob.getX(), mob.getY() + 2.1, mob.getZ(), 2, 0.2, 0.1, 0.2, 0.01);
                List<Monster> squad = sl.getEntitiesOfClass(Monster.class, mob.getBoundingBox().inflate(12.0), m -> m != mob && isEligibleVanillaMob(m));
                for (Monster ally : squad) {
                    ally.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 40, 0, false, false));
                }
            }

            interactWithEnvironment(sl, mob);

            // Постройка баррикады-укрытия (только в пределах 2 блоков и по прямой видимости, не сквозь стены!)
            if (barricadeCooldown <= 0 && dist > 8.0 && dist < 20.0 && (sp.isUsingItem() || hpRatio < 0.5f)) {
                tryPlaceReachableBarricade(sl, mob, sp);
                barricadeCooldown = 200;
            }

            // Паук: 20% шанс временной паутины
            if (mob instanceof Spider && specialCooldown <= 0 && dist >= 3.5 && dist <= 9.0) {
                if (sl.random.nextFloat() < 0.20f) {
                    BlockPos feet = sp.blockPosition();
                    if (sl.getBlockState(feet).isAir()) {
                        sl.setBlockAndUpdate(feet, Blocks.COBWEB.defaultBlockState());
                        TEMP_WEBS.computeIfAbsent(sl.dimension(), k -> new ConcurrentHashMap<>()).put(feet.immutable(), sl.getGameTime() + 100L);
                        sl.playSound(null, feet, SoundEvents.SPIDER_AMBIENT, SoundSource.HOSTILE, 0.9f, 1.4f);
                    }
                    specialCooldown = 160;
                } else {
                    specialCooldown = 40;
                }
            }

            // Скелеты: суператака «Ливень стрел» (если рядом 2+ скелета) + отскок вблизи
            if (isRangedMob(mob)) {
                if (mob instanceof AbstractSkeleton && specialCooldown <= 0 && dist >= 8.0 && dist <= 24.0 && sl.canSeeSky(sp.blockPosition())) {
                    List<AbstractSkeleton> squad = sl.getEntitiesOfClass(AbstractSkeleton.class, mob.getBoundingBox().inflate(10.0));
                    if (squad.size() >= 2 && sl.random.nextFloat() < 0.35f) {
                        triggerArrowRain(sl, squad, sp);
                        specialCooldown = 240;
                        return;
                    }
                }
                if (dist < 6.0) {
                    if (specialCooldown <= 0 && mob.onGround()) {
                        Vec3 away = mob.position().subtract(sp.position()).normalize();
                        mob.setDeltaMovement(away.x * 0.55, 0.30, away.z * 0.55);
                        specialCooldown = 70;
                    } else {
                        Vec3 awayPos = DefaultRandomPos.getPosAway(mob, 12, 4, sp.position());
                        if (awayPos != null) mob.getNavigation().moveTo(awayPos.x, awayPos.y, awayPos.z, 1.3);
                    }
                }
                return;
            }

            if (lungeCooldown <= 0 && mob.onGround() && dist >= 4.0 && dist <= 7.5 && !(mob instanceof Creeper)) {
                Vec3 dir = sp.position().subtract(mob.position()).normalize();
                double power = NemesisManager.isNemesis(mob) ? 0.62 : 0.50;
                mob.setDeltaMovement(dir.x * power, 0.32, dir.z * power);
                lungeCooldown = NemesisManager.isNemesis(mob) ? 55 : 80;
                return;
            }

            if (dist > 3.8 && dist < 18.0 && (sp.isBlocking() || mob.getId() % 3 != 0)) {
                Vec3 sideVec = new Vec3(-playerLook.z, 0, playerLook.x).scale(flankSide * 3.0);
                Vec3 targetPos = sp.position().add(sideVec);
                mob.getNavigation().moveTo(targetPos.x, targetPos.y, targetPos.z, 1.25);
            }
        }

        private void triggerArrowRain(ServerLevel sl, List<AbstractSkeleton> squad, ServerPlayer target) {
            int count = Math.min(18, squad.size() * 5);
            for (AbstractSkeleton sk : squad) {
                sk.swing(InteractionHand.MAIN_HAND);
                sl.sendParticles(ParticleTypes.CRIT, sk.getX(), sk.getY() + 2.0, sk.getZ(), 6, 0.2, 0.2, 0.2, 0.05);
                // Визуальный выстрел стрелы в небо для натуральности
                Arrow skyArrow = EntityType.ARROW.create(sl);
                if (skyArrow != null) {
                    skyArrow.moveTo(sk.getX(), sk.getEyeY(), sk.getZ(), 0, -85);
                    skyArrow.setDeltaMovement((sl.random.nextDouble() - 0.5) * 0.1, 1.8, (sl.random.nextDouble() - 0.5) * 0.1);
                    skyArrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
                    sl.addFreshEntity(skyArrow);
                }
            }
            sl.playSound(null, mob.blockPosition(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.HOSTILE, 1.1f, 0.8f);
            // Падение стрел через 1.6 секунды (32 тика) в предсказанную точку
            Vec3 impactPos = target.position().add(target.getDeltaMovement().scale(12.0));
            PENDING_RAINS.add(new PendingArrowRain(sl.dimension(), impactPos, sl.getGameTime() + 32L, count, mob.getUUID()));
        }

        private void tryPlaceReachableBarricade(ServerLevel sl, Monster mob, ServerPlayer sp) {
            Vec3 toPlayer = sp.position().subtract(mob.position()).normalize();
            BlockPos front = BlockPos.containing(mob.position().add(toPlayer.scale(1.5)));
            if (mob.blockPosition().distSqr(front) > 4.5) return; // Строго в пределах 2 блоков
            if (!sl.getBlockState(front).isAir() || sl.getBlockState(front.below()).isAir()) return;

            // Проверка прямой видимости (чтобы не ставить блоки сквозь стены)
            HitResult hit = sl.clip(new ClipContext(
                    mob.getEyePosition(), Vec3.atCenterOf(front),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob
            ));
            if (hit.getType() != HitResult.Type.MISS) return;

            mob.swing(InteractionHand.MAIN_HAND);
            sl.setBlockAndUpdate(front, Blocks.COBBLESTONE.defaultBlockState());
            sl.playSound(null, front, SoundEvents.STONE_PLACE, SoundSource.HOSTILE, 0.7f, 0.9f);
        }

        private void interactWithEnvironment(ServerLevel sl, Monster mob) {
            BlockPos center = mob.blockPosition();
            Map<BlockPos, Long> recent = RECENT_BLOCKS.get(sl.dimension());
            long now = sl.getGameTime();

            for (int dx = -2; dx <= 2; dx++) {
                for (int dy = 0; dy <= 2; dy++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        BlockPos pos = center.offset(dx, dy, dz);
                        BlockState st = sl.getBlockState(pos);
                        if (st.isAir()) continue;

                        if (isTorchBlock(st.getBlock())) {
                            mob.swing(InteractionHand.MAIN_HAND);
                            sl.destroyBlock(pos, true);
                            return;
                        }

                        if (recent != null && recent.getOrDefault(pos, 0L) > now && st.getDestroySpeed(sl, pos) >= 0) {
                            mob.swing(InteractionHand.MAIN_HAND);
                            sl.destroyBlock(pos, true);
                            recent.remove(pos);
                            return;
                        }
                    }
                }
            }
        }

        @Override
        public void stop() {
            mob.setSilent(false);
        }
    }
}
