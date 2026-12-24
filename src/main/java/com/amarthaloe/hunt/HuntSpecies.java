package com.amarthaloe.hunt;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.armortrim.TrimPattern;
import net.minecraft.world.item.armortrim.TrimPatterns;

import java.util.Locale;

public enum HuntSpecies {
    // --- ВЕРХНИЙ МИР (Тир 1) ---
    ZOMBIE("Зомби", "Зомби", "Верхний мир", 0x4A7043, TrimPatterns.WILD, 1.0,
            new String[]{"Плоть", "Клык", "Ребро", "Сердце"},
            Items.IRON_SWORD, "Тесак", 8.0, -2.4,
            Attributes.MAX_HEALTH, 1.0, AttributeModifier.Operation.ADD_VALUE, "+ХП за часть",
            "Жажда плоти", "Убийство: +сытость и +1–2 ХП",
            "Выносливая нежить (вкл. кадавров и утопленников)."),

    SKELETON("Скелет", "Скелета", "Верхний мир", 0xCFCFCF, TrimPatterns.RIB, 1.0,
            new String[]{"Кость", "Фаланга", "Череп", "Ядро"},
            Items.BOW, "Лук", 8.0, -2.2,
            Attributes.ATTACK_SPEED, 0.04, AttributeModifier.Operation.ADD_MULTIPLIED_BASE, "+скор. атаки",
            "Меткий глаз", "+20/30/40% урона снарядами",
            "Меткий стрелок (вкл. зимогоров и болотников)."),

    SPIDER("Паук", "Паука", "Верхний мир", 0x3B2B3D, TrimPatterns.EYE, 1.0,
            new String[]{"Хитин", "Жвала", "Железа", "Ядро"},
            Items.DIAMOND_SWORD, "Жало", 7.5, -2.0,
            Attributes.MOVEMENT_SPEED, 0.04, AttributeModifier.Operation.ADD_MULTIPLIED_BASE, "+скорости",
            "Ловчий", "Прыгучесть I–II, парение (Shift)",
            "Быстрый хищник (вкл. пещерных пауков)."),

    CREEPER("Крипер", "Крипера", "Верхний мир", 0x3FA33C, TrimPatterns.COAST, 1.0,
            new String[]{"Прах", "Кожа", "Капсула", "Ядро"},
            Items.IRON_AXE, "Крушитель", 9.5, -2.8,
            Attributes.KNOCKBACK_RESISTANCE, 0.08, AttributeModifier.Operation.ADD_VALUE, "+сопр. отбр.",
            "Сапёр", "-50/65/80% урона от взрывов",
            "Взрывоопасный охотник из засады."),

    ILLAGER("Разбойник", "Разбойника", "Верхний мир", 0x5C6B73, TrimPatterns.SENTRY, 1.0,
            new String[]{"Ткань", "Пряжка", "Знамя", "Печать"},
            Items.IRON_AXE, "Секира", 9.5, -2.7,
            Attributes.ATTACK_DAMAGE, 0.5, AttributeModifier.Operation.ADD_VALUE, "+урона",
            "Налётчик", "+15/22/30% урона в ближнем бою",
            "Опасный рейдер (вкл. поборников и вызывателей)."),

    WITCH("Ведьма", "Ведьмы", "Верхний мир", 0x4E2A66, TrimPatterns.VEX, 1.0,
            new String[]{"Пыльца", "Колба", "Амулет", "Эссенция"},
            Items.GOLDEN_SWORD, "Ритуальник", 8.0, -2.2,
            Attributes.LUCK, 0.5, AttributeModifier.Operation.ADD_VALUE, "+удачи",
            "Алхимик", "Удача I–II, -30/45/60% урона магии",
            "Мастер ядов и проклятий."),

    PHANTOM("Фантом", "Фантома", "Верхний мир", 0x2F4B7C, TrimPatterns.WAYFINDER, 1.05,
            new String[]{"Мембрана", "Крыло", "Коготь", "Ядро"},
            Items.DIAMOND_SWORD, "Коса", 8.5, -2.1,
            Attributes.SAFE_FALL_DISTANCE, 1.5, AttributeModifier.Operation.ADD_VALUE, "-урон падения",
            "Небесная тень", "Плавное падение и Скорость ночью",
            "Ночной небесный хищник."),

