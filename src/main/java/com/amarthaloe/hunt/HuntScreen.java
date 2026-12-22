package com.amarthaloe.hunt;

import com.amarthaloe.client.gui.DarkButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

public class HuntScreen extends Screen {

    private final int boxW = 380;
    private final int boxH = 248;
    private int leftPos;
    private int topPos;

    private int activeTab = 0; // 0: Бестиарий, 1: Крафт, 2: Материалы, 3: Статистика
    private HuntElement selectedElement = HuntElement.FROST;
    private long lastSyncVersion = -1;

    public HuntScreen() {
        super(Component.literal("Журнал Охотника"));
    }

    @Override
    protected void init() {
        super.init();
        this.leftPos = (this.width - this.boxW) / 2;
        this.topPos = (this.height - this.boxH) / 2;
        this.lastSyncVersion = HuntNetworking.CLIENT_SYNC_VERSION;

        String[] tabs = {"Бестиарий", "Кузня / Крафт", "Материалы", "Статистика"};
        int tabW = 88;
        for (int i = 0; i < tabs.length; i++) {
            final int idx = i;
            DarkButton btn = new DarkButton(leftPos + 10 + i * (tabW + 3), topPos + 24, tabW, 18,
                    Component.literal(tabs[i]), b -> {
                activeTab = idx;
                this.rebuildWidgets();
            });
            btn.setSelected(activeTab == idx);
            this.addRenderableWidget(btn);
        }

        // Левая панель выбора стихии для Бестиария и Крафта
        if (activeTab == 0 || activeTab == 1) {
            HuntElement[] elems = HuntElement.values();
            for (int i = 0; i < elems.length; i++) {
                HuntElement elem = elems[i];
                DarkButton eBtn = new DarkButton(leftPos + 10, topPos + 50 + i * 24, 96, 20,
                        Component.literal(elem.colorCode + elem.displayName), b -> {
                    selectedElement = elem;
                    this.rebuildWidgets();
                });
                eBtn.setSelected(selectedElement == elem);
                this.addRenderableWidget(eBtn);
            }
        }

        if (activeTab == 1) {
            initCraftButtons();
        }
    }

    private void initCraftButtons() {
        HuntStorage.HuntProfile prof = HuntNetworking.CLIENT_PROFILE;
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

        for (int i = 0; i < slots.length; i++) {
            EquipmentSlot slot = slots[i];
            int[] cost = HuntGearFactory.getArmorCost(slot);
            boolean canCraft = hasMaterials(prof, selectedElement, cost);
            int rowY = topPos + 54 + i * 32;

            DarkButton craftBtn = new DarkButton(leftPos + 300, rowY, 70, 20,
                    Component.literal(canCraft ? "§aВыковать" : "§8Мало"), b -> {
                PacketDistributor.sendToServer(new HuntNetworking.HuntActionPayload("CRAFT_ARMOR", selectedElement.name(), slot.name()));
            });
            craftBtn.active = canCraft;
            this.addRenderableWidget(craftBtn);
        }

        // Кнопка крафта оружия
        int[] wCost = HuntGearFactory.getWeaponCost();
        boolean canWeapon = hasMaterials(prof, selectedElement, wCost);
        DarkButton wBtn = new DarkButton(leftPos + 300, topPos + 54 + 4 * 32, 70, 20,
                Component.literal(canWeapon ? "§eВыковать" : "§8Мало"), b -> {
            PacketDistributor.sendToServer(new HuntNetworking.HuntActionPayload("CRAFT_WEAPON", selectedElement.name(), ""));
        });
        wBtn.active = canWeapon;
        this.addRenderableWidget(wBtn);
    }

    private boolean hasMaterials(HuntStorage.HuntProfile p, HuntElement e, int[] cost) {
        return p.getMaterial(e, HuntElement.TrophyRarity.COMMON) >= cost[0]
                && p.getMaterial(e, HuntElement.TrophyRarity.UNCOMMON) >= cost[1]
                && p.getMaterial(e, HuntElement.TrophyRarity.RARE) >= cost[2]
                && p.getMaterial(e, HuntElement.TrophyRarity.RELIC) >= cost[3];
    }

