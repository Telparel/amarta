package com.amarthaloe.ai;

import net.minecraft.core.BlockPos;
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

import java.util.*;

public class NemesisManager {

    public static final String TAG_IS_NEMESIS = "amarthaloe_nemesis";
    public static final String TAG_LEVEL = "amarthaloe_nemesis_lvl";
    public static final String TAG_ID = "amarthaloe_nemesis_id";
    public static final String TAG_TARGET = "amarthaloe_nemesis_target";
    public static final String TAG_TRAITS = "amarthaloe_nemesis_traits";
    public static final String TAG_BASE_NAME = "amarthaloe_nemesis_name";

    private static final String[] PREFIXES = {
        "Мрачный", "Железный", "Кровавый", "Неубиваемый", "Хитрый", "Тёмный", "Беспощадный", "Пепельный", "Лютый"
    };
    private static final String[] TITLES = {
        "Охотник", "Жнец", "Каратель", "Ловчий", "Палач", "Следопыт", "Воевода", "Мститель", "Костолом"
    };

    private static boolean gearScanned = false;
    private static final List<Item> MELEE_WEAPONS = new ArrayList<>();
    private static final List<Item> RANGED_WEAPONS = new ArrayList<>();
    private static final List<ArmorItem> HELMETS = new ArrayList<>();
    private static final List<ArmorItem> CHESTPLATES = new ArrayList<>();
    private static final List<ArmorItem> LEGGINGS = new ArrayList<>();
    private static final List<ArmorItem> BOOTS = new ArrayList<>();

    // Один раз сканируем все предметы сервера (ванильные + модовые)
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

    // Возвышение обычного моба или повышение уровня существующей Немезиды
    public static void promoteOrLevelUp(Monster mob, ServerPlayer victim, String reasonText) {
        ensureGearScanned();
        CompoundTag data = mob.getPersistentData();
        Random rnd = new Random();

        int newLevel;
        String baseName;
        if (!data.getBoolean(TAG_IS_NEMESIS)) {
            newLevel = 1;
            baseName = PREFIXES[rnd.nextInt(PREFIXES.length)] + " " + TITLES[rnd.nextInt(TITLES.length)];
            data.putBoolean(TAG_IS_NEMESIS, true);
            data.putString(TAG_ID, UUID.randomUUID().toString().substring(0, 8));
            data.putString(TAG_BASE_NAME, baseName);
        } else {
            newLevel = data.getInt(TAG_LEVEL) + 1;
            baseName = data.getString(TAG_BASE_NAME);
        }

        data.putInt(TAG_LEVEL, newLevel);
        data.putString(TAG_TARGET, victim.getStringUUID());

        // Адаптация под стиль боя игрока
        Set<String> traits = getTraits(mob);
        traits.add(PlayerCombatProfile.get(victim.getUUID()).getDominantTrait());
        data.putString(TAG_TRAITS, String.join(",", traits));

        applyScalingStats(mob, newLevel, baseName);
        equipProgressiveGear(mob, newLevel, rnd);

        mob.setPersistenceRequired();
        mob.setCanPickUpLoot(true); // Может подбирать модовое оружие и броню с земли
        mob.setHealth(mob.getMaxHealth());

        if (mob.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, mob.getX(), mob.getY() + 1.0, mob.getZ(), 25, 0.5, 0.8, 0.5, 0.05);
            sl.playSound(null, mob.blockPosition(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 0.8f, 1.3f);
        }

        victim.sendSystemMessage(Component.literal(
                "§4☠ [Немезида] §c" + baseName + " §6[Ур. " + newLevel + "] §f" + reasonText + " и стал сильнее!"
        ));
    }

    // Около-бесконечное масштабирование характеристик (резкий скачок уже на 1 уровне)
    public static void applyScalingStats(Monster mob, int level, String baseName) {
        double baseHp = mob.getType().equals(EntityType.ZOMBIE) ? 20.0 : mob.getMaxHealth();
        if (level == 1 && baseHp < 20.0) baseHp = 20.0;

        // Ур.1: сразу +60% ХП, далее +35% за каждый уровень без потолка
        double targetHp = Math.min(2048.0, 20.0 * (1.6 + (level - 1) * 0.35));
        if (mob.getAttribute(Attributes.MAX_HEALTH) != null) {
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(targetHp);
        }

        // Урон: Ур.1 сразу +40%, далее +1.5 за уровень
        if (mob.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
            double dmg = Math.min(120.0, 5.5 + (level - 1) * 1.5);
            mob.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(dmg);
        }

        // Скорость: плавный рост с мягким капом, чтобы не телепортировался
        if (mob.getAttribute(Attributes.MOVEMENT_SPEED) != null) {
            double spd = Math.min(0.42, 0.27 + (level - 1) * 0.012);
            mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(spd);
        }

        // Броня и сопротивление отбрасыванию
        if (mob.getAttribute(Attributes.ARMOR) != null) {
            mob.getAttribute(Attributes.ARMOR).setBaseValue(Math.min(24.0, 4.0 + level * 1.5));
        }
        if (mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE) != null) {
            mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(Math.min(0.85, 0.25 + level * 0.08));
        }

