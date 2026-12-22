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
import java.util.Optional;

public class HuntGearFactory {

    public static final String TAG_ELEMENT = "amarthaloe_hunt_element";
    public static final String TAG_SPECIES = "amarthaloe_hunt_species";
    public static final String TAG_KIND = "amarthaloe_hunt_kind";

    public static int[] getArmorCost(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD, FEET -> new int[]{4, 2, 0, 0};
            case LEGS -> new int[]{6, 3, 1, 0};
            case CHEST -> new int[]{8, 4, 2, 0};
            default -> new int[]{4, 2, 0, 0};
        };
    }

    public static int[] getWeaponCost() {
        return new int[]{6, 4, 3, 1};
    }

    private static int blendColors(int elemRgb, int speciesRgb, float elemRatio) {
        float spRatio = 1.0f - elemRatio;
        int r = (int) (((elemRgb >> 16) & 0xFF) * elemRatio + ((speciesRgb >> 16) & 0xFF) * spRatio);
        int g = (int) (((elemRgb >> 8) & 0xFF) * elemRatio + ((speciesRgb >> 8) & 0xFF) * spRatio);
        int b = (int) ((elemRgb & 0xFF) * elemRatio + (speciesRgb & 0xFF) * spRatio);
        return (Math.clamp(r, 0, 255) << 16) | (Math.clamp(g, 0, 255) << 8) | Math.clamp(b, 0, 255);
    }

    public static ItemStack createArmor(RegistryAccess access, HuntSpecies species, HuntElement elem, EquipmentSlot slot) {
        Item base;
        String slotRu;
        double armorVal;
        int durability;

        switch (slot) {
            case HEAD -> { base = Items.LEATHER_HELMET; slotRu = "Шлем"; armorVal = 3.0 * species.tierMult; durability = (int) (480 * species.tierMult); }
            case CHEST -> { base = Items.LEATHER_CHESTPLATE; slotRu = "Нагрудник"; armorVal = 8.0 * species.tierMult; durability = (int) (720 * species.tierMult); }
            case LEGS -> { base = Items.LEATHER_LEGGINGS; slotRu = "Поножи"; armorVal = 6.0 * species.tierMult; durability = (int) (650 * species.tierMult); }
            default -> { base = Items.LEATHER_BOOTS; slotRu = "Ботинки"; armorVal = 3.0 * species.tierMult; durability = (int) (540 * species.tierMult); }
        }

        ItemStack stack = new ItemStack(base);
        stack.set(DataComponents.CUSTOM_NAME,
                Component.literal(elem.colorCode + elem.displayName + " " + slotRu + " " + species.genitiveName).withStyle(s -> s.withItalic(false)));
        stack.set(DataComponents.DYED_COLOR, new DyedItemColor(blendColors(elem.rgbColor, species.baseRgb, 0.55f), false));
        stack.set(DataComponents.MAX_DAMAGE, durability);

        // Узор от вида монстра + материал от стихии = уникальный вид для каждой из 84 комбинаций
        Optional<Holder.Reference<TrimMaterial>> mat = access.registryOrThrow(Registries.TRIM_MATERIAL).getHolder(elem.trimMaterial);
        Optional<Holder.Reference<TrimPattern>> pat = access.registryOrThrow(Registries.TRIM_PATTERN).getHolder(species.trimPattern);
        if (mat.isPresent() && pat.isPresent()) {
            stack.set(DataComponents.TRIM, new ArmorTrim(mat.get(), pat.get()));
        }

        EquipmentSlotGroup group = EquipmentSlotGroup.bySlot(slot);
        ItemAttributeModifiers mods = ItemAttributeModifiers.builder()
                .add(Attributes.ARMOR, new AttributeModifier(
                        ResourceLocation.fromNamespaceAndPath("amarthaloe", "hunt_armor_" + slot.getName()),
                        Math.round(armorVal * 2.0) / 2.0, AttributeModifier.Operation.ADD_VALUE), group)
                .add(Attributes.ARMOR_TOUGHNESS, new AttributeModifier(
                        ResourceLocation.fromNamespaceAndPath("amarthaloe", "hunt_tough_" + slot.getName()),
                        2.0 * species.tierMult, AttributeModifier.Operation.ADD_VALUE), group)
                .add(species.bonusAttribute, new AttributeModifier(
                        ResourceLocation.fromNamespaceAndPath("amarthaloe", "hunt_species_" + slot.getName()),
                        species.bonusValue, species.bonusOp), group)
                .build();
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, mods);

        List<Component> lore = new ArrayList<>();
        lore.add(Component.literal("§7Вид: §f" + species.displayName + " §8(" + species.dimensionLabel + ")").withStyle(s -> s.withItalic(false)));
        lore.add(Component.literal("§7Стихия: " + elem.colorCode + elem.displayName).withStyle(s -> s.withItalic(false)));
        lore.add(Component.literal("§aСвойство вида: §f" + species.bonusDesc).withStyle(s -> s.withItalic(false)));
        lore.add(Component.literal("§8(2/4 стихии) §7-40% урона от мобов этой стихии").withStyle(s -> s.withItalic(false)));
        lore.add(Component.literal("§8(4/4 стихии) §7Иммунитет к эффекту стихии").withStyle(s -> s.withItalic(false)));
        stack.set(DataComponents.LORE, new ItemLore(lore));

        CompoundTag tag = new CompoundTag();
        tag.putString(TAG_ELEMENT, elem.name());
        tag.putString(TAG_SPECIES, species.name());
        tag.putString(TAG_KIND, "armor");
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

        return stack;
    }

    public static ItemStack createWeapon(HuntSpecies species, HuntElement elem) {
        ItemStack stack = new ItemStack(species.weaponBase);
        stack.set(DataComponents.CUSTOM_NAME,
                Component.literal(elem.colorCode + "★ " + elem.displayName + " " + species.weaponNoun + " " + species.genitiveName).withStyle(s -> s.withItalic(false)));
        stack.set(DataComponents.MAX_DAMAGE, (int) (1600 * species.tierMult));
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);

        ItemAttributeModifiers mods = ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(
                        ResourceLocation.fromNamespaceAndPath("amarthaloe", "hunt_weapon_dmg"),
                        species.weaponDmg, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(
                        ResourceLocation.fromNamespaceAndPath("amarthaloe", "hunt_weapon_spd"),
                        species.weaponSpd, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, mods);

        List<Component> lore = new ArrayList<>();
        lore.add(Component.literal("§7Вид: §f" + species.displayName + " §8(" + species.dimensionLabel + ")").withStyle(s -> s.withItalic(false)));
        lore.add(Component.literal("§7Стихия: " + elem.colorCode + elem.displayName).withStyle(s -> s.withItalic(false)));
        lore.add(Component.literal("§eЭффект: §f" + elem.weaponDesc).withStyle(s -> s.withItalic(false)));
        lore.add(Component.literal("§8Перезарядка эффекта: 2 сек.").withStyle(s -> s.withItalic(false)));
        stack.set(DataComponents.LORE, new ItemLore(lore));

        CompoundTag tag = new CompoundTag();
        tag.putString(TAG_ELEMENT, elem.name());
        tag.putString(TAG_SPECIES, species.name());
        tag.putString(TAG_KIND, "weapon");
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

        return stack;
    }

    public static HuntElement getItemElement(ItemStack stack, String expectedKind) {
        if (stack.isEmpty()) return null;
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return null;
        CompoundTag tag = cd.copyTag();
        if (!expectedKind.equals(tag.getString(TAG_KIND))) return null;
        return HuntElement.byName(tag.getString(TAG_ELEMENT));
    }
}
