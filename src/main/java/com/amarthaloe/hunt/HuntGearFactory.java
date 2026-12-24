package com.amarthaloe.hunt;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.world.item.armortrim.TrimMaterial;
import net.minecraft.world.item.armortrim.TrimPattern;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public class HuntGearFactory {

    public static final String TAG_ELEMENT = "amarthaloe_hunt_element";
    public static final String TAG_SPECIES = "amarthaloe_hunt_species";
    public static final String TAG_TIER = "amarthaloe_hunt_tier";
    public static final String TAG_KIND = "amarthaloe_hunt_kind";

    // {COMMON, UNCOMMON, RARE, RELIC, TEMPERED, ARCH}
    public static int[] getArmorCost(EquipmentSlot slot, HuntTier tier) {
        if (tier == HuntTier.ARCH_TEMPERED) {
            return switch (slot) {
                case HEAD, FEET -> new int[]{8, 5, 2, 1, 2, 1};
                case LEGS -> new int[]{10, 6, 3, 1, 3, 1};
                case CHEST -> new int[]{12, 8, 4, 2, 3, 2};
                default -> new int[]{8, 5, 2, 1, 2, 1};
            };
        }
        if (tier == HuntTier.TEMPERED) {
            return switch (slot) {
                case HEAD, FEET -> new int[]{6, 3, 1, 0, 1, 0};
                case LEGS -> new int[]{8, 4, 2, 0, 2, 0};
                case CHEST -> new int[]{10, 5, 3, 1, 2, 0};
                default -> new int[]{6, 3, 1, 0, 1, 0};
            };
        }
        return switch (slot) {
            case HEAD, FEET -> new int[]{4, 2, 0, 0, 0, 0};
            case LEGS -> new int[]{6, 3, 1, 0, 0, 0};
            case CHEST -> new int[]{8, 4, 2, 0, 0, 0};
            default -> new int[]{4, 2, 0, 0, 0, 0};
        };
    }

    public static int[] getWeaponCost(HuntTier tier) {
        return switch (tier) {
            case ARCH_TEMPERED -> new int[]{10, 8, 5, 3, 4, 2};
            case TEMPERED -> new int[]{8, 6, 4, 2, 3, 0};
            default -> new int[]{6, 4, 3, 1, 0, 0};
        };
    }

    private static int blendColors(int elemRgb, int speciesRgb, float elemRatio) {
        float spRatio = 1.0f - elemRatio;
        int r = (int) (((elemRgb >> 16) & 0xFF) * elemRatio + ((speciesRgb >> 16) & 0xFF) * spRatio);
        int g = (int) (((elemRgb >> 8) & 0xFF) * elemRatio + ((speciesRgb >> 8) & 0xFF) * spRatio);
        int b = (int) ((elemRgb & 0xFF) * elemRatio + (speciesRgb & 0xFF) * spRatio);
        return (Math.clamp(r, 0, 255) << 16) | (Math.clamp(g, 0, 255) << 8) | Math.clamp(b, 0, 255);
    }

    public static ItemStack createArmor(RegistryAccess access, HuntSpecies species, HuntElement elem, HuntTier tier, EquipmentSlot slot) {
        Item base;
        String slotRu;
        double baseArmor;
        int baseDur;

        switch (slot) {
            case HEAD -> { base = Items.LEATHER_HELMET; slotRu = "Шлем"; baseArmor = 3.0; baseDur = 480; }
            case CHEST -> { base = Items.LEATHER_CHESTPLATE; slotRu = "Нагрудник"; baseArmor = 8.0; baseDur = 720; }
            case LEGS -> { base = Items.LEATHER_LEGGINGS; slotRu = "Поножи"; baseArmor = 6.0; baseDur = 650; }
            default -> { base = Items.LEATHER_BOOTS; slotRu = "Ботинки"; baseArmor = 3.0; baseDur = 540; }
        }

        double armorVal = Math.round(baseArmor * species.tierMult * tier.armorMult * 2.0) / 2.0;
        double toughVal = Math.round(2.0 * species.tierMult * tier.toughMult * 2.0) / 2.0;
        int durability = (int) (baseDur * species.tierMult * tier.durabilityMult);
        double bonusVal = species.bonusValue * tier.speciesBonusMult;

        ItemStack stack = new ItemStack(base);
        stack.set(DataComponents.CUSTOM_NAME,
                Component.literal(tier.prefix + elem.colorCode + elem.displayName + " " + slotRu + " " + species.genitiveName)
                        .withStyle(s -> s.withItalic(false)));
        stack.set(DataComponents.DYED_COLOR, new DyedItemColor(blendColors(elem.rgbColor, species.baseRgb, tier.dyeElemRatio), false));
        stack.set(DataComponents.MAX_DAMAGE, durability);
        stack.set(DataComponents.RARITY, tier.itemRarity);
        if (tier.hasArmorGlint) {
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }

        Optional<Holder.Reference<TrimMaterial>> mat = access.registryOrThrow(Registries.TRIM_MATERIAL).getHolder(elem.trimMaterial);
        Optional<Holder.Reference<TrimPattern>> pat = access.registryOrThrow(Registries.TRIM_PATTERN).getHolder(species.trimPattern);
        if (mat.isPresent() && pat.isPresent()) {
            stack.set(DataComponents.TRIM, new ArmorTrim(mat.get(), pat.get()));
        }

        EquipmentSlotGroup group = EquipmentSlotGroup.bySlot(slot);
        ItemAttributeModifiers mods = ItemAttributeModifiers.builder()
                .add(Attributes.ARMOR, new AttributeModifier(
                        ResourceLocation.fromNamespaceAndPath("amarthaloe", "hunt_armor_" + slot.getName()),
                        armorVal, AttributeModifier.Operation.ADD_VALUE), group)
                .add(Attributes.ARMOR_TOUGHNESS, new AttributeModifier(
                        ResourceLocation.fromNamespaceAndPath("amarthaloe", "hunt_tough_" + slot.getName()),
                        toughVal, AttributeModifier.Operation.ADD_VALUE), group)
                .add(species.bonusAttribute, new AttributeModifier(
                        ResourceLocation.fromNamespaceAndPath("amarthaloe", "hunt_species_" + slot.getName()),
                        bonusVal, species.bonusOp), group)
                .build();
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, mods);

        List<Component> lore = new ArrayList<>();
        lore.add(Component.literal("§7Тир: " + tier.colorCode + tier.displayName + " §8• " + species.dimensionLabel).withStyle(s -> s.withItalic(false)));
        lore.add(Component.literal("§7Вид: §f" + species.displayName + " §8| §7Стихия: " + elem.colorCode + elem.displayName).withStyle(s -> s.withItalic(false)));
        lore.add(Component.literal("§6(2/4 стихии) §7" + elem.armor2Desc).withStyle(s -> s.withItalic(false)));
        lore.add(Component.literal("§6(4/4 стихии) §f" + elem.getArmor4Desc(tier)).withStyle(s -> s.withItalic(false)));
        lore.add(Component.literal("§a(4/4 " + species.genitiveName + ") §f" + species.setBonusName + ": §7" + species.setBonusDesc).withStyle(s -> s.withItalic(false)));
        stack.set(DataComponents.LORE, new ItemLore(lore));

        CompoundTag tag = new CompoundTag();
        tag.putString(TAG_ELEMENT, elem.name());
        tag.putString(TAG_SPECIES, species.name());
        tag.putString(TAG_TIER, tier.name());
        tag.putString(TAG_KIND, "armor");
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

        return stack;
    }

    public static ItemStack createWeapon(HuntSpecies species, HuntElement elem, HuntTier tier) {
        ItemStack stack = new ItemStack(species.weaponBase);
        String star = tier == HuntTier.NORMAL ? "★ " : tier.prefix;
        stack.set(DataComponents.CUSTOM_NAME,
                Component.literal(star + elem.colorCode + elem.displayName + " " + species.weaponNoun + " " + species.genitiveName)
                        .withStyle(s -> s.withItalic(false)));
        // Обязательно 1 перед MAX_DAMAGE, чтобы предметы вроде BLAZE_ROD не вызывали ошибку
        stack.set(DataComponents.MAX_STACK_SIZE, 1);
        stack.set(DataComponents.MAX_DAMAGE, (int) (1600 * species.tierMult * tier.durabilityMult));
        stack.set(DataComponents.RARITY, tier.itemRarity);
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);

        double dmg = species.weaponDmg + tier.weaponDmgBonus;

        ItemAttributeModifiers mods = ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(
                        ResourceLocation.fromNamespaceAndPath("amarthaloe", "hunt_weapon_dmg"),
                        dmg, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(
                        ResourceLocation.fromNamespaceAndPath("amarthaloe", "hunt_weapon_spd"),
                        species.weaponSpd, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, mods);

        String cdSec = String.format(Locale.ROOT, "%.1f", tier.weaponCooldownTicks / 20.0);
        String tierNote = tier == HuntTier.ARCH_TEMPERED ? " §c(Архи-сила)" : (tier == HuntTier.TEMPERED ? " §d(Усиленный)" : "");

        List<Component> lore = new ArrayList<>();
        lore.add(Component.literal("§7Тир: " + tier.colorCode + tier.displayName + " §8• " + species.dimensionLabel).withStyle(s -> s.withItalic(false)));
        lore.add(Component.literal("§7Вид: §f" + species.displayName + " §8| §7Стихия: " + elem.colorCode + elem.displayName).withStyle(s -> s.withItalic(false)));
        lore.add(Component.literal("§eЭффект: §f" + elem.weaponDesc + tierNote).withStyle(s -> s.withItalic(false)));
        lore.add(Component.literal("§8Перезарядка эффекта: " + cdSec + " сек.").withStyle(s -> s.withItalic(false)));
        stack.set(DataComponents.LORE, new ItemLore(lore));

        CompoundTag tag = new CompoundTag();
        tag.putString(TAG_ELEMENT, elem.name());
        tag.putString(TAG_SPECIES, species.name());
        tag.putString(TAG_TIER, tier.name());
        tag.putString(TAG_KIND, "weapon");
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

        return stack;
    }

    public static HuntElement getItemElement(ItemStack stack, String expectedKind) {
        CompoundTag tag = getHuntTag(stack, expectedKind);
        return tag == null ? null : HuntElement.byName(tag.getString(TAG_ELEMENT));
    }

    public static HuntSpecies getItemSpecies(ItemStack stack, String expectedKind) {
        CompoundTag tag = getHuntTag(stack, expectedKind);
        return tag == null ? null : HuntSpecies.byName(tag.getString(TAG_SPECIES));
    }

    public static HuntTier getItemTier(ItemStack stack, String expectedKind) {
        CompoundTag tag = getHuntTag(stack, expectedKind);
        return tag == null ? HuntTier.NORMAL : HuntTier.byName(tag.getString(TAG_TIER));
    }

    private static CompoundTag getHuntTag(ItemStack stack, String expectedKind) {
        if (stack.isEmpty()) return null;
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return null;
        CompoundTag tag = cd.copyTag();
        return expectedKind.equals(tag.getString(TAG_KIND)) ? tag : null;
    }
}
