package com.amarthaloe.hunt;

import com.amarthaloe.client.gui.DarkButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Arrays;

public class HuntScreen extends Screen {

    private final int boxW = 420;
    private final int boxH = 260;
    private int leftPos;
    private int topPos;

    private int activeTab = 0; // 0: Бестиарий, 1: Крафт, 2: Материалы, 3: Статистика
    private HuntSpecies selectedSpecies = HuntSpecies.ZOMBIE;
    private HuntElement selectedElement = HuntElement.FROST;
    private int speciesScroll = 0;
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

        // Верхние вкладки
        String[] tabs = {"Бестиарий", "Кузня / Крафт", "Материалы", "Статистика"};
        int tabW = 97;
        for (int i = 0; i < tabs.length; i++) {
            final int idx = i;
            DarkButton btn = new DarkButton(leftPos + 10 + i * (tabW + 4), topPos + 24, tabW, 18,
                    Component.literal(tabs[i]), b -> {
                activeTab = idx;
                this.rebuildWidgets();
            });
            btn.setSelected(activeTab == idx);
            this.addRenderableWidget(btn);
        }

        // Левая прокручиваемая панель видов монстров (для вкладок 0, 1, 2)
        if (activeTab != 3) {
            HuntSpecies[] allSpecies = HuntSpecies.values();
            int maxRows = 8;
            speciesScroll = Math.clamp(speciesScroll, 0, Math.max(0, allSpecies.length - maxRows));

            for (int i = 0; i < maxRows && (speciesScroll + i) < allSpecies.length; i++) {
                HuntSpecies sp = allSpecies[speciesScroll + i];
                String dimDot = "Незер".equals(sp.dimensionLabel) ? "§c• " : ("Энд".equals(sp.dimensionLabel) ? "§d• " : "§a• ");
                DarkButton sBtn = new DarkButton(leftPos + 10, topPos + 52 + i * 22, 104, 20,
                        Component.literal(dimDot + "§f" + sp.displayName), b -> {
                    selectedSpecies = sp;
                    this.rebuildWidgets();
                });
                sBtn.setSelected(selectedSpecies == sp);
                this.addRenderableWidget(sBtn);
            }
        }