    // --- НЕЗЕР И ЭНДЕРМЕН (Тир 2) ---
    ENDERMAN("Эндермен", "Эндермена", "Все миры", 0x1A1026, TrimPatterns.SILENCE, 1.15,
            new String[]{"Пыль", "Осколок", "Пластина", "Око"},
            Items.NETHERITE_SWORD, "Клинок", 9.5, -2.2,
            Attributes.ENTITY_INTERACTION_RANGE, 0.25, AttributeModifier.Operation.ADD_VALUE, "+дальн. удара",
            "Странник", "-50% падения, 15/22/30% уклон от стрел",
            "Странник измерений с длинными конечностями."),

    BLAZE("Ифрит", "Ифрита", "Незер", 0xD98218, TrimPatterns.DUNE, 1.15,
            new String[]{"Пепел", "Стержень", "Панцирь", "Ядро"},
            Items.BLAZE_ROD, "Жезл", 9.5, -2.3,
            Attributes.ATTACK_DAMAGE, 0.75, AttributeModifier.Operation.ADD_VALUE, "+урона",
            "Огненный вихрь", "+20/30/40% по горящим, парение (Shift)",
            "Огненный дух адских крепостей."),

    WITHER_SKELETON("Визер-скелет", "Визера", "Незер", 0x262626, TrimPatterns.WARD, 1.2,
            new String[]{"Уголь", "Ребро", "Кость", "Череп"},
            Items.NETHERITE_SWORD, "Клеймор", 10.5, -2.5,
            Attributes.MAX_HEALTH, 1.5, AttributeModifier.Operation.ADD_VALUE, "+ХП за часть",
            "Проклятие", "25/35/45% наложить Иссушение вблизи",
            "Высокий страж крепостей Незера."),

    PIGLIN("Пиглин", "Пиглина", "Незер", 0xB86B4B, TrimPatterns.SNOUT, 1.15,
            new String[]{"Шкура", "Клык", "Слиток", "Медальон"},
            Items.GOLDEN_AXE, "Топор", 11.0, -2.8,
            Attributes.ATTACK_DAMAGE, 0.85, AttributeModifier.Operation.ADD_VALUE, "+урона",
            "Золотая ярость", "+20/30/40% по целям (ХП выше 85%)",
            "Воин Незера (вкл. брутальных и зомби)."),

    GHAST("Гаст", "Гаста", "Незер", 0xE6E2DC, TrimPatterns.HOST, 1.15,
            new String[]{"Ткань", "Щупальце", "Слеза", "Сердце"},
            Items.TRIDENT, "Копьё", 9.5, -2.4,
            Attributes.STEP_HEIGHT, 0.25, AttributeModifier.Operation.ADD_VALUE, "+высота шага",
            "Призрак", "Прыгучесть, парение, Реген. в Незере",
            "Парящий гигант над лавовыми морями."),

    HOGLIN("Хоглин", "Хоглина", "Незер", 0x8F4F43, TrimPatterns.RAISER, 1.2,
            new String[]{"Кожа", "Бивень", "Пластина", "Сердце"},
            Items.MACE, "Молот", 11.5, -3.0,
            Attributes.KNOCKBACK_RESISTANCE, 0.12, AttributeModifier.Operation.ADD_VALUE, "+сопр. отбр.",
            "Несокрушимый", "Сопр. I, -15/22/30% урона вблизи",
            "Свирепый зверь багровых лесов (вкл. зоглинов)."),

    // --- ЭНД (Тир 3) ---
    SHULKER("Шалкер", "Шалкера", "Энд", 0x8C5E8F, TrimPatterns.SPIRE, 1.3,
            new String[]{"Скорлупа", "Панцирь", "Кристалл", "Ядро"},
            Items.NETHERITE_AXE, "Алебарда", 12.0, -2.8,
            Attributes.ARMOR_TOUGHNESS, 1.0, AttributeModifier.Operation.ADD_VALUE, "+твёрдость",
            "Левитац. панцирь", "Сопр. I–II, 25/35/45% Левитация в ответ",
            "Бронированный страж городов Энда.");

