package com.amarthaloe.hunt;

import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@EventBusSubscriber(modid = "amarthaloe", bus = EventBusSubscriber.Bus.GAME)
public class HuntEvents {

    private static final String TAG_CHECKED = "amarthaloe_hunt_checked";
    private static final String TAG_ELEM = "amarthaloe_hunt_elem";
    private static final String TAG_SPECIES = "amarthaloe_hunt_species";
    private static final String TAG_TIER = "amarthaloe_hunt_tier";
    private static final String TAG_SCALE = "amarthaloe_hunt_scale";
    private static final String TEAM_PREFIX = "amh_";

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private static final Map<UUID, Long> WEAPON_COOLDOWNS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> SHIELD_COOLDOWNS = new ConcurrentHashMap<>();

    public static HuntElement getMobElement(Entity e) {
        String raw = e.getPersistentData().getString(TAG_ELEM);
        return raw.isEmpty() ? null : HuntElement.byName(raw);
    }

    public static HuntSpecies getMobSpecies(Entity e) {
        String raw = e.getPersistentData().getString(TAG_SPECIES);
        if (!raw.isEmpty()) return HuntSpecies.byName(raw);
        return HuntSpecies.fromEntity(e);
    }

    public static HuntTier getMobTier(Entity e) {
        return HuntTier.byName(e.getPersistentData().getString(TAG_TIER));
    }

    // --- Цветное свечение через Scoreboard-команды (без Mixin, работает с Sodium) ---

    private static void applyGlowTeam(ServerLevel sl, Entity e, HuntElement elem, HuntTier tier) {
        if (tier == HuntTier.NORMAL) return;
        ServerScoreboard sb = sl.getScoreboard();
        String teamName = TEAM_PREFIX + elem.ordinal() + "_" + tier.ordinal();
        PlayerTeam team = sb.getPlayerTeam(teamName);
        if (team == null) {
            team = sb.addPlayerTeam(teamName);
            team.setColor(elem.getGlowColor(tier));
            team.setSeeFriendlyInvisibles(false);
        }
        sb.addPlayerToTeam(e.getScoreboardName(), team);
    }

    private static void removeGlowTeam(ServerLevel sl, Entity e) {
        ServerScoreboard sb = sl.getScoreboard();
        String entry = e.getScoreboardName();
        PlayerTeam team = sb.getPlayersTeam(entry);
        if (team != null && team.getName().startsWith(TEAM_PREFIX)) {
            sb.removePlayerFromTeam(entry, team);
        }
    }

    // --- Подсчёт надетых сетов ---

    private static class EquippedSets {
        final int[] elemCount = new int[HuntElement.values().length];
        final int[] elemMinTier = new int[HuntElement.values().length];
        final int[] speciesCount = new int[HuntSpecies.values().length];
        final int[] speciesMinTier = new int[HuntSpecies.values().length];

        EquippedSets(ServerPlayer sp) {
            Arrays.fill(elemMinTier, HuntTier.ARCH_TEMPERED.ordinal());
            Arrays.fill(speciesMinTier, HuntTier.ARCH_TEMPERED.ordinal());
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                ItemStack st = sp.getItemBySlot(slot);
                HuntElement e = HuntGearFactory.getItemElement(st, "armor");
                HuntSpecies s = HuntGearFactory.getItemSpecies(st, "armor");
                if (e == null && s == null) continue;
                int tOrd = HuntGearFactory.getItemTier(st, "armor").ordinal();
                if (e != null) {
                    elemCount[e.ordinal()]++;
                    elemMinTier[e.ordinal()] = Math.min(elemMinTier[e.ordinal()], tOrd);
                }
                if (s != null) {
                    speciesCount[s.ordinal()]++;
                    speciesMinTier[s.ordinal()] = Math.min(speciesMinTier[s.ordinal()], tOrd);
                }
            }
        }

