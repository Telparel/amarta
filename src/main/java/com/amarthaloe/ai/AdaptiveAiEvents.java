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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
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

    private static final String TAG_BUFFED = "amarthaloe_ai_buffed";
    private static final String TAG_LEADER = "amarthaloe_leader";
    private static final String TAG_PANIC_UNTIL = "amarthaloe_panic_until";
    private static final String TAG_CAMP_STAGE = "amarthaloe_camp_stage";
    private static final String TAG_CAMP_X = "amarthaloe_camp_x";
    private static final String TAG_CAMP_Y = "amarthaloe_camp_y";
    private static final String TAG_CAMP_Z = "amarthaloe_camp_z";

    private static final Map<ResourceKey<Level>, Map<BlockPos, Long>> RECENT_BLOCKS = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Map<BlockPos, Long>> TEMP_WEBS = new ConcurrentHashMap<>();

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
            mob.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(40.0);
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

        if (event.getEntity() instanceof ServerPlayer victim && event.getSource().getEntity() instanceof Monster killer) {
            if (isEligibleVanillaMob(killer)) {
                NemesisManager.promoteOrLevelUp(killer, victim, "одолел вас");
            }
            return;
        }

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

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        tickCounter++;

        if (tickCounter % 20 == 0) {
            for (ServerLevel sl : event.getServer().getAllLevels()) {
                long now = sl.getGameTime();
                Map<BlockPos, Long> recent = RECENT_BLOCKS.get(sl.dimension());
                if (recent != null) recent.entrySet().removeIf(e -> now > e.getValue());

                Map<BlockPos, Long> webs = TEMP_WEBS.get(sl.dimension());
                if (webs != null) {
                    webs.entrySet().removeIf(e -> {
                        if (now > e.getValue()) {
                            if (sl.getBlockState(e.getKey()).is(Blocks.COBWEB)) {
                                sl.removeBlock(e.getKey(), false);
                            }
                            return true;
                        }
                        return false;
                    });
                }
            }
        }

        if (tickCounter % 200 == 0) {
            processSiegeBehavior(event.getServer());
        }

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

    // Скрытое строительство и поэтапное расширение базы монстров (без уведомлений игроку)
    private static void processSiegeBehavior(net.minecraft.server.MinecraftServer server) {
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            if (sp.isCreative() || sp.isSpectator()) continue;
            BlockPos home = sp.getRespawnPosition();
            if (home == null) continue;
            ServerLevel sl = sp.serverLevel();
            if (!sl.dimension().equals(sp.getRespawnDimension())) continue;

            AABB area = new AABB(home).inflate(45.0);
            List<Monster> nearby = sl.getEntitiesOfClass(Monster.class, area, m -> {
                if (!isEligibleVanillaMob(m)) return false;
                double d = Math.sqrt(m.blockPosition().distSqr(home));
                return d >= 18.0 && d <= 45.0;
            });

            if (nearby.size() < 3) continue;

            Monster leader = null;
            for (Monster m : nearby) {
                if (NemesisManager.isNemesis(m) || m.getPersistentData().getBoolean(TAG_LEADER)) {
                    leader = m;
                    break;
                }
            }
            if (leader == null) {
                leader = nearby.get(0);
                leader.getPersistentData().putBoolean(TAG_LEADER, true);
                leader.setCustomName(Component.literal("§6⚑ Вожак отряда"));
                leader.setCustomNameVisible(true);
            }

            CompoundTag data = leader.getPersistentData();
            int stage = data.getInt(TAG_CAMP_STAGE);

            if (stage == 0 && nearby.size() >= 4) {
                // Стадия 1: основание лагеря
                int y = sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, leader.blockPosition().getX(), leader.blockPosition().getZ());
                BlockPos base = new BlockPos(leader.blockPosition().getX(), y, leader.blockPosition().getZ());
                data.putInt(TAG_CAMP_X, base.getX());
                data.putInt(TAG_CAMP_Y, base.getY());
                data.putInt(TAG_CAMP_Z, base.getZ());
                data.putInt(TAG_CAMP_STAGE, 1);
                upgradeMonsterCamp(sl, base, 1);
            } else if (stage >= 1 && stage < 4 && sl.random.nextFloat() < 0.35f) {
                // Постепенный рост базы: Стадия 2 (стены) -> Стадия 3 (форпост) -> Стадия 4 (спавнер)
                BlockPos base = new BlockPos(data.getInt(TAG_CAMP_X), data.getInt(TAG_CAMP_Y), data.getInt(TAG_CAMP_Z));
                int nextStage = stage + 1;
                data.putInt(TAG_CAMP_STAGE, nextStage);
                upgradeMonsterCamp(sl, base, nextStage);
            } else {
                digTrenchOrBarricade(sl, leader.blockPosition());
            }
        }
    }

    private static void digTrenchOrBarricade(ServerLevel sl, BlockPos center) {
        int y = sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center.getX(), center.getZ());
        BlockPos ground = new BlockPos(center.getX(), y - 1, center.getZ());
        if (sl.random.nextBoolean()) {
            Block b = sl.getBlockState(ground).getBlock();
            if (b == Blocks.GRASS_BLOCK || b == Blocks.DIRT || b == Blocks.SAND) {
                sl.destroyBlock(ground, false);
                BlockPos below = ground.below();
                if (sl.getBlockState(below).is(Blocks.DIRT)) sl.destroyBlock(below, false);
            }
        } else {
            BlockPos place = ground.above();
            if (sl.getBlockState(place).isAir()) {
                sl.setBlockAndUpdate(place, Blocks.COBBLESTONE.defaultBlockState());
                sl.playSound(null, place, SoundEvents.STONE_PLACE, SoundSource.HOSTILE, 0.7f, 0.8f);
            }
        }
    }

    private static void upgradeMonsterCamp(ServerLevel sl, BlockPos base, int stage) {
        if (stage == 1) {
            if (sl.getBlockState(base).isAir()) {
                sl.setBlockAndUpdate(base, Blocks.CAMPFIRE.defaultBlockState());
            }
            int[][] corners = {{2, 2}, {2, -2}, {-2, 2}, {-2, -2}};
            for (int[] off : corners) {
                placeIfAir(sl, base.offset(off[0], 0, off[1]), Blocks.COBBLESTONE.defaultBlockState());
                placeIfAir(sl, base.offset(off[0], 1, off[1]), Blocks.OAK_FENCE.defaultBlockState());
            }
        } else if (stage == 2) {
            // Стены периметра 5x5 с проходами в центре каждой стороны
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (Math.abs(dx) != 2 && Math.abs(dz) != 2) continue;
                    if (dx == 0 || dz == 0) continue; // Проходы
                    BlockPos p = surfaceAt(sl, base.getX() + dx, base.getZ() + dz);
                    placeIfAir(sl, p, Blocks.COBBLESTONE.defaultBlockState());
                }
            }
        } else if (stage == 3) {
            // Расширенный укрепленный периметр 7x7 (стены высотой 2 блока + бойницы)
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (Math.abs(dx) != 3 && Math.abs(dz) != 3) continue;
                    if (Math.abs(dx) <= 1 && Math.abs(dz) == 3) continue;
                    if (Math.abs(dz) <= 1 && Math.abs(dx) == 3) continue;
                    BlockPos p = surfaceAt(sl, base.getX() + dx, base.getZ() + dz);
                    Block wallBlock = sl.random.nextFloat() < 0.3f ? Blocks.MOSSY_COBBLESTONE : Blocks.COBBLESTONE;
                    placeIfAir(sl, p, wallBlock.defaultBlockState());
                    placeIfAir(sl, p.above(), wallBlock.defaultBlockState());
                    if ((Math.abs(dx) == 3 && Math.abs(dz) == 3)) {
                        placeIfAir(sl, p.above(2), Blocks.OAK_FENCE.defaultBlockState());
                    }
                }
            }
        } else if (stage == 4) {
            // Финальная стадия: появление спавнера монстров в центре базы
            BlockPos spawnerPos = base.offset(1, 0, 0);
            if (sl.getBlockState(spawnerPos).isAir() || sl.getBlockState(spawnerPos).is(Blocks.CAMPFIRE)) {
                sl.setBlockAndUpdate(spawnerPos, Blocks.SPAWNER.defaultBlockState());
                if (sl.getBlockEntity(spawnerPos) instanceof SpawnerBlockEntity spawner) {
                    EntityType<?> spawnType = sl.random.nextBoolean() ? EntityType.ZOMBIE : EntityType.SKELETON;
                    spawner.setEntityId(spawnType, sl.random);
                }
                sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, spawnerPos.getX() + 0.5, spawnerPos.getY() + 1.0, spawnerPos.getZ() + 0.5, 20, 0.4, 0.4, 0.4, 0.04);
            }
        }
    }

    private static BlockPos surfaceAt(ServerLevel sl, int x, int z) {
        int y = sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return new BlockPos(x, y, z);
    }

    private static void placeIfAir(ServerLevel sl, BlockPos pos, BlockState state) {
        if (sl.getBlockState(pos).isAir()) {
            sl.setBlockAndUpdate(pos, state);
        }
    }

    private static void alertSquad(Monster source, ServerPlayer target, boolean withHorn) {
        AABB box = source.getBoundingBox().inflate(50.0);
        List<Monster> allies = source.level().getEntitiesOfClass(Monster.class, box, m -> m != source && isEligibleVanillaMob(m));
        int alerted = 0;
        for (Monster ally : allies) {
            if (ally.getTarget() == null) {
                ally.setTarget(target);
                alerted++;
            }
        }
        if (withHorn && alerted > 0 && source.level() instanceof ServerLevel sl) {
            sl.playSound(null, source.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 0.9f, 1.1f);
            sl.sendParticles(ParticleTypes.ANGRY_VILLAGER, source.getX(), source.getY() + 2.0, source.getZ(), 8, 0.4, 0.3, 0.4, 0.05);
        }
    }

    private static class AdaptiveCombatGoal extends Goal {
        private final Monster mob;
        private int flankSide;
        private int lungeCooldown = 30;
        private int specialCooldown = 40;
        private int dodgeCooldown = 0;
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

            // Паук: низкий шанс (20%) плюнуть временной паутиной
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

            if (isRangedMob(mob)) {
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
                            sl.destroyBlock(pos, true);
                            return;
                        }

                        if (recent != null && recent.getOrDefault(pos, 0L) > now && st.getDestroySpeed(sl, pos) >= 0) {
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