    @Override
    public void tick() {
        super.tick();
        if (this.lastSyncVersion != HuntNetworking.CLIENT_SYNC_VERSION) {
            this.rebuildWidgets();
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.fill(leftPos - 2, topPos - 2, leftPos + boxW + 2, topPos + boxH + 2, 0x77000000);
        g.fillGradient(leftPos, topPos, leftPos + boxW, topPos + boxH, 0xF217130D, 0xF20B0A08);
        g.renderOutline(leftPos, topPos, boxW, boxH, 0xFF3A3020);
        g.renderOutline(leftPos + 1, topPos + 1, boxW - 2, boxH - 2, 0xFFD4AF37);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        g.drawString(this.font, "§6⚔ ЖУРНАЛ ОХОТНИКА", leftPos + 10, topPos + 9, 0xFFFFFFFF);
        g.fill(leftPos + 10, topPos + 45, leftPos + boxW - 10, topPos + 46, 0xFF5A4832);

        HuntStorage.HuntProfile prof = HuntNetworking.CLIENT_PROFILE;

        if (activeTab == 0) renderBestiary(g, prof);
        else if (activeTab == 1) renderCraft(g, prof);
        else if (activeTab == 2) renderMaterials(g, prof);
        else if (activeTab == 3) renderStats(g, prof);

        g.drawString(this.font, "§8Клавиша открытия: [Ю / .] (настраивается в управлении)", leftPos + 10, topPos + boxH - 13, 0xFF777777);
    }

    private void renderBestiary(GuiGraphics g, HuntStorage.HuntProfile prof) {
        int x = leftPos + 118;
        int y = topPos + 54;
        int kills = prof.getElementKills(selectedElement);

        g.drawString(this.font, selectedElement.colorCode + "§l" + selectedElement.displayName + " подвид", x, y, 0xFFFFFFFF);
        g.drawString(this.font, kills > 0 ? "§aИзучен §7(Убито: " + kills + ")" : "§8Не изучен (убейте 1 особь)", x, y + 14, 0xFFFFFFFF);

        g.drawWordWrap(this.font, Component.literal("§7" + selectedElement.bestiaryDesc), x, y + 34, 245, 0xFFCCCCCC);

        g.drawString(this.font, "§6Бонус комплекта брони:", x, y + 72, 0xFFFFFFFF);
        g.drawString(this.font, "§f• 2 части: §7-40% урона от этой стихии", x, y + 84, 0xFFFFFFFF);
        g.drawString(this.font, "§f• 4 части: §7Иммунитет к эффекту стихии", x, y + 96, 0xFFFFFFFF);

        g.drawString(this.font, "§6Оружие: " + selectedElement.colorCode + selectedElement.weaponName, x, y + 116, 0xFFFFFFFF);
        g.drawWordWrap(this.font, Component.literal("§7" + selectedElement.weaponDesc), x, y + 128, 245, 0xFFCCCCCC);

        g.drawString(this.font, "§8Добыча: Чешуя (85%), Клык (45%), Коготь (18%), Ядро (5%)", x, y + 158, 0xFF999999);
    }

    private void renderCraft(GuiGraphics g, HuntStorage.HuntProfile prof) {
        int x = leftPos + 114;
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        String[] names = {"Шлем", "Нагрудник", "Поножи", "Ботинки"};

        for (int i = 0; i < slots.length; i++) {
            int rowY = topPos + 52 + i * 32;
            ItemStack preview = (this.minecraft != null && this.minecraft.level != null)
                    ? HuntGearFactory.createArmor(this.minecraft.level.registryAccess(), selectedElement, slots[i])
                    : ItemStack.EMPTY;
            g.renderItem(preview, x, rowY + 3);
            g.drawString(this.font, selectedElement.colorCode + selectedElement.displayName + " " + names[i], x + 20, rowY + 2, 0xFFFFFFFF);
            g.drawString(this.font, formatCost(prof, selectedElement, HuntGearFactory.getArmorCost(slots[i])), x + 20, rowY + 13, 0xFFFFFFFF);
        }

        int wY = topPos + 52 + 4 * 32;
        g.renderItem(HuntGearFactory.createWeapon(selectedElement), x, wY + 3);
        g.drawString(this.font, selectedElement.colorCode + "★ " + selectedElement.weaponName, x + 20, wY + 2, 0xFFFFFFFF);
        g.drawString(this.font, formatCost(prof, selectedElement, HuntGearFactory.getWeaponCost()), x + 20, wY + 13, 0xFFFFFFFF);
    }

    private String formatCost(HuntStorage.HuntProfile p, HuntElement e, int[] cost) {
        StringBuilder sb = new StringBuilder();
        HuntElement.TrophyRarity[] rarities = HuntElement.TrophyRarity.values();
        String[] shortNames = {"Чеш.", "Клык", "Ког.", "Ядро"};
        for (int i = 0; i < 4; i++) {
            if (cost[i] <= 0) continue;
            int have = p.getMaterial(e, rarities[i]);
            String col = have >= cost[i] ? "§a" : "§c";
            sb.append(col).append(shortNames[i]).append(" ").append(have).append("/").append(cost[i]).append(" ");
        }
        return sb.toString().trim();
    }

    private void renderMaterials(GuiGraphics g, HuntStorage.HuntProfile prof) {
        HuntElement[] elems = HuntElement.values();
        HuntElement.TrophyRarity[] rarities = HuntElement.TrophyRarity.values();

        int startY = topPos + 54;
        for (int r = 0; r < rarities.length; r++) {
            g.drawString(this.font, rarities[r].colorCode + rarities[r].itemName, leftPos + 108 + r * 66, startY, 0xFFFFFFFF);
        }

        for (int eIdx = 0; eIdx < elems.length; eIdx++) {
            HuntElement e = elems[eIdx];
            int rowY = startY + 18 + eIdx * 24;
            g.drawString(this.font, e.colorCode + e.displayName, leftPos + 14, rowY + 4, 0xFFFFFFFF);

            for (int rIdx = 0; rIdx < rarities.length; rIdx++) {
                HuntElement.TrophyRarity r = rarities[rIdx];
                int qty = prof.getMaterial(e, r);
                int colX = leftPos + 104 + rIdx * 66;
                g.renderItem(new ItemStack(r.iconItem), colX, rowY);
                String qtyText = qty > 0 ? "§f" + qty : "§80";
                g.drawString(this.font, qtyText, colX + 20, rowY + 4, 0xFFFFFFFF);
            }
        }
    }

    private void renderStats(GuiGraphics g, HuntStorage.HuntProfile prof) {
        int x = leftPos + 18;
        int y = topPos + 56;

        g.drawString(this.font, "§7Ранг охотника: " + prof.getRankName(), x, y, 0xFFFFFFFF);
        g.drawString(this.font, "§7Всего побеждено подвидов: §f" + prof.totalHunts, x, y + 16, 0xFFFFFFFF);
        g.drawString(this.font, "§7Выковано снаряжения: §f" + prof.craftsDone, x, y + 32, 0xFFFFFFFF);
        g.drawString(this.font, "§7Крупнейший трофей: " + prof.getCrownLabel(), x, y + 48, 0xFFFFFFFF);

        g.drawString(this.font, "§6Добыто по стихиям:", x, y + 74, 0xFFFFFFFF);
        HuntElement[] elems = HuntElement.values();
        for (int i = 0; i < elems.length; i++) {
            HuntElement e = elems[i];
            int k = prof.getElementKills(e);
            int rowY = y + 90 + i * 14;
            g.drawString(this.font, e.colorCode + e.displayName + "§7: §f" + k, x, rowY, 0xFFFFFFFF);
            int barW = Math.min(180, k * 6);
            g.fill(x + 110, rowY + 2, x + 290, rowY + 8, 0xFF222222);
            if (barW > 0) {
                g.fill(x + 110, rowY + 2, x + 110 + barW, rowY + 8, 0xFF000000 | e.rgbColor);
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
