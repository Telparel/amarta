package com.amarthaloe.ai;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public class NemesisManager {

    public static final String TAG_IS_NEMESIS = "amarthaloe_nemesis";
    public static final String TAG_LEVEL = "amarthaloe_nemesis_lvl";
    public static final String TAG_ID = "amarthaloe_nemesis_id";
    public static final String TAG_TARGET = "amarthaloe_nemesis_target";
    public static final String TAG_TRAITS = "amarthaloe_nemesis_traits";
    public static final String TAG_BASE_NAME = "amarthaloe_nemesis_name";

    private static final String[] NAMES = {
        "Азраг", "Варлок", "Кровозуб", "Морг", "Грим", "Скар", "Драк", "Зул", "Тарг", "Рагнар",
        "Харкон", "Вейн", "Малкор", "Урзок", "Горт", "Келтор", "Некрос", "Зарг", "Фенрир", "Дорак",
        "Синдар", "Бранд", "Торум", "Казгар", "Вортигерн", "Лотар", "Гаррош", "Мордред", "Артас", "Сайлас"
    };

    private static boolean gearScanned = false;
    private static final List<Item> MELEE_WEAPONS = new ArrayList<>();
    private static final List<Item> RANGED_WEAPONS = new ArrayList<>();
    private static final List<ArmorItem> HELMETS = new ArrayList<>();
    private static final List<ArmorItem> CHESTPLATES = new ArrayList<>();
    private static final List<ArmorItem> LEGGINGS = new ArrayList<>();
    private static final List<ArmorItem> BOOTS = new ArrayList<>();

    private static void ensureGearScanned() {
        if (gearScanned) return;
        gearScanned = true;
        for (Item item : BuiltInRegistries.ITEM) {
            if (item instanceof SwordItem || item instanceof AxeItem) {
                MELEE_WEAPONS.add(item);
            } else if (item instanceof BowItem || item instanceof CrossbowItem) {
                RANGED_WEAPONS.add(item);
            } else if (item instanceof ArmorItem armor) {
                switch (armor.getEquipmentSlot()) {
                    case HEAD -> HELMETS.add(armor);
                    case CHEST -> CHESTPLATES.add(armor);
                    case LEGS -> LEGGINGS.add(armor);
                    case FEET -> BOOTS.add(armor);
                    default -> {}
                }
            }
        }
    }

    public static boolean isNemesis(Monster mob) {
        return mob.getPersistentData().getBoolean(TAG_IS_NEMESIS);
    }

    public static int getLevel(Monster mob) {
        return Math.max(1, mob.getPersistentData().getInt(TAG_LEVEL));
    }

    public static Set<String> getTraits(Monster mob) {
        String raw = mob.getPersistentData().getString(TAG_TRAITS);
        if (raw.isEmpty()) return new LinkedHashSet<>();
        return new LinkedHashSet<>(Arrays.asList(raw.split(",")));
    }

    public static String getProgressiveTitle(int level) {
        if (level >= 15) return "§4§lБессмертный Абсолют";
        if (level >= 10) return "§4§lТиран Ночи";
        if (level >= 7)  return "§c§lПовелитель Теней";
        if (level >= 5)  return "§cВоевода Крови";
        if (level >= 3)  return "§6Каратель";
        return "§eОхотник";
    }

    // Активное выслеживание цели: Немезида идет по следу своей жертвы даже издалека (до 120 блоков)
    public static void tickStalking(Monster mob, ServerLevel sl) {
        if (!isNemesis(mob) || mob.getTarget() != null) return;
        String targetUuidStr = mob.getPersistentData().getString(TAG_TARGET);
        if (targetUuidStr.isEmpty()) return;

        try {
            ServerPlayer victim = sl.getServer().getPlayerList().getPlayer(UUID.fromString(targetUuidStr));
            if (victim == null || !victim.isAlive() || victim.isCreative() || victim.isSpectator()) return;
            if (!victim.level().dimension().equals(sl.dimension())) return;

            double dist = mob.distanceTo(victim);
            if (dist <= 45.0) {
                mob.setTarget(victim);
            } else if (dist <= 120.0) {
                // Идёт по следу к игроку шагами по 16 блоков
                Vec3 step = victim.position().subtract(mob.position()).normalize().scale(16.0);
                Vec3 dest = mob.position().add(step);
                mob.getNavigation().moveTo(dest.x, dest.y, dest.z, 1.2);
            }
        } catch (Exception ignored) {}
    }

    public static void promoteOrLevelUp(Monster mob, ServerPlayer victim, String reasonText) {
        ensureGearScanned();
        CompoundTag data = mob.getPersistentData();
        Random rnd = new Random();

        int newLevel;
        String baseName;
        if (!data.getBoolean(TAG_IS_NEMESIS)) {
            newLevel = 1;
            baseName = NAMES[rnd.nextInt(NAMES.length)];
            data.putBoolean(TAG_IS_NEMESIS, true);
            data.putString(TAG_ID, UUID.randomUUID().toString().substring(0, 8));
            data.putString(TAG_BASE_NAME, baseName);
        } else {
            newLevel = data.getInt(TAG_LEVEL) + 1;
            baseName = data.getString(TAG_BASE_NAME);
        }

        data.putInt(TAG_LEVEL, newLevel);
        data.putString(TAG_TARGET, victim.getStringUUID());

        Set<String> traits = getTraits(mob);
        traits.add(PlayerCombatProfile.get(victim.getUUID()).getDominantTrait());
        data.putString(TAG_TRAITS, String.join(",", traits));

        applyScalingStats(mob, newLevel, baseName);
        equipProgressiveGear(mob, newLevel, rnd);

        mob.setPersistenceRequired();
        mob.setCanPickUpLoot(true);
        mob.setHealth(mob.getMaxHealth());

        if (mob.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, mob.getX(), mob.getY() + 1.0, mob.getZ(), 30, 0.5, 0.8, 0.5, 0.05);
            sl.playSound(null, mob.blockPosition(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 0.85f, 1.25f);
        }

        String title = getProgressiveTitle(newLevel);
        victim.sendSystemMessage(Component.literal(
                "§4☠ [Немезида] " + title + " §c" + baseName + " §6[Ур. " + newLevel + "] §f" + reasonText + " и стал сильнее!"
        ));
    }

    public static void applyScalingStats(Monster mob, int level, String baseName) {
        double targetHp = Math.min(1024.0, 24.0 + (level - 1) * 8.0);
        if (mob.getAttribute(Attributes.MAX_HEALTH) != null) {
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(targetHp);
        }

        if (mob.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
            double dmg = 6.5 + (level - 1) * 2.0;
            mob.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(dmg);
        }

        if (mob.getAttribute(Attributes.MOVEMENT_SPEED) != null) {
            double spd = Math.min(0.44, 0.28 + (level - 1) * 0.012);
            mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(spd);
        }

        if (mob.getAttribute(Attributes.ARMOR) != null) {
            mob.getAttribute(Attributes.ARMOR).setBaseValue(Math.min(28.0, 5.0 + level * 1.8));
        }
        if (mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE) != null) {
            mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(Math.min(0.90, 0.25 + level * 0.07));
        }
        if (mob.getAttribute(Attributes.FOLLOW_RANGE) != null) {
            mob.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(56.0);
        }

        String title = getProgressiveTitle(level);
        mob.setCustomName(Component.literal("§4☠ " + title + " §c" + baseName + " §6[Ур." + level + "]"));
        mob.setCustomNameVisible(true);
    }

    private static void equipProgressiveGear(Monster mob, int level, Random rnd) {
        boolean isRanged = (mob instanceof AbstractSkeleton || mob instanceof Pillager);

        if (mob.getMainHandItem().isEmpty() || rnd.nextFloat() < 0.5f) {
            List<Item> pool = isRanged ? RANGED_WEAPONS : MELEE_WEAPONS;
            Item chosen = pickGearItem(pool, level, rnd);
            if (chosen != null) {
                mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(chosen));
                mob.setDropChance(EquipmentSlot.MAINHAND, 0.25f);
            }
        }

        equipArmorSlot(mob, EquipmentSlot.HEAD, HELMETS, level, 0.75f, rnd);
        equipArmorSlot(mob, EquipmentSlot.CHEST, CHESTPLATES, level, 0.85f, rnd);
        if (level >= 2) equipArmorSlot(mob, EquipmentSlot.LEGS, LEGGINGS, level, 0.7f, rnd);
        if (level >= 2) equipArmorSlot(mob, EquipmentSlot.FEET, BOOTS, level, 0.7f, rnd);
    }

    private static <T extends Item> T pickGearItem(List<T> pool, int level, Random rnd) {
        if (pool.isEmpty()) return null;
        if (level >= 2 && rnd.nextFloat() < 0.65f) {
            List<T> modded = pool.stream()
                    .filter(i -> !BuiltInRegistries.ITEM.getKey(i).getNamespace().equals("minecraft"))
                    .toList();
            if (!modded.isEmpty()) {
                return modded.get(rnd.nextInt(modded.size()));
            }
        }
        return pool.get(rnd.nextInt(pool.size()));
    }

    private static void equipArmorSlot(Monster mob, EquipmentSlot slot, List<ArmorItem> pool, int level, float chance, Random rnd) {
        if (pool.isEmpty()) return;
        if (!mob.getItemBySlot(slot).isEmpty() && rnd.nextFloat() > 0.35f) return;
        if (rnd.nextFloat() < chance + (level * 0.05f)) {
            ArmorItem item = pickGearItem(pool, level, rnd);
            if (item != null) {
                mob.setItemSlot(slot, new ItemStack(item));
                mob.setDropChance(slot, 0.15f);
            }
        }
    }

    public static void archiveForReturn(Monster mob, ServerLevel level, String targetUuid, int levelBonus) {
        NemesisStorage.NemesisRecord rec = new NemesisStorage.NemesisRecord();
        CompoundTag data = mob.getPersistentData();
        rec.id = data.getString(TAG_ID);
        rec.entityTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();
        rec.name = data.getString(TAG_BASE_NAME);
        rec.targetPlayerUuid = targetUuid;
        rec.level = Math.max(1, data.getInt(TAG_LEVEL) + levelBonus);
        rec.traits.addAll(getTraits(mob));
        rec.gearTag = saveGear(mob, level.registryAccess());
        rec.nextAmbushTick = level.getGameTime() + 10000 + level.random.nextInt(10000);

        NemesisStorage.get(level.getServer()).saveLurking(rec);
    }

    private static CompoundTag saveGear(Monster mob, HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack st = mob.getItemBySlot(slot);
            if (!st.isEmpty()) {
                tag.put(slot.getName(), st.saveOptional(provider));
            }
        }
        return tag;
    }

    public static void spawnReturningNemesis(ServerPlayer target, NemesisStorage.NemesisRecord rec) {
        ServerLevel level = target.serverLevel();
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(rec.entityTypeId));
        if (!(type.create(level) instanceof Monster mob)) return;

        double angle = level.random.nextDouble() * Math.PI * 2;
        int sx = (int) (target.getX() + Math.cos(angle) * 22);
        int sz = (int) (target.getZ() + Math.sin(angle) * 22);
        int sy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, sx, sz);

        mob.moveTo(sx + 0.5, sy, sz + 0.5, level.random.nextFloat() * 360f, 0f);

        CompoundTag data = mob.getPersistentData();
        data.putBoolean(TAG_IS_NEMESIS, true);
        data.putString(TAG_ID, rec.id);
        data.putString(TAG_BASE_NAME, rec.name);
        data.putString(TAG_TARGET, rec.targetPlayerUuid);
        data.putInt(TAG_LEVEL, rec.level);
        data.putString(TAG_TRAITS, String.join(",", rec.traits));

        applyScalingStats(mob, rec.level, rec.name);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (rec.gearTag.contains(slot.getName())) {
                mob.setItemSlot(slot, ItemStack.parseOptional(level.registryAccess(), rec.gearTag.getCompound(slot.getName())));
            }
        }
        mob.setPersistenceRequired();
        mob.setCanPickUpLoot(true);
        mob.setHealth(mob.getMaxHealth());
        mob.setTarget(target);
        level.addFreshEntity(mob);

        int squadSize = Math.min(8, 1 + rec.level);
        for (int i = 0; i < squadSize; i++) {
            double a = (Math.PI * 2 / squadSize) * i;
            if (type.create(level) instanceof Monster minion) {
                int mx = (int) (sx + Math.cos(a) * 3.0);
                int mz = (int) (sz + Math.sin(a) * 3.0);
                int my = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, mx, mz);
                minion.moveTo(mx + 0.5, my, mz + 0.5, 0, 0);
                minion.setTarget(target);
                level.addFreshEntity(minion);
            }
        }

        String title = getProgressiveTitle(rec.level);
        target.sendSystemMessage(Component.literal(
                "§4☠ [Немезида] " + title + " §c" + rec.name + " §6[Ур. " + rec.level + "] §fвыследил вас с отрядом (" + squadSize + " бойцов)!"
        ));
        target.playNotifySound(SoundEvents.WARDEN_NEARBY_CLOSER, SoundSource.HOSTILE, 0.9f, 0.7f);
    }
}
