package com.amarthaloe.hunt;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.armortrim.TrimMaterial;
import net.minecraft.world.item.armortrim.TrimMaterials;
import net.minecraft.world.item.armortrim.TrimPattern;
import net.minecraft.world.item.armortrim.TrimPatterns;

public enum HuntElement {
    FROST("Морозный", "§b", 0x55FFFF, ParticleTypes.SNOWFLAKE,
            TrimMaterials.DIAMOND, TrimPatterns.TIDE,
            Items.DIAMOND_SWORD, "Ледяной Жнец",
            "Замедляет и замораживает цель при ударе.",
            "Иммунитет к холоду. Встречается в снежных биомах и ночью."),

    FIRE("Огненный", "§6", 0xFF6A00, ParticleTypes.FLAME,
            TrimMaterials.GOLD, TrimPatterns.WILD,
            Items.GOLDEN_SWORD, "Клинок Пепла",
            "Поджигает цель и наносит +3 огненного урона.",
            "Иммунитет к огню. Обитает в пустынях, саваннах и Незере."),

    POISON("Ядовитый", "§a", 0x39C94A, ParticleTypes.ITEM_SLIME,
            TrimMaterials.EMERALD, TrimPatterns.SENTRY,
            Items.IRON_SWORD, "Ядовитое Жало",
            "Накладывает Отравление II на 4 секунды.",
            "Невосприимчив к яду. Любит болота, джунгли и леса."),

    THUNDER("Громовой", "§e", 0xFFE63B, ParticleTypes.ELECTRIC_SPARK,
            TrimMaterials.QUARTZ, TrimPatterns.SPIRE,
            Items.DIAMOND_AXE, "Громобой",
            "25% шанс ударить безопасной молнией (+5 урона).",
            "Быстрее обычных. Чаще появляется в горах, на равнинах и в грозу."),

    SHADOW("Теневой", "§5", 0x6A1B9A, ParticleTypes.PORTAL,
            TrimMaterials.AMETHYST, TrimPatterns.SILENCE,
            Items.NETHERITE_SWORD, "Сумеречный Клык",
            "Ослепляет, иссушает и лечит владельца на 2 ХП.",
            "Накладывает слепоту. Обитает в пещерах, Энде и в глубокой темноте."),

    LIGHT("Светлый", "§f", 0xFFF3B0, ParticleTypes.END_ROD,
            TrimMaterials.GOLD, TrimPatterns.VEX,
            Items.DIAMOND_SWORD, "Рассветный Страж",
            "+5 урона по нежити, подсветка цели и щит поглощения.",
            "Редкий подвид. Освещает себя и ослабляет неподготовленных.");

    public final String displayName;
    public final String colorCode;
    public final int rgbColor;
    public final ParticleOptions particle;
    public final ResourceKey<TrimMaterial> trimMaterial;
    public final ResourceKey<TrimPattern> trimPattern;
    public final Item weaponBase;
    public final String weaponName;
    public final String weaponDesc;
    public final String bestiaryDesc;

    HuntElement(String displayName, String colorCode, int rgbColor, ParticleOptions particle,
                ResourceKey<TrimMaterial> trimMaterial, ResourceKey<TrimPattern> trimPattern,
                Item weaponBase, String weaponName, String weaponDesc, String bestiaryDesc) {
        this.displayName = displayName;
        this.colorCode = colorCode;
        this.rgbColor = rgbColor;
        this.particle = particle;
        this.trimMaterial = trimMaterial;
        this.trimPattern = trimPattern;
        this.weaponBase = weaponBase;
        this.weaponName = weaponName;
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
        COMMON("Чешуя", "Обычный", "§f", 0.85f, Items.FLINT),
        UNCOMMON("Клык", "Необычный", "§a", 0.45f, Items.BONE),
        RARE("Коготь", "Редкий", "§9", 0.18f, Items.PRISMARINE_SHARD),
        RELIC("Ядро", "Реликтовый", "§6", 0.05f, Items.AMETHYST_SHARD);

        public final String itemName;
        public final String rarityLabel;
        public final String colorCode;
        public final float dropChance;
        public final Item iconItem;

        TrophyRarity(String itemName, String rarityLabel, String colorCode, float dropChance, Item iconItem) {
            this.itemName = itemName;
            this.rarityLabel = rarityLabel;
            this.colorCode = colorCode;
            this.dropChance = dropChance;
            this.iconItem = iconItem;
        }
    }

    public static String materialKey(HuntElement elem, TrophyRarity rarity) {
        return elem.name() + ":" + rarity.name();
    }
}
