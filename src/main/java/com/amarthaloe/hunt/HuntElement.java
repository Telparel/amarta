package com.amarthaloe.hunt;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.armortrim.TrimMaterial;
import net.minecraft.world.item.armortrim.TrimMaterials;

public enum HuntElement {
    FROST("Морозный", "Мор", "§b", 0x55FFFF, ParticleTypes.SNOWFLAKE, TrimMaterials.DIAMOND,
            "Замедляет и замораживает цель при ударе.",
            "Иммунитет к холоду. Чаще в снежных биомах."),

    FIRE("Огненный", "Огн", "§6", 0xFF6A00, ParticleTypes.FLAME, TrimMaterials.REDSTONE,
            "Поджигает цель и наносит +3 огненного урона.",
            "Иммунитет к огню. Чаще в пустынях и Незере."),

    POISON("Ядовитый", "Яд", "§a", 0x39C94A, ParticleTypes.ITEM_SLIME, TrimMaterials.EMERALD,
            "Накладывает Отравление II на 4 секунды.",
            "Невосприимчив к яду. Чаще в болотах и лесах."),

    THUNDER("Громовой", "Гром", "§e", 0xFFE63B, ParticleTypes.ELECTRIC_SPARK, TrimMaterials.GOLD,
            "25% шанс ударить безопасной молнией (+5 урона).",
            "Быстрее обычных. Чаще в горах и в грозу."),

    SHADOW("Теневой", "Тень", "§5", 0x6A1B9A, ParticleTypes.PORTAL, TrimMaterials.AMETHYST,
            "Ослепляет, иссушает и лечит владельца на 2 ХП.",
            "Накладывает слепоту. Чаще в пещерах и Энде."),

    LIGHT("Светлый", "Свет", "§f", 0xFFF3B0, ParticleTypes.END_ROD, TrimMaterials.QUARTZ,
            "+5 урона по нежити, подсветка и щит поглощения.",
            "Редкий подвид. Освещает себя и врагов.");

    public final String displayName;
    public final String shortName;
    public final String colorCode;
    public final int rgbColor;
    public final ParticleOptions particle;
    public final ResourceKey<TrimMaterial> trimMaterial;
    public final String weaponDesc;
    public final String bestiaryDesc;

    HuntElement(String displayName, String shortName, String colorCode, int rgbColor,
                ParticleOptions particle, ResourceKey<TrimMaterial> trimMaterial,
                String weaponDesc, String bestiaryDesc) {
        this.displayName = displayName;
        this.shortName = shortName;
        this.colorCode = colorCode;
        this.rgbColor = rgbColor;
        this.particle = particle;
        this.trimMaterial = trimMaterial;
        this.weaponDesc = weaponDesc;
        this.bestiaryDesc = bestiaryDesc;
    }

    public static HuntElement byName(String name) {
        for (HuntElement e : values()) {
            if (e.name().equalsIgnoreCase(name)) return e;
        }
        return null;
    }

    public enum TrophyRarity {
        COMMON("Обычный", "§f", 0.85f, Items.FLINT),
        UNCOMMON("Необычный", "§a", 0.45f, Items.BONE),
        RARE("Редкий", "§9", 0.18f, Items.PRISMARINE_SHARD),
        RELIC("Реликтовый", "§6", 0.05f, Items.AMETHYST_SHARD);

        public final String rarityLabel;
        public final String colorCode;
        public final float dropChance;
        public final Item iconItem;

        TrophyRarity(String rarityLabel, String colorCode, float dropChance, Item iconItem) {
            this.rarityLabel = rarityLabel;
            this.colorCode = colorCode;
            this.dropChance = dropChance;
            this.iconItem = iconItem;
        }
    }

    public static String materialKey(HuntSpecies species, HuntElement elem, TrophyRarity rarity) {
        return species.name() + ":" + elem.name() + ":" + rarity.name();
    }

    public static String comboKey(HuntSpecies species, HuntElement elem) {
        return species.name() + ":" + elem.name();
    }
}