        // Панель выбора стихии сверху справа (для Бестиария и Крафта)
        if (activeTab == 0 || activeTab == 1) {
            HuntElement[] elems = HuntElement.values();
            for (int i = 0; i < elems.length; i++) {
                HuntElement elem = elems[i];
                DarkButton eBtn = new DarkButton(leftPos + 122 + i * 48, topPos + 52, 45, 18,
                        Component.literal(elem.colorCode + elem.shortName), b -> {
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
        String combo = HuntElement.comboKey(selectedSpecies, selectedElement);
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

        for (int i = 0; i < slots.length; i++) {
            EquipmentSlot slot = slots[i];
            int[] cost = HuntGearFactory.getArmorCost(slot);
            boolean canCraft = hasMaterials(prof, selectedSpecies, selectedElement, cost);
            int rowY = topPos + 78 + i * 32;

            DarkButton craftBtn = new DarkButton(leftPos + 344, rowY, 66, 20,
                    Component.literal(canCraft ? "§aВыковать" : "§8Мало"), b -> {
                PacketDistributor.sendToServer(new HuntNetworking.HuntActionPayload("CRAFT_ARMOR", combo, slot.name()));
            });
            craftBtn.active = canCraft;
            this.addRenderableWidget(craftBtn);
        }

        int[] wCost = HuntGearFactory.getWeaponCost();
        boolean canWeapon = hasMaterials(prof, selectedSpecies, selectedElement, wCost);
        DarkButton wBtn = new DarkButton(leftPos + 344, topPos + 78 + 4 * 32, 66, 20,
                Component.literal(canWeapon ? "§eВыковать" : "§8Мало"), b -> {
            PacketDistributor.sendToServer(new HuntNetworking.HuntActionPayload("CRAFT_WEAPON", combo, ""));
        });
        wBtn.active = canWeapon;
        this.addRenderableWidget(wBtn);
    }

    private boolean hasMaterials(HuntStorage.HuntProfile p, HuntSpecies s, HuntElement e, int[] cost) {
        return p.getMaterial(s, e, HuntElement.TrophyRarity.COMMON) >= cost[0]
                && p.getMaterial(s, e, HuntElement.TrophyRarity.UNCOMMON) >= cost[1]
                && p.getMaterial(s, e, HuntElement.TrophyRarity.RARE) >= cost[2]
                && p.getMaterial(s, e, HuntElement.TrophyRarity.RELIC) >= cost[3];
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
        g.fill(leftPos + 10, topPos + 46, leftPos + boxW - 10, topPos + 47, 0xFF5A4832);

        HuntStorage.HuntProfile prof = HuntNetworking.CLIENT_PROFILE;

        if (activeTab == 0) renderBestiary(g, prof);
        else if (activeTab == 1) renderCraft(g, prof);
        else if (activeTab == 2) renderMaterials(g, prof);
        else if (activeTab == 3) renderStats(g, prof);

        String footer = activeTab != 3
                ? "§8Колесико — список монстров • §a•§8Мир §c•§8Незер §d•§8Энд • Клавиша: [Ю / .]"
                : "§8Клавиша открытия: [Ю / .] (настраивается в управлении)";
        g.drawString(this.font, footer, leftPos + 10, topPos + boxH - 13, 0xFF777777);
    }

    private void renderBestiary(GuiGraphics g, HuntStorage.HuntProfile prof) {
        int x = leftPos + 124;
        int y = topPos + 78;
        int kills = prof.getComboKills(selectedSpecies, selectedElement);

        g.drawString(this.font, selectedElement.colorCode + "§l" + selectedElement.displayName + " " + selectedSpecies.displayName, x, y, 0xFFFFFFFF);
        g.drawString(this.font, kills > 0 ? "§aИзучен §7(Убито: " + kills + ")" : "§8Не изучен (убейте 1 особь)", x, y + 13, 0xFFFFFFFF);

        g.drawWordWrap(this.font, Component.literal("§7" + selectedSpecies.description + " " + selectedElement.bestiaryDesc), x, y + 29, 280, 0xFFCCCCCC);

        g.drawString(this.font, "§6Свойство брони вида: §a" + selectedSpecies.bonusDesc, x, y + 66, 0xFFFFFFFF);
        g.drawString(this.font, "§f• 2/4 стихии: §7-40% урона от мобов этой стихии", x, y + 78, 0xFFFFFFFF);
        g.drawString(this.font, "§f• 4/4 стихии: §7Иммунитет к эффекту стихии", x, y + 90, 0xFFFFFFFF);

        g.drawString(this.font, "§6Оружие: " + selectedElement.colorCode + selectedElement.displayName + " " + selectedSpecies.weaponNoun + " " + selectedSpecies.genitiveName, x, y + 108, 0xFFFFFFFF);
        g.drawWordWrap(this.font, Component.literal("§7" + selectedElement.weaponDesc), x, y + 120, 280, 0xFFCCCCCC);

        HuntElement.TrophyRarity[] r = HuntElement.TrophyRarity.values();
        String lootLine = r[0].colorCode + selectedSpecies.lootNames[0] + " §8(85%), "
                + r[1].colorCode + selectedSpecies.lootNames[1] + " §8(45%), "
                + r[2].colorCode + selectedSpecies.lootNames[2] + " §8(18%), "
                + r[3].colorCode + selectedSpecies.lootNames[3] + " §8(5%)";
        g.drawWordWrap(this.font, Component.literal("§6Добыча: " + lootLine), x, y + 146, 280, 0xFFFFFFFF);
    }

    private void renderCraft(GuiGraphics g, HuntStorage.HuntProfile prof) {
        int x = leftPos + 122;
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        String[] names = {"Шлем", "Нагрудник", "Поножи", "Ботинки"};

        for (int i = 0; i < slots.length; i++) {
            int rowY = topPos + 76 + i * 32;
            ItemStack preview = (this.minecraft != null && this.minecraft.level != null)
                    ? HuntGearFactory.createArmor(this.minecraft.level.registryAccess(), selectedSpecies, selectedElement, slots[i])
                    : ItemStack.EMPTY;
            g.renderItem(preview, x, rowY + 3);
            g.drawString(this.font, selectedElement.colorCode + selectedElement.displayName + " " + names[i] + " " + selectedSpecies.genitiveName, x + 20, rowY + 2, 0xFFFFFFFF);
            g.drawString(this.font, formatCost(prof, selectedSpecies, selectedElement, HuntGearFactory.getArmorCost(slots[i])), x + 20, rowY + 13, 0xFFFFFFFF);
        }

        int wY = topPos + 76 + 4 * 32;
        g.renderItem(HuntGearFactory.createWeapon(selectedSpecies, selectedElement), x, wY + 3);
        g.drawString(this.font, selectedElement.colorCode + "★ " + selectedElement.displayName + " " + selectedSpecies.weaponNoun + " " + selectedSpecies.genitiveName, x + 20, wY + 2, 0xFFFFFFFF);
        g.drawString(this.font, formatCost(prof, selectedSpecies, selectedElement, HuntGearFactory.getWeaponCost()), x + 20, wY + 13, 0xFFFFFFFF);
    }

    private String formatCost(HuntStorage.HuntProfile p, HuntSpecies s, HuntElement e, int[] cost) {
        StringBuilder sb = new StringBuilder();
        HuntElement.TrophyRarity[] rarities = HuntElement.TrophyRarity.values();
        for (int i = 0; i < 4; i++) {
            if (cost[i] <= 0) continue;
            int have = p.getMaterial(s, e, rarities[i]);
            String col = have >= cost[i] ? "§a" : "§c";
            String name = s.lootNames[i];
            if (name.length() > 5) name = name.substring(0, 5) + ".";
            sb.append(col).append(name).append(" ").append(have).append("/").append(cost[i]).append(" ");
        }
        return sb.toString().trim();
    }

    private void renderMaterials(GuiGraphics g, HuntStorage.HuntProfile prof) {
        HuntElement[] elems = HuntElement.values();
        HuntElement.TrophyRarity[] rarities = HuntElement.TrophyRarity.values();

        int startX = leftPos + 122;
        int startY = topPos + 54;

        g.drawString(this.font, "§6" + selectedSpecies.displayName, startX, startY, 0xFFFFFFFF);
        for (int r = 0; r < rarities.length; r++) {
            String lbl = selectedSpecies.lootNames[r];
            if (lbl.length() > 8) lbl = lbl.substring(0, 7) + ".";
            g.drawString(this.font, rarities[r].colorCode + lbl, startX + 70 + r * 54, startY, 0xFFFFFFFF);
        }

        for (int eIdx = 0; eIdx < elems.length; eIdx++) {
            HuntElement e = elems[eIdx];
            int rowY = startY + 20 + eIdx * 26;
            g.drawString(this.font, e.colorCode + e.displayName, startX, rowY + 4, 0xFFFFFFFF);

            for (int rIdx = 0; rIdx < rarities.length; rIdx++) {
                HuntElement.TrophyRarity r = rarities[rIdx];
                int qty = prof.getMaterial(selectedSpecies, e, r);
                int colX = startX + 68 + rIdx * 54;
                g.renderItem(new ItemStack(r.iconItem), colX, rowY);
                String qtyText = qty > 0 ? "§f" + qty : "§80";
                g.drawString(this.font, qtyText, colX + 18, rowY + 4, 0xFFFFFFFF);
            }
        }
    }

    private void renderStats(GuiGraphics g, HuntStorage.HuntProfile prof) {
        int x = leftPos + 18;
        int y = topPos + 56;

        g.drawString(this.font, "§7Ранг охотника: " + prof.getRankName(), x, y, 0xFFFFFFFF);
        g.drawString(this.font, "§7Всего побеждено: §f" + prof.totalHunts, x, y + 16, 0xFFFFFFFF);
        g.drawString(this.font, "§7Выковано снаряжения: §f" + prof.craftsDone, x, y + 32, 0xFFFFFFFF);
        g.drawString(this.font, "§7Крупнейший трофей: " + prof.getCrownLabel(), x, y + 48, 0xFFFFFFFF);

        g.drawString(this.font, "§6По стихиям:", x, y + 74, 0xFFFFFFFF);
        HuntElement[] elems = HuntElement.values();
        for (int i = 0; i < elems.length; i++) {
            HuntElement e = elems[i];
            int k = prof.getElementKills(e);
            int rowY = y + 90 + i * 16;
            g.drawString(this.font, e.colorCode + e.displayName + "§7: §f" + k, x, rowY, 0xFFFFFFFF);
            int barW = Math.min(100, k * 5);
            g.fill(x + 90, rowY + 2, x + 190, rowY + 8, 0xFF222222);
            if (barW > 0) {
                g.fill(x + 90, rowY + 2, x + 90 + barW, rowY + 8, 0xFF000000 | e.rgbColor);
            }
        }

        // Справа: топ-6 видов по убийствам
        int rx = leftPos + 230;
        g.drawString(this.font, "§6Топ видов:", rx, y + 74, 0xFFFFFFFF);
        HuntSpecies[] sorted = Arrays.copyOf(HuntSpecies.values(), HuntSpecies.values().length);
        Arrays.sort(sorted, (a, b) -> Integer.compare(prof.getSpeciesKills(b), prof.getSpeciesKills(a)));
        for (int i = 0; i < 6 && i < sorted.length; i++) {
            HuntSpecies sp = sorted[i];
            int k = prof.getSpeciesKills(sp);
            g.drawString(this.font, "§f" + sp.displayName + "§7: §e" + k, rx, y + 90 + i * 16, 0xFFFFFFFF);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (activeTab != 3) {
            int maxScroll = Math.max(0, HuntSpecies.values().length - 8);
            int next = Math.clamp(speciesScroll - (int) Math.signum(scrollY), 0, maxScroll);
            if (next != speciesScroll) {
                speciesScroll = next;
                this.rebuildWidgets();
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
