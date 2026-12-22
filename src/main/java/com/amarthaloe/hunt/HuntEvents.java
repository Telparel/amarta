package com.amarthaloe.hunt;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@EventBusSubscriber(modid = "amarthaloe", bus = EventBusSubscriber.Bus.GAME)
public class HuntEvents {

    private static final String TAG_CHECKED = "amarthaloe_hunt_checked";
    private static final String TAG_ELEM = "amarthaloe_hunt_elem";
    private static final String TAG_SCALE = "amarthaloe_hunt_scale";

    private static final Map<UUID, Long> WEAPON_COOLDOWNS = new ConcurrentHashMap<>();

    public static boolean isEligibleMob(Entity e) {
        if (!(e instanceof Monster mob)) return false;
        EntityType<?> type = mob.getType();
        if (type == EntityType.WITHER || type == EntityType.ENDER_DRAGON || type == EntityType.WARDEN) return false;
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return key != null && "minecraft".equals(key.getNamespace());
    }

    public static HuntElement getMobElement(Entity e) {
        String raw = e.getPersistentData().getString(TAG_ELEM);
        return raw.isEmpty() ? null : HuntElement.byName(raw);
    }

    private static int countArmorPieces(ServerPlayer sp, HuntElement elem) {
        int count = 0;
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (EquipmentSlot slot : slots) {
            if (HuntGearFactory.getItemElement(sp.getItemBySlot(slot), "armor") == elem) {
                count++;
            }
        }
        return count;
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            HuntNetworking.syncToPlayer(sp);
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getLevel() instanceof ServerLevel sl)) return;
        if (!isEligibleMob(event.getEntity())) return;

        Monster mob = (Monster) event.getEntity();
        CompoundTag data = mob.getPersistentData();
        if (data.getBoolean(TAG_CHECKED)) return;
        data.putBoolean(TAG_CHECKED, true);

        // ~25% шанс стать стихийным подвидом
        RandomSource rnd = sl.random;
        if (rnd.nextFloat() > 0.25f) return;

        HuntElement elem = pickElementForLocation(sl, mob, rnd);
        float scale = 0.90f + rnd.nextFloat() * 0.35f; // 0.90x .. 1.25x

        data.putString(TAG_ELEM, elem.name());
        data.putFloat(TAG_SCALE, scale);

        if (mob.getAttribute(Attributes.SCALE) != null) {
            mob.getAttribute(Attributes.SCALE).setBaseValue(scale);
        }
        if (mob.getAttribute(Attributes.MAX_HEALTH) != null) {
            double hp = mob.getAttribute(Attributes.MAX_HEALTH).getBaseValue() * 1.25;
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp);
            mob.setHealth((float) hp);
        }
        if (mob.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
            double dmg = mob.getAttribute(Attributes.ATTACK_DAMAGE).getBaseValue() * 1.15;
            mob.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(dmg);
        }
        if (elem == HuntElement.THUNDER && mob.getAttribute(Attributes.MOVEMENT_SPEED) != null) {
            double spd = mob.getAttribute(Attributes.MOVEMENT_SPEED).getBaseValue() * 1.15;
            mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(spd);
        }

        String crown = scale >= 1.22f ? " §6★" : "";
        mob.setCustomName(Component.literal(elem.colorCode + elem.displayName + " " + mob.getType().getDescription().getString() + crown));
        mob.setCustomNameVisible(false);
    }

    private static HuntElement pickElementForLocation(ServerLevel sl, Monster mob, RandomSource rnd) {
        if (sl.dimension() == Level.NETHER) return rnd.nextFloat() < 0.7f ? HuntElement.FIRE : HuntElement.SHADOW;
        if (sl.dimension() == Level.END) return rnd.nextFloat() < 0.7f ? HuntElement.SHADOW : HuntElement.LIGHT;

        if (mob.blockPosition().getY() < 30 && rnd.nextFloat() < 0.55f) return HuntElement.SHADOW;
        if (sl.isThundering() && rnd.nextFloat() < 0.5f) return HuntElement.THUNDER;

        float temp = sl.getBiome(mob.blockPosition()).value().getBaseTemperature();
        if (temp <= 0.15f && rnd.nextFloat() < 0.65f) return HuntElement.FROST;
        if (temp >= 1.5f && rnd.nextFloat() < 0.65f) return HuntElement.FIRE;

        HuntElement[] all = HuntElement.values();
        return all[rnd.nextInt(all.length)];
    }

    // Лёгкие визуальные частицы раз в 12 тиков (только если рядом есть игрок)
    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        Entity e = event.getEntity();
        if (e.level().isClientSide() || e.tickCount % 12 != 0) return;
        if (!(e instanceof Monster mob) || !(e.level() instanceof ServerLevel sl)) return;

        HuntElement elem = getMobElement(mob);
        if (elem == null) return;
        if (!sl.hasNearbyAlivePlayer(mob.getX(), mob.getY(), mob.getZ(), 24.0)) return;

        sl.sendParticles(elem.particle, mob.getX(), mob.getY() + mob.getBbHeight() * 0.6, mob.getZ(),
                2, 0.25, 0.35, 0.25, 0.01);
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide()) return;

        // 1. Сопротивления стихийного моба
        HuntElement victimElem = getMobElement(event.getEntity());
        if (victimElem != null) {
            if (victimElem == HuntElement.FIRE && event.getSource().is(DamageTypeTags.IS_FIRE)) {
                event.setCanceled(true);
                return;
            }
            if (victimElem == HuntElement.FROST && event.getSource().is(DamageTypeTags.IS_FREEZING)) {
                event.setCanceled(true);
                return;
            }
            if (victimElem == HuntElement.THUNDER && event.getSource().is(DamageTypeTags.IS_LIGHTNING)) {
                event.setCanceled(true);
                return;
            }
        }

        // 2. Игрок бьёт охотничьим оружием
        if (event.getSource().getEntity() instanceof ServerPlayer attacker && event.getEntity() instanceof LivingEntity target) {
            HuntElement weaponElem = HuntGearFactory.getItemElement(attacker.getMainHandItem(), "weapon");
            if (weaponElem != null && attacker.level() instanceof ServerLevel sl) {
                long now = sl.getGameTime();
                long readyAt = WEAPON_COOLDOWNS.getOrDefault(attacker.getUUID(), 0L);
                if (now >= readyAt) {
                    WEAPON_COOLDOWNS.put(attacker.getUUID(), now + 40L); // 2 сек откат
                    applyWeaponEffect(sl, attacker, target, weaponElem, event);
                }
            }
        }

        // 3. Стихийный моб бьёт игрока (учёт бонусов комплекта брони)
        if (event.getEntity() instanceof ServerPlayer sp && event.getSource().getEntity() != null) {
            HuntElement attackerElem = getMobElement(event.getSource().getEntity());
            if (attackerElem != null) {
                int pieces = countArmorPieces(sp, attackerElem);
                if (pieces >= 2) {
                    event.setAmount(event.getAmount() * 0.60f);
                }
                if (pieces < 4) {
                    applyMobHitEffect(sp, attackerElem);
                }
            }
        }
    }

    private static void applyWeaponEffect(ServerLevel sl, ServerPlayer attacker, LivingEntity target, HuntElement elem, LivingIncomingDamageEvent event) {
        sl.sendParticles(elem.particle, target.getX(), target.getY() + 1.0, target.getZ(), 10, 0.3, 0.4, 0.3, 0.05);
        switch (elem) {
            case FROST -> {
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1));
                target.setTicksFrozen(200);
            }
            case FIRE -> {
                target.igniteForSeconds(5);
                event.setAmount(event.getAmount() + 3.0f);
            }
            case POISON -> target.addEffect(new MobEffectInstance(MobEffects.POISON, 80, 1));
            case THUNDER -> {
                if (sl.random.nextFloat() < 0.25f) {
                    LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(sl);
                    if (bolt != null) {
                        bolt.moveTo(target.getX(), target.getY(), target.getZ());
                        bolt.setVisualOnly(true); // Не поджигает постройки
                        sl.addFreshEntity(bolt);
                    }
                    event.setAmount(event.getAmount() + 5.0f);
                }
            }
            case SHADOW -> {
                target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 50, 0));
                target.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 0));
                attacker.heal(2.0f);
            }
            case LIGHT -> {
                target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100, 0));
                if (target.getType().is(EntityTypeTags.UNDEAD) || getMobElement(target) == HuntElement.SHADOW) {
                    event.setAmount(event.getAmount() + 5.0f);
                }
                attacker.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 80, 0));
            }
        }
    }

    private static void applyMobHitEffect(ServerPlayer sp, HuntElement elem) {
        switch (elem) {
            case FROST -> {
                sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 0));
                sp.setTicksFrozen(Math.min(180, sp.getTicksFrozen() + 60));
            }
            case FIRE -> sp.igniteForSeconds(3);
            case POISON -> sp.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0));
            case THUNDER -> sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20, 1));
            case SHADOW -> sp.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0));
            case LIGHT -> sp.addEffect(new MobEffectInstance(MobEffects.GLOWING, 80, 0));
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer)) return;

        HuntElement elem = getMobElement(event.getEntity());
        if (elem == null) return;

        HuntStorage storage = HuntStorage.get(killer.server);
        HuntStorage.HuntProfile profile = storage.getProfile(killer.getUUID());
        RandomSource rnd = killer.level().random;

        float scale = event.getEntity().getPersistentData().getFloat(TAG_SCALE);
        profile.totalHunts++;
        profile.elementKills.put(elem.name(), profile.getElementKills(elem) + 1);
        if (scale > profile.biggestScale) profile.biggestScale = scale;

        // Розыгрыш трофеев (крупные особи дают небольшой бонус к шансу)
        float bonus = scale >= 1.15f ? 0.08f : 0.0f;
        List<String> droppedNames = new ArrayList<>();
        boolean gotRare = false;

        for (HuntElement.TrophyRarity rarity : HuntElement.TrophyRarity.values()) {
            if (rnd.nextFloat() < rarity.dropChance + bonus) {
                int qty = (rarity == HuntElement.TrophyRarity.COMMON && rnd.nextBoolean()) ? 2 : 1;
                profile.addMaterial(elem, rarity, qty);
                droppedNames.add(rarity.colorCode + rarity.itemName + " x" + qty);
                if (rarity == HuntElement.TrophyRarity.RARE || rarity == HuntElement.TrophyRarity.RELIC) {
                    gotRare = true;
                }
            }
        }

        storage.markUpdated();
        HuntNetworking.syncToPlayer(killer);

        if (!droppedNames.isEmpty()) {
            String msg = "§6[Добыча] " + elem.colorCode + elem.displayName + "§7: " + String.join("§7, ", droppedNames);
            killer.displayClientMessage(Component.literal(msg), true);
            if (gotRare) {
                killer.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.3f);
            }
        }
    }
}
