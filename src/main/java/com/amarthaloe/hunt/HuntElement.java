package com.amarthaloe.hunt;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.armortrim.TrimMaterial;
import net.minecraft.world.item.armortrim.TrimMaterials;

public enum HuntElement {
    FROST("Морозный", "Мор", "§b", 0x55FFFF, ParticleTypes.SNOWFLAKE, TrimMaterials.DIAMOND,
            ChatFormatting.DARK_AQUA, "Бирюзовый", ChatFormatting.BLUE, "Синий",
            "Замедляет и замораживает цель при ударе.",
            "Иммунитет к холоду. Чаще в снежных биомах.",
            "-40% от мороза, шипы холода",
            "Сопр. I, иммун. холода, +15% по замедл.",
            "Сопр. I, иммун. холода, +25% по замедл.",
            "Сопр. II, иммун. холода, +35% по замедл."),

    FIRE("Огненный", "Огн", "§6", 0xFF6A00, ParticleTypes.FLAME, TrimMaterials.REDSTONE,
            ChatFormatting.RED, "Красный", ChatFormatting.DARK_RED, "Багровый",
            "Поджигает цель и наносит доп. огненный урон.",
            "Иммунитет к огню. Чаще в пустынях и Незере.",
            "-40% от огня, Огнестойкость",
            "Поджог врагов, Сила I в огне/Незере",
            "Поджог врагов, Сила II в огне/Незере",
            "Сила I всегда (II в огне/Незере), поджог"),

    POISON("Ядовитый", "Яд", "§a", 0x39C94A, ParticleTypes.ITEM_SLIME, TrimMaterials.EMERALD,
            ChatFormatting.GREEN, "Зелёный", ChatFormatting.DARK_GREEN, "Изумрудный",
            "Накладывает сильное Отравление.",
            "Невосприимчив к яду. Чаще в болотах и лесах.",
            "-40% от яда, шипы отравления",
            "Снятие яда/голода, Регенерация I",
            "Снятие яда/голода, Реген. I, +10% по отравл.",
            "Снятие яда/голода, Реген. II (ХП ниже 50%)"),

    THUNDER("Громовой", "Гром", "§e", 0xFFE63B, ParticleTypes.ELECTRIC_SPARK, TrimMaterials.GOLD,
            ChatFormatting.YELLOW, "Жёлтый", ChatFormatting.AQUA, "Голубой",
            "Шанс ударить безопасной молнией.",
            "Быстрее обычных. Чаще в горах и в грозу.",
            "-40% от грома, Скорость I",
            "Иммун. молнии, Спешка I",
            "Иммун. молнии, Скорость II, Спешка I",
            "Иммун. молнии, Скор. II, Спешка II, 15% уклон."),

    SHADOW("Теневой", "Тень", "§5", 0x6A1B9A, ParticleTypes.PORTAL, TrimMaterials.AMETHYST,
            ChatFormatting.LIGHT_PURPLE, "Сиреневый", ChatFormatting.DARK_PURPLE, "Фиолетовый",
            "Ослепляет, иссушает и лечит владельца.",
            "Накладывает слепоту. Чаще в пещерах и Энде.",
            "-40% от тени, Ночное зрение",
            "Иммун. слеп./иссуш., Сила I в тьме, +1 ХП/килл",
            "Сила I и невидим. (Shift) в тьме, +1.5 ХП/килл",
            "Сила II и невидим. (Shift) в тьме, +2 ХП/килл"),

    LIGHT("Светлый", "Свет", "§f", 0xFFF3B0, ParticleTypes.END_ROD, TrimMaterials.QUARTZ,
            ChatFormatting.WHITE, "Белый", ChatFormatting.GOLD, "Золотой",
            "Доп. урон по нежити/тени, подсветка и щит.",
            "Редкий подвид. Освещает себя и врагов.",
            "-40% от света, +20% по нежити/тени",
            "Подсветка врагов (12б), Поглощение I/15с",
            "Подсветка врагов (14б), Поглощение II/15с",
            "Подсветка, Поглощение III/15с, хил на свету");

    public final String displayName;
    public final String shortName;
    public final String colorCode;
    public final int rgbColor;
    public final ParticleOptions particle;
    public final ResourceKey<TrimMaterial> trimMaterial;
    public final ChatFormatting temperedGlow;
    public final String temperedGlowName;
    public final ChatFormatting archGlow;
    public final String archGlowName;
    public final String weaponDesc;
    public final String bestiaryDesc;
    public final String armor2Desc;
    public final String armor4Normal;
    public final String armor4Tempered;
    public final String armor4Arch;

    HuntElement(String displayName, String shortName, String colorCode, int rgbColor,
                ParticleOptions particle, ResourceKey<TrimMaterial> trimMaterial,
                ChatFormatting temperedGlow, String temperedGlowName,
                ChatFormatting archGlow, String archGlowName,
                String weaponDesc, String bestiaryDesc,
                String armor2Desc, String armor4Normal, String armor4Tempered, String armor4Arch) {
        this.displayName = displayName;
        this.shortName = shortName;
        this.colorCode = colorCode;
        this.rgbColor = rgbColor;
        this.particle = particle;
        this.trimMaterial = trimMaterial;
        this.temperedGlow = temperedGlow;
        this.temperedGlowName = temperedGlowName;
        this.archGlow = archGlow;
        this.archGlowName = archGlowName;
        this.weaponDesc = weaponDesc;
        this.bestiaryDesc = bestiaryDesc;
        this.armor2Desc = armor2Desc;
        this.armor4Normal = armor4Normal;
        this.armor4Tempered = armor4Tempered;
        this.armor4Arch = armor4Arch;
    }

    public ChatFormatting getGlowColor(HuntTier tier) {
        return tier == HuntTier.ARCH_TEMPERED ? archGlow : temperedGlow;
    }

    public String getGlowLabel(HuntTier tier) {
        if (tier == HuntTier.ARCH_TEMPERED) return archGlow + archGlowName;
        if (tier == HuntTier.TEMPERED) return temperedGlow + temperedGlowName;
        return "§8Нет";
    }

    public String getArmor4Desc(HuntTier tier) {
        return switch (tier) {
            case ARCH_TEMPERED -> armor4Arch;
            case TEMPERED -> armor4Tempered;
            default -> armor4Normal;
        };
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
        RELIC("Реликтовый", "§6", 0.05f, Items.AMETHYST_SHARD),
        TEMPERED("Закалённый трофей", "§d", 0.0f, Items.ECHO_SHARD),
        ARCH("Архи-трофей", "§c", 0.0f, Items.NETHER_STAR);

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

    public static String comboKey(HuntSpecies species, HuntElement elem, HuntTier tier) {
        if (tier == HuntTier.NORMAL) return species.name() + ":" + elem.name();
        return species.name() + ":" + elem.name() + ":" + tier.name();
    }
}