    public final String displayName;
    public final String genitiveName;
    public final String dimensionLabel;
    public final int baseRgb;
    public final ResourceKey<TrimPattern> trimPattern;
    public final double tierMult;
    public final String[] lootNames;
    public final Item weaponBase;
    public final String weaponNoun;
    public final double weaponDmg;
    public final double weaponSpd;
    public final Holder<Attribute> bonusAttribute;
    public final double bonusValue;
    public final AttributeModifier.Operation bonusOp;
    public final String bonusDesc;
    public final String setBonusName;
    public final String setBonusDesc;
    public final String description;

    HuntSpecies(String displayName, String genitiveName, String dimensionLabel, int baseRgb,
                ResourceKey<TrimPattern> trimPattern, double tierMult, String[] lootNames,
                Item weaponBase, String weaponNoun, double weaponDmg, double weaponSpd,
                Holder<Attribute> bonusAttribute, double bonusValue, AttributeModifier.Operation bonusOp,
                String bonusDesc, String setBonusName, String setBonusDesc, String description) {
        this.displayName = displayName;
        this.genitiveName = genitiveName;
        this.dimensionLabel = dimensionLabel;
        this.baseRgb = baseRgb;
        this.trimPattern = trimPattern;
        this.tierMult = tierMult;
        this.lootNames = lootNames;
        this.weaponBase = weaponBase;
        this.weaponNoun = weaponNoun;
        this.weaponDmg = weaponDmg;
        this.weaponSpd = weaponSpd;
        this.bonusAttribute = bonusAttribute;
        this.bonusValue = bonusValue;
        this.bonusOp = bonusOp;
        this.bonusDesc = bonusDesc;
        this.setBonusName = setBonusName;
        this.setBonusDesc = setBonusDesc;
        this.description = description;
    }

    public String getLootName(HuntElement.TrophyRarity rarity) {
        if (rarity == HuntElement.TrophyRarity.TEMPERED) {
            return "Закал. " + lootNames[3].toLowerCase(Locale.ROOT);
        }
        if (rarity == HuntElement.TrophyRarity.ARCH) {
            return "Архи-" + lootNames[3].toLowerCase(Locale.ROOT);
        }
        return lootNames[rarity.ordinal()];
    }

    public static HuntSpecies byName(String name) {
        for (HuntSpecies s : values()) {
            if (s.name().equalsIgnoreCase(name)) return s;
        }
        return null;
    }

    public static HuntSpecies fromEntity(Entity entity) {
        if (entity == null) return null;
        EntityType<?> t = entity.getType();
        if (t == EntityType.ZOMBIE || t == EntityType.HUSK || t == EntityType.DROWNED || t == EntityType.ZOMBIE_VILLAGER) return ZOMBIE;
        if (t == EntityType.SKELETON || t == EntityType.STRAY || t == EntityType.BOGGED) return SKELETON;
        if (t == EntityType.SPIDER || t == EntityType.CAVE_SPIDER) return SPIDER;
        if (t == EntityType.CREEPER) return CREEPER;
        if (t == EntityType.PILLAGER || t == EntityType.VINDICATOR || t == EntityType.EVOKER) return ILLAGER;
        if (t == EntityType.WITCH) return WITCH;
        if (t == EntityType.PHANTOM) return PHANTOM;
        if (t == EntityType.ENDERMAN) return ENDERMAN;
        if (t == EntityType.BLAZE) return BLAZE;
        if (t == EntityType.WITHER_SKELETON) return WITHER_SKELETON;
        if (t == EntityType.PIGLIN || t == EntityType.PIGLIN_BRUTE || t == EntityType.ZOMBIFIED_PIGLIN) return PIGLIN;
        if (t == EntityType.GHAST) return GHAST;
        if (t == EntityType.HOGLIN || t == EntityType.ZOGLIN) return HOGLIN;
        if (t == EntityType.SHULKER) return SHULKER;
        return null;
    }
}
