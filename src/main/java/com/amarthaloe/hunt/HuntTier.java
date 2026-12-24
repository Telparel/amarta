package com.amarthaloe.hunt;

import net.minecraft.world.item.Rarity;

public enum HuntTier {
    NORMAL("Обычный", "Обыч.", "", "", "§7",
            1.25, 1.15, 0.0, 0.0, 0.90f, 1.25f,
            1.0, 1.0, 1.0, 1.0, 0.0, 40L, 0.55f,
            Rarity.UNCOMMON, false),

    TEMPERED("Закалённый", "Закал.", "§d◈ Закал. ", "§d◈", "§d",
            2.50, 1.65, 6.0, 0.30, 1.10f, 1.35f,
            1.25, 1.35, 1.60, 1.40, 3.0, 30L, 0.72f,
            Rarity.RARE, true),

    ARCH_TEMPERED("Архизакалённый", "Архи", "§4♛ Архи-", "§4♛", "§c",
            4.50, 2.25, 12.0, 0.60, 1.25f, 1.50f,
            1.50, 1.75, 2.50, 1.85, 6.5, 20L, 0.88f,
            Rarity.EPIC, true);

    public final String displayName;
    public final String shortName;
    public final String prefix;
    public final String badge;
    public final String colorCode;

    public final double mobHpMult;
    public final double mobDmgMult;
    public final double mobArmorBonus;
    public final double mobKbResist;
    public final float minScale;
    public final float maxScale;

    public final double armorMult;
    public final double toughMult;
    public final double durabilityMult;
    public final double speciesBonusMult;
    public final double weaponDmgBonus;
    public final long weaponCooldownTicks;
    public final float dyeElemRatio;
    public final Rarity itemRarity;
    public final boolean hasArmorGlint;

    HuntTier(String displayName, String shortName, String prefix, String badge, String colorCode,
             double mobHpMult, double mobDmgMult, double mobArmorBonus, double mobKbResist,
             float minScale, float maxScale,
             double armorMult, double toughMult, double durabilityMult, double speciesBonusMult,
             double weaponDmgBonus, long weaponCooldownTicks, float dyeElemRatio,
             Rarity itemRarity, boolean hasArmorGlint) {
        this.displayName = displayName;
        this.shortName = shortName;
        this.prefix = prefix;
        this.badge = badge;
        this.colorCode = colorCode;
        this.mobHpMult = mobHpMult;
        this.mobDmgMult = mobDmgMult;
        this.mobArmorBonus = mobArmorBonus;
        this.mobKbResist = mobKbResist;
        this.minScale = minScale;
        this.maxScale = maxScale;
        this.armorMult = armorMult;
        this.toughMult = toughMult;
        this.durabilityMult = durabilityMult;
        this.speciesBonusMult = speciesBonusMult;
        this.weaponDmgBonus = weaponDmgBonus;
        this.weaponCooldownTicks = weaponCooldownTicks;
        this.dyeElemRatio = dyeElemRatio;
        this.itemRarity = itemRarity;
        this.hasArmorGlint = hasArmorGlint;
    }

    public static HuntTier byName(String name) {
        if (name == null || name.isEmpty()) return NORMAL;
        for (HuntTier t : values()) {
            if (t.name().equalsIgnoreCase(name)) return t;
        }
        return NORMAL;
    }
}