        int count(HuntElement e) { return elemCount[e.ordinal()]; }
        HuntTier tier(HuntElement e) { return HuntTier.values()[elemMinTier[e.ordinal()]]; }
        int count(HuntSpecies s) { return speciesCount[s.ordinal()]; }
        HuntTier tier(HuntSpecies s) { return HuntTier.values()[speciesMinTier[s.ordinal()]]; }
    }

    private static void givePassive(ServerPlayer sp, Holder<MobEffect> effect, int duration, int amp, int refreshBelow) {
        MobEffectInstance cur = sp.getEffect(effect);
        if (cur == null || cur.getAmplifier() < amp || cur.getDuration() <= refreshBelow) {
            sp.addEffect(new MobEffectInstance(effect, duration, amp, true, false, true));
        }
    }

    private static void givePassive(ServerPlayer sp, Holder<MobEffect> effect, int duration, int amp) {
        givePassive(sp, effect, duration, amp, 40);
    }

    // --- События входа/выхода ---

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            HuntNetworking.syncToPlayer(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        WEAPON_COOLDOWNS.remove(id);
        SHIELD_COOLDOWNS.remove(id);
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel sl && getMobTier(event.getEntity()) != HuntTier.NORMAL) {
            removeGlowTeam(sl, event.getEntity());
        }
    }

    // --- Спавн и повторная загрузка мобов ---

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getLevel() instanceof ServerLevel sl)) return;
        if (!(event.getEntity() instanceof Mob mob)) return;

        HuntSpecies species = HuntSpecies.fromEntity(mob);
        if (species == null) return;

        CompoundTag data = mob.getPersistentData();
        if (data.getBoolean(TAG_CHECKED)) {
            HuntTier existingTier = getMobTier(mob);
            HuntElement existingElem = getMobElement(mob);
            if (existingTier != HuntTier.NORMAL && existingElem != null) {
                applyGlowTeam(sl, mob, existingElem, existingTier);
                mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, MobEffectInstance.INFINITE_DURATION, 0, false, false, false));
            }
            return;
        }
        data.putBoolean(TAG_CHECKED, true);

        // 0.5% Архизакалённый, 2.0% Закалённый, 25.5% обычный стихийный (всего 28%)
        // Чтобы считать 2% и 0.5% только от стихийных, перенеси этот блок внутрь проверки (rnd.nextFloat() <= 0.28f)
        RandomSource rnd = sl.random;
        float roll = rnd.nextFloat();
        HuntTier tier;
        if (roll < 0.005f) {
            tier = HuntTier.ARCH_TEMPERED;
        } else if (roll < 0.025f) {
            tier = HuntTier.TEMPERED;
        } else if (roll < 0.28f) {
            tier = HuntTier.NORMAL;
        } else {
            return;
        }

        HuntElement elem = pickElementForLocation(sl, mob, rnd);
        float scale = tier.minScale + rnd.nextFloat() * (tier.maxScale - tier.minScale);

        data.putString(TAG_ELEM, elem.name());
        data.putString(TAG_SPECIES, species.name());
        data.putString(TAG_TIER, tier.name());
        data.putFloat(TAG_SCALE, scale);

        if (mob.getAttribute(Attributes.SCALE) != null) {
            mob.getAttribute(Attributes.SCALE).setBaseValue(scale);
        }
        if (mob.getAttribute(Attributes.MAX_HEALTH) != null) {
            double hp = mob.getAttribute(Attributes.MAX_HEALTH).getBaseValue() * tier.mobHpMult;
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp);
            mob.setHealth((float) hp);
        }
        if (mob.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
            double dmg = mob.getAttribute(Attributes.ATTACK_DAMAGE).getBaseValue() * tier.mobDmgMult;
            mob.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(dmg);
        }
        if (tier.mobArmorBonus > 0 && mob.getAttribute(Attributes.ARMOR) != null) {
            double arm = mob.getAttribute(Attributes.ARMOR).getBaseValue() + tier.mobArmorBonus;
            mob.getAttribute(Attributes.ARMOR).setBaseValue(arm);
        }
        if (tier.mobKbResist > 0 && mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE) != null) {
            double kb = Math.min(0.95, mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).getBaseValue() + tier.mobKbResist);
            mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(kb);
        }
        if ((elem == HuntElement.THUNDER || tier == HuntTier.ARCH_TEMPERED) && mob.getAttribute(Attributes.MOVEMENT_SPEED) != null) {
            double spdMult = (elem == HuntElement.THUNDER && tier == HuntTier.ARCH_TEMPERED) ? 1.25 : 1.15;
            mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(mob.getAttribute(Attributes.MOVEMENT_SPEED).getBaseValue() * spdMult);
        }

        if (tier != HuntTier.NORMAL) {
            mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, MobEffectInstance.INFINITE_DURATION, 0, false, false, false));
            applyGlowTeam(sl, mob, elem, tier);
        }

        String crown = scale >= 1.35f ? " §4♛" : (scale >= 1.22f ? " §6★" : "");
        mob.setCustomName(Component.literal(tier.prefix + elem.colorCode + elem.displayName + " " + mob.getType().getDescription().getString() + crown));
        mob.setCustomNameVisible(tier == HuntTier.ARCH_TEMPERED);
    }

    private static HuntElement pickElementForLocation(ServerLevel sl, Mob mob, RandomSource rnd) {
        if (sl.dimension() == Level.NETHER) {
            float r = rnd.nextFloat();
            if (r < 0.45f) return HuntElement.FIRE;
            if (r < 0.70f) return HuntElement.SHADOW;
        } else if (sl.dimension() == Level.END) {
            float r = rnd.nextFloat();
            if (r < 0.45f) return HuntElement.SHADOW;
            if (r < 0.75f) return HuntElement.LIGHT;
        } else {
            if (mob.blockPosition().getY() < 30 && rnd.nextFloat() < 0.45f) return HuntElement.SHADOW;
            if (sl.isThundering() && rnd.nextFloat() < 0.45f) return HuntElement.THUNDER;
            float temp = sl.getBiome(mob.blockPosition()).value().getBaseTemperature();
            if (temp <= 0.15f && rnd.nextFloat() < 0.55f) return HuntElement.FROST;
            if (temp >= 1.5f && rnd.nextFloat() < 0.55f) return HuntElement.FIRE;
        }

        HuntElement[] all = HuntElement.values();
        return all[rnd.nextInt(all.length)];
    }

    // --- Лёгкие визуальные частицы ---

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        Entity e = event.getEntity();
        if (e.level().isClientSide() || !(e instanceof Mob mob) || !(e.level() instanceof ServerLevel sl)) return;

        HuntElement elem = getMobElement(mob);
        if (elem == null) return;

        HuntTier tier = getMobTier(mob);
        int interval = tier == HuntTier.ARCH_TEMPERED ? 10 : 12;
        if (mob.tickCount % interval != 0) return;

        double range = tier == HuntTier.ARCH_TEMPERED ? 38.0 : 28.0;
        if (!sl.hasNearbyAlivePlayer(mob.getX(), mob.getY(), mob.getZ(), range)) return;

        double spread = Math.max(0.25, mob.getBbWidth() * 0.45);
        int count = 2 + tier.ordinal();
        sl.sendParticles(elem.particle, mob.getX(), mob.getY() + mob.getBbHeight() * 0.55, mob.getZ(),
                count, spread, mob.getBbHeight() * 0.28, spread, 0.01);

        if (tier == HuntTier.TEMPERED) {
            sl.sendParticles(ParticleTypes.WITCH, mob.getX(), mob.getY() + mob.getBbHeight() * 0.7, mob.getZ(),
                    1, spread, 0.3, spread, 0.01);
        } else if (tier == HuntTier.ARCH_TEMPERED) {
            sl.sendParticles(ParticleTypes.DRAGON_BREATH, mob.getX(), mob.getY() + mob.getBbHeight() * 0.7, mob.getZ(),
                    2, spread, 0.35, spread, 0.02);
        }
    }

    // --- Постоянные эффекты комплектов брони (раз в секунду) ---

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity().level().isClientSide() || !(event.getEntity() instanceof ServerPlayer sp)) return;
        if (sp.tickCount % 20 != 0 || !sp.isAlive()) return;

        ServerLevel sl = sp.serverLevel();
        EquippedSets sets = new EquippedSets(sp);

        // Стихийные сеты
        if (sets.count(HuntElement.FROST) >= 4) {
            HuntTier t = sets.tier(HuntElement.FROST);
            sp.setTicksFrozen(0);
            givePassive(sp, MobEffects.DAMAGE_RESISTANCE, 80, t == HuntTier.ARCH_TEMPERED ? 1 : 0);
        }

        if (sets.count(HuntElement.FIRE) >= 2) {
            givePassive(sp, MobEffects.FIRE_RESISTANCE, 80, 0);
        }
        if (sets.count(HuntElement.FIRE) >= 4) {
            HuntTier t = sets.tier(HuntElement.FIRE);
            boolean hot = sp.isOnFire() || sp.isInLava() || sl.dimension() == Level.NETHER;
            if (t == HuntTier.ARCH_TEMPERED) {
                givePassive(sp, MobEffects.DAMAGE_BOOST, 80, hot ? 1 : 0);
            } else if (hot) {
                givePassive(sp, MobEffects.DAMAGE_BOOST, 80, t == HuntTier.TEMPERED ? 1 : 0);
            }
        }

        if (sets.count(HuntElement.POISON) >= 4) {
            HuntTier t = sets.tier(HuntElement.POISON);
            sp.removeEffect(MobEffects.POISON);
            sp.removeEffect(MobEffects.HUNGER);
            int amp = (t == HuntTier.ARCH_TEMPERED && sp.getHealth() < sp.getMaxHealth() * 0.5f) ? 1 : 0;
            givePassive(sp, MobEffects.REGENERATION, 100, amp, 40);
        }

        if (sets.count(HuntElement.THUNDER) >= 2) {
            int spdAmp = (sets.count(HuntElement.THUNDER) >= 4 && sets.tier(HuntElement.THUNDER) != HuntTier.NORMAL) ? 1 : 0;
            givePassive(sp, MobEffects.MOVEMENT_SPEED, 80, spdAmp);
        }
        if (sets.count(HuntElement.THUNDER) >= 4) {
            HuntTier t = sets.tier(HuntElement.THUNDER);
            givePassive(sp, MobEffects.DIG_SPEED, 80, t == HuntTier.ARCH_TEMPERED ? 1 : 0);
        }

        if (sets.count(HuntElement.SHADOW) >= 2) {
            givePassive(sp, MobEffects.NIGHT_VISION, 300, 0, 220);
        }
        if (sets.count(HuntElement.SHADOW) >= 4) {
            HuntTier t = sets.tier(HuntElement.SHADOW);
            sp.removeEffect(MobEffects.BLINDNESS);
            sp.removeEffect(MobEffects.WITHER);
            boolean dark = sl.getMaxLocalRawBrightness(sp.blockPosition()) <= 7;
            if (dark) {
                givePassive(sp, MobEffects.DAMAGE_BOOST, 80, t == HuntTier.ARCH_TEMPERED ? 1 : 0);
                if (t != HuntTier.NORMAL && sp.isCrouching()) {
                    givePassive(sp, MobEffects.INVISIBILITY, 40, 0, 20);
                }
            }
        }

        if (sets.count(HuntElement.LIGHT) >= 4) {
            HuntTier t = sets.tier(HuntElement.LIGHT);
            long now = sl.getGameTime();
            if (!sp.hasEffect(MobEffects.ABSORPTION) && now >= SHIELD_COOLDOWNS.getOrDefault(sp.getUUID(), 0L)) {
                SHIELD_COOLDOWNS.put(sp.getUUID(), now + 300L);
                sp.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, t.ordinal(), true, false, true));
            }
            if (sp.tickCount % 40 == 0) {
                double rad = t == HuntTier.NORMAL ? 12.0 : 14.0;
                for (Mob m : sl.getEntitiesOfClass(Mob.class, sp.getBoundingBox().inflate(rad), e -> e instanceof Enemy)) {
                    if (getMobTier(m) == HuntTier.NORMAL) {
                        m.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0, false, false, false));
                    }
                }
            }
            if (t == HuntTier.ARCH_TEMPERED && sp.tickCount % 100 == 0 && sl.getMaxLocalRawBrightness(sp.blockPosition()) >= 12) {
                sp.heal(1.0f);
            }
        }

        // Видовые сеты (4/4 одного вида)
        if (sets.count(HuntSpecies.SPIDER) >= 4) {
            givePassive(sp, MobEffects.JUMP, 80, sets.tier(HuntSpecies.SPIDER) == HuntTier.ARCH_TEMPERED ? 1 : 0);
            if (sp.isCrouching() && !sp.onGround()) givePassive(sp, MobEffects.SLOW_FALLING, 35, 0, 15);
        }
        if (sets.count(HuntSpecies.WITCH) >= 4) {
            givePassive(sp, MobEffects.LUCK, 80, sets.tier(HuntSpecies.WITCH) == HuntTier.NORMAL ? 0 : 1);
        }
        if (sets.count(HuntSpecies.PHANTOM) >= 4) {
            if (sp.fallDistance > 2.5f) givePassive(sp, MobEffects.SLOW_FALLING, 40, 0, 15);
            if (!sl.isDay()) givePassive(sp, MobEffects.MOVEMENT_SPEED, 80, 0);
        }
        if (sets.count(HuntSpecies.BLAZE) >= 4 && sp.isCrouching() && !sp.onGround()) {
            givePassive(sp, MobEffects.SLOW_FALLING, 35, 0, 15);
        }
        if (sets.count(HuntSpecies.GHAST) >= 4) {
            givePassive(sp, MobEffects.JUMP, 80, 0);
            if (sp.fallDistance > 2.0f) givePassive(sp, MobEffects.SLOW_FALLING, 40, 0, 15);
            if (sl.dimension() == Level.NETHER) givePassive(sp, MobEffects.REGENERATION, 100, 0, 40);
        }
        if (sets.count(HuntSpecies.HOGLIN) >= 4) {
            givePassive(sp, MobEffects.DAMAGE_RESISTANCE, 80, 0);
        }
        if (sets.count(HuntSpecies.SHULKER) >= 4) {
            givePassive(sp, MobEffects.DAMAGE_RESISTANCE, 80, sets.tier(HuntSpecies.SHULKER) == HuntTier.ARCH_TEMPERED ? 1 : 0);
        }
    }

    // --- Бой ---

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide()) return;

        // 1. Иммунитеты стихийного моба
        HuntElement victimElem = getMobElement(event.getEntity());
        if (victimElem != null) {
            if (victimElem == HuntElement.FIRE && event.getSource().is(DamageTypeTags.IS_FIRE)) { event.setCanceled(true); return; }
            if (victimElem == HuntElement.FROST && event.getSource().is(DamageTypeTags.IS_FREEZING)) { event.setCanceled(true); return; }
            if (victimElem == HuntElement.THUNDER && event.getSource().is(DamageTypeTags.IS_LIGHTNING)) { event.setCanceled(true); return; }
        }

        boolean isProj = event.getSource().is(DamageTypeTags.IS_PROJECTILE);
        boolean isMelee = !isProj && event.getSource().getDirectEntity() == event.getSource().getEntity();

        // 2. Атака игрока
        if (event.getSource().getEntity() instanceof ServerPlayer attacker && event.getEntity() instanceof LivingEntity target) {
            EquippedSets aSets = new EquippedSets(attacker);

            if (aSets.count(HuntElement.LIGHT) >= 2 && (target.getType().is(EntityTypeTags.UNDEAD) || victimElem == HuntElement.SHADOW)) {
                event.setAmount(event.getAmount() * 1.20f);
            }
            if (aSets.count(HuntElement.FROST) >= 4 && (target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) || target.getTicksFrozen() > 0)) {
                float bonus = 1.15f + aSets.tier(HuntElement.FROST).ordinal() * 0.10f;
                event.setAmount(event.getAmount() * bonus);
            }
            if (aSets.count(HuntElement.POISON) >= 4 && aSets.tier(HuntElement.POISON) != HuntTier.NORMAL && target.hasEffect(MobEffects.POISON)) {
                event.setAmount(event.getAmount() * 1.10f);
            }

            // Бонусы видов в атаке
            if (isProj && aSets.count(HuntSpecies.SKELETON) >= 4) {
                event.setAmount(event.getAmount() * (1.20f + aSets.tier(HuntSpecies.SKELETON).ordinal() * 0.10f));
            }
            if (isMelee && aSets.count(HuntSpecies.ILLAGER) >= 4) {
                event.setAmount(event.getAmount() * (1.15f + aSets.tier(HuntSpecies.ILLAGER).ordinal() * 0.075f));
            }
            if (target.isOnFire() && aSets.count(HuntSpecies.BLAZE) >= 4) {
                event.setAmount(event.getAmount() * (1.20f + aSets.tier(HuntSpecies.BLAZE).ordinal() * 0.10f));
            }
            if (target.getHealth() > target.getMaxHealth() * 0.85f && aSets.count(HuntSpecies.PIGLIN) >= 4) {
                event.setAmount(event.getAmount() * (1.20f + aSets.tier(HuntSpecies.PIGLIN).ordinal() * 0.10f));
            }
            if (isMelee && aSets.count(HuntSpecies.WITHER_SKELETON) >= 4) {
                HuntTier t = aSets.tier(HuntSpecies.WITHER_SKELETON);
                if (attacker.level().random.nextFloat() < 0.25f + t.ordinal() * 0.10f) {
                    target.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, t == HuntTier.ARCH_TEMPERED ? 1 : 0));
                }
            }

            // Активный эффект охотничьего оружия
            ItemStack main = attacker.getMainHandItem();
            HuntElement weaponElem = HuntGearFactory.getItemElement(main, "weapon");
            if (weaponElem != null && attacker.level() instanceof ServerLevel sl) {
                HuntTier weaponTier = HuntGearFactory.getItemTier(main, "weapon");
                long now = sl.getGameTime();
                if (now >= WEAPON_COOLDOWNS.getOrDefault(attacker.getUUID(), 0L)) {
                    WEAPON_COOLDOWNS.put(attacker.getUUID(), now + weaponTier.weaponCooldownTicks);
                    applyWeaponEffect(sl, attacker, target, weaponElem, weaponTier, event);
                }
            }
        }

        // 3. Защита игрока
        if (event.getEntity() instanceof ServerPlayer sp) {
            EquippedSets dSets = new EquippedSets(sp);
            Entity sourceEnt = event.getSource().getEntity();
            RandomSource rnd = sp.level().random;

            // Уклонения
            if (dSets.count(HuntElement.THUNDER) >= 4 && dSets.tier(HuntElement.THUNDER) == HuntTier.ARCH_TEMPERED && rnd.nextFloat() < 0.15f) {
                event.setCanceled(true);
                if (sp.level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, sp.getX(), sp.getY() + 1.0, sp.getZ(), 10, 0.3, 0.4, 0.3, 0.1);
                }
                return;
            }
            if (isProj && dSets.count(HuntSpecies.ENDERMAN) >= 4) {
                if (rnd.nextFloat() < 0.15f + dSets.tier(HuntSpecies.ENDERMAN).ordinal() * 0.075f) {
                    event.setCanceled(true);
                    if (sp.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.PORTAL, sp.getX(), sp.getY() + 1.0, sp.getZ(), 10, 0.3, 0.4, 0.3, 0.1);
                    }
                    return;
                }
            }

            // Снижение урона видами
            if (event.getSource().is(DamageTypeTags.IS_EXPLOSION) && dSets.count(HuntSpecies.CREEPER) >= 4) {
                event.setAmount(event.getAmount() * (0.50f - dSets.tier(HuntSpecies.CREEPER).ordinal() * 0.15f));
            }
            if (event.getSource().is(DamageTypeTags.WITCH_RESISTANT_TO) && dSets.count(HuntSpecies.WITCH) >= 4) {
                event.setAmount(event.getAmount() * (0.70f - dSets.tier(HuntSpecies.WITCH).ordinal() * 0.15f));
            }
            if (event.getSource().is(DamageTypeTags.IS_FALL) && dSets.count(HuntSpecies.ENDERMAN) >= 4) {
                event.setAmount(event.getAmount() * 0.50f);
            }
            if (isMelee && dSets.count(HuntSpecies.HOGLIN) >= 4) {
                event.setAmount(event.getAmount() * (0.85f - dSets.tier(HuntSpecies.HOGLIN).ordinal() * 0.075f));
            }

            // Ответные эффекты (шипы)
            if (sourceEnt instanceof LivingEntity attackerLiving && sourceEnt != sp) {
                if (dSets.count(HuntElement.FROST) >= 2) {
                    attackerLiving.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, dSets.count(HuntElement.FROST) >= 4 ? 1 : 0));
                }
                if (dSets.count(HuntElement.POISON) >= 2) {
                    attackerLiving.addEffect(new MobEffectInstance(MobEffects.POISON, 40, 0));
                }
                if (dSets.count(HuntElement.FIRE) >= 4) {
                    attackerLiving.igniteForSeconds(3);
                }
                if (dSets.count(HuntSpecies.SHULKER) >= 4) {
                    if (rnd.nextFloat() < 0.25f + dSets.tier(HuntSpecies.SHULKER).ordinal() * 0.10f) {
                        attackerLiving.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 40, 1));
                    }
                }
            }

            // Защита от стихийных мобов
            if (sourceEnt != null) {
                HuntElement attackerElem = getMobElement(sourceEnt);
                if (attackerElem != null) {
                    int pieces = dSets.count(attackerElem);
                    if (pieces >= 2) {
                        event.setAmount(event.getAmount() * 0.60f);
                    }
                    if (pieces < 4) {
                        applyMobHitEffect(sp, attackerElem, getMobTier(sourceEnt));
                    }
                }
            }
        }
    }

    private static void applyWeaponEffect(ServerLevel sl, ServerPlayer attacker, LivingEntity target,
                                          HuntElement elem, HuntTier tier, LivingIncomingDamageEvent event) {
        int t = tier.ordinal();
        sl.sendParticles(elem.particle, target.getX(), target.getY() + 1.0, target.getZ(), 10 + t * 5, 0.3, 0.4, 0.3, 0.05);
        switch (elem) {
            case FROST -> {
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60 + t * 20, 1 + t));
                target.setTicksFrozen(200 + t * 100);
            }
            case FIRE -> {
                target.igniteForSeconds(5 + t * 3);
                event.setAmount(event.getAmount() + 3.0f + t * 2.5f);
            }
            case POISON -> target.addEffect(new MobEffectInstance(MobEffects.POISON, 80 + t * 40, 1 + t));
            case THUNDER -> {
                if (sl.random.nextFloat() < 0.25f + t * 0.15f) {
                    LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(sl);
                    if (bolt != null) {
                        bolt.moveTo(target.getX(), target.getY(), target.getZ());
                        bolt.setVisualOnly(true);
                        sl.addFreshEntity(bolt);
                    }
                    event.setAmount(event.getAmount() + 5.0f + t * 3.5f);
                }
            }
            case SHADOW -> {
                target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 50 + t * 20, 0));
                target.addEffect(new MobEffectInstance(MobEffects.WITHER, 60 + t * 20, t));
                attacker.heal(2.0f + t * 1.5f);
            }
            case LIGHT -> {
                if (getMobTier(target) == HuntTier.NORMAL) {
                    target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100, 0));
                }
                if (target.getType().is(EntityTypeTags.UNDEAD) || getMobElement(target) == HuntElement.SHADOW) {
                    event.setAmount(event.getAmount() + 5.0f + t * 3.5f);
                }
                attacker.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 80 + t * 20, t));
            }
        }
    }

    private static void applyMobHitEffect(ServerPlayer sp, HuntElement elem, HuntTier tier) {
        int t = tier.ordinal();
        switch (elem) {
            case FROST -> {
                sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50 + t * 20, t));
                sp.setTicksFrozen(Math.min(260, sp.getTicksFrozen() + 60 + t * 30));
            }
            case FIRE -> sp.igniteForSeconds(3 + t * 2);
            case POISON -> sp.addEffect(new MobEffectInstance(MobEffects.POISON, 60 + t * 20, t));
            case THUNDER -> sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 + t * 10, 1 + t));
            case SHADOW -> {
                sp.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40 + t * 15, 0));
                if (t > 0) sp.addEffect(new MobEffectInstance(MobEffects.WITHER, 40, t - 1));
            }
            case LIGHT -> sp.addEffect(new MobEffectInstance(MobEffects.GLOWING, 80, 0));
        }
    }

    // --- Смерть и добыча ---

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        Entity dead = event.getEntity();
        if (dead.level().isClientSide()) return;

        HuntTier tier = getMobTier(dead);
        if (tier != HuntTier.NORMAL && dead.level() instanceof ServerLevel sl) {
            removeGlowTeam(sl, dead);
        }

        if (!(event.getSource().getEntity() instanceof ServerPlayer killer)) return;

        // Пассивки при убийстве любого врага
        EquippedSets kSets = new EquippedSets(killer);
        if (kSets.count(HuntSpecies.ZOMBIE) >= 4) {
            int t = kSets.tier(HuntSpecies.ZOMBIE).ordinal();
            killer.getFoodData().eat(2 + t, 0.3f);
            killer.heal(1.0f + t * 0.5f);
        }
        if (kSets.count(HuntElement.SHADOW) >= 4) {
            int t = kSets.tier(HuntElement.SHADOW).ordinal();
            killer.heal(1.0f + t * 0.5f);
        }

        HuntElement elem = getMobElement(dead);
        HuntSpecies species = getMobSpecies(dead);
        if (elem == null || species == null) return;

        HuntStorage storage = HuntStorage.get(killer.server);
        HuntStorage.HuntProfile profile = storage.getProfile(killer.getUUID());
        RandomSource rnd = killer.level().random;

        float scale = dead.getPersistentData().getFloat(TAG_SCALE);
        profile.addKill(species, elem, tier);
        if (scale > profile.biggestScale) profile.biggestScale = scale;

        float bonus = (scale >= 1.15f ? 0.08f : 0.0f) + tier.ordinal() * 0.18f;
        List<String> droppedNames = new ArrayList<>();
        boolean gotRare = tier != HuntTier.NORMAL;

        HuntElement.TrophyRarity[] baseRarities = {
                HuntElement.TrophyRarity.COMMON, HuntElement.TrophyRarity.UNCOMMON,
                HuntElement.TrophyRarity.RARE, HuntElement.TrophyRarity.RELIC
        };
        for (HuntElement.TrophyRarity rarity : baseRarities) {
            if (rnd.nextFloat() < rarity.dropChance + bonus) {
                int qty = (rarity == HuntElement.TrophyRarity.COMMON && rnd.nextBoolean()) ? 2 : 1;
                if (tier == HuntTier.ARCH_TEMPERED && rarity.ordinal() <= 1) qty++;
                profile.addMaterial(species, elem, rarity, qty);
                droppedNames.add(rarity.colorCode + species.getLootName(rarity) + " x" + qty);
                if (rarity == HuntElement.TrophyRarity.RARE || rarity == HuntElement.TrophyRarity.RELIC) {
                    gotRare = true;
                }
            }
        }

        // Гарантированный усиленный лут
        if (tier == HuntTier.TEMPERED) {
            int qty = 1 + (rnd.nextBoolean() ? 1 : 0);
            profile.addMaterial(species, elem, HuntElement.TrophyRarity.TEMPERED, qty);
            droppedNames.add("§d" + species.getLootName(HuntElement.TrophyRarity.TEMPERED) + " x" + qty);
        } else if (tier == HuntTier.ARCH_TEMPERED) {
            int tQty = 2 + (rnd.nextBoolean() ? 1 : 0);
            int aQty = 1 + (rnd.nextBoolean() ? 1 : 0);
            profile.addMaterial(species, elem, HuntElement.TrophyRarity.TEMPERED, tQty);
            profile.addMaterial(species, elem, HuntElement.TrophyRarity.ARCH, aQty);
            droppedNames.add("§d" + species.getLootName(HuntElement.TrophyRarity.TEMPERED) + " x" + tQty);
            droppedNames.add("§c" + species.getLootName(HuntElement.TrophyRarity.ARCH) + " x" + aQty);
        }

        storage.markUpdated();
        HuntNetworking.syncToPlayer(killer);

        if (!droppedNames.isEmpty()) {
            String msg = "§6[Добыча] " + tier.prefix + elem.colorCode + elem.displayName + " " + species.displayName
                    + "§7: " + String.join("§7, ", droppedNames);
            killer.displayClientMessage(Component.literal(msg), true);
            if (tier == HuntTier.ARCH_TEMPERED) {
                killer.sendSystemMessage(Component.literal("§4♛ [Охота] §fПобеждён " + tier.prefix + elem.colorCode + elem.displayName + " " + species.displayName + "§f!"));
                killer.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1.0f);
            } else if (gotRare) {
                killer.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.3f);
            }
        }
    }
}