        mob.setCustomName(Component.literal("§4☠ §c" + baseName + " §6[Ур." + level + "]"));
        mob.setCustomNameVisible(true);
    }

    // Выдача ванильной и модовой экипировки в зависимости от уровня
    private static void equipProgressiveGear(Monster mob, int level, Random rnd) {
        boolean isRanged = (mob instanceof AbstractSkeleton || mob instanceof Pillager);

        // Оружие (приоритет модовым предметам на высоких уровнях)
        if (mob.getMainHandItem().isEmpty() || rnd.nextFloat() < 0.45f) {
            List<Item> pool = isRanged ? RANGED_WEAPONS : MELEE_WEAPONS;
            Item chosen = pickGearItem(pool, level, rnd);
            if (chosen != null) {
                mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(chosen));
                mob.setDropChance(EquipmentSlot.MAINHAND, 0.25f);
            }
        }

        // Броня (с 1 уровня минимум 2 элемента, с 3+ — полный комплект)
        equipArmorSlot(mob, EquipmentSlot.HEAD, HELMETS, level, 0.7f, rnd);
        equipArmorSlot(mob, EquipmentSlot.CHEST, CHESTPLATES, level, 0.8f, rnd);
        if (level >= 2) equipArmorSlot(mob, EquipmentSlot.LEGS, LEGGINGS, level, 0.65f, rnd);
        if (level >= 2) equipArmorSlot(mob, EquipmentSlot.FEET, BOOTS, level, 0.65f, rnd);
    }

    private static <T extends Item> T pickGearItem(List<T> pool, int level, Random rnd) {
        if (pool.isEmpty()) return null;
        // На уровне 2+ пытаемся с 60% шансом выбрать именно модовый предмет, если он есть
        if (level >= 2 && rnd.nextFloat() < 0.6f) {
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
        if (!mob.getItemBySlot(slot).isEmpty() && rnd.nextFloat() > 0.3f) return;
        if (rnd.nextFloat() < chance + (level * 0.05f)) {
            ArmorItem item = pickGearItem(pool, level, rnd);
            if (item != null) {
                mob.setItemSlot(slot, new ItemStack(item));
                mob.setDropChance(slot, 0.15f);
            }
        }
    }

    // Сохранение сбежавшей или «обманувшей смерть» Немезиды для будущей засады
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
        // Вернется через 10-20 минут игрового времени
        rec.nextAmbushTick = level.getGameTime() + 12000 + level.random.nextInt(12000);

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

    // Спавн вернувшейся Немезиды с отрядом миньонов неподалёку от жертвы
    public static void spawnReturningNemesis(ServerPlayer target, NemesisStorage.NemesisRecord rec) {
        ServerLevel level = target.serverLevel();
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(rec.entityTypeId));
        if (!(type.create(level) instanceof Monster mob)) return;

        double angle = level.random.nextDouble() * Math.PI * 2;
        int sx = (int) (target.getX() + Math.cos(angle) * 20);
        int sz = (int) (target.getZ() + Math.sin(angle) * 20);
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

        // 2 подчинённых моба в отряд
        for (int i = 0; i < 2; i++) {
            if (type.create(level) instanceof Monster minion) {
                minion.moveTo(sx + (i == 0 ? 2 : -2), sy, sz + 1.5, 0, 0);
                minion.setTarget(target);
                level.addFreshEntity(minion);
            }
        }

        target.sendSystemMessage(Component.literal(
                "§4☠ [Немезида] §c" + rec.name + " §6[Ур. " + rec.level + "] §fвернулся из тени, чтобы свести с вами счёты!"
        ));
        target.playNotifySound(SoundEvents.WARDEN_NEARBY_CLOSER, SoundSource.HOSTILE, 0.9f, 0.7f);
    }
}
