package com.amarthaloe.hunt;

import com.amarthaloe.client.gui.DarkButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class HuntScreen extends Screen {

    private final int boxW = 432;
    private final int boxH = 262;
    private int leftPos;
    private int topPos;

    private int activeTab = 0; // 0: Бестиарий, 1: Крафт, 2: Материалы, 3: Статистика
    private HuntSpecies selectedSpecies = HuntSpecies.ZOMBIE;
    private HuntElement selectedElement = HuntElement.FROST;
    private HuntTier selectedTier = HuntTier.NORMAL;
    private int speciesScroll = 0;
    private long lastSyncVersion = -1;

    private ItemStack hoveredStack = ItemStack.EMPTY;
    private List<Component> hoveredTooltip = null;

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
        int tabW = 100;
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

        // Левая прокручиваемая панель видов монстров
        if (activeTab != 3) {
            HuntSpecies[] allSpecies = HuntSpecies.values();
            int maxRows = 8;
            speciesScroll = Math.clamp(speciesScroll, 0, Math.max(0, allSpecies.length - maxRows));

            for (int i = 0; i < maxRows && (speciesScroll + i) < allSpecies.length; i++) {
                HuntSpecies sp = allSpecies[speciesScroll + i];
                String dimDot = "Незер".equals(sp.dimensionLabel) ? "§c• " : ("Энд".equals(sp.dimensionLabel) ? "§d• " : "§a• ");
                DarkButton sBtn = new DarkButton(leftPos + 10, topPos + 50 + i * 22, 100, 20,
                        Component.literal(dimDot + "§f" + sp.displayName), b -> {
                    selectedSpecies = sp;
                    this.rebuildWidgets();
                });
                sBtn.setSelected(selectedSpecies == sp);
                this.addRenderableWidget(sBtn);
            }
        }

        // Стихии + Тир (для Бестиария и Крафта)
        if (activeTab == 0 || activeTab == 1) {
            HuntElement[] elems = HuntElement.values();
            for (int i = 0; i < elems.length; i++) {
                HuntElement elem = elems[i];
                DarkButton eBtn = new DarkButton(leftPos + 116 + i * 51, topPos + 50, 48, 16,
                        Component.literal(elem.colorCode + elem.shortName), b -> {
                    selectedElement = elem;
                    this.rebuildWidgets();
                });
                eBtn.setSelected(selectedElement == elem);
                this.addRenderableWidget(eBtn);
            }

            HuntTier[] tiers = HuntTier.values();
            for (int i = 0; i < tiers.length; i++) {
                HuntTier tier = tiers[i];
                String label = (tier.badge.isEmpty() ? "" : tier.badge + " ") + tier.colorCode + tier.displayName;
                DarkButton tBtn = new DarkButton(leftPos + 116 + i * 102, topPos + 69, 99, 16,
                        Component.literal(label), b -> {
                    selectedTier = tier;
                    this.rebuildWidgets();
                });
                tBtn.setSelected(selectedTier == tier);
                this.addRenderableWidget(tBtn);
            }
        }

        if (activeTab == 1) {
            initCraftButtons();
        }
    }

    private void initCraftButtons() {
        HuntStorage.HuntProfile prof = HuntNetworking.CLIENT_PROFILE;
        String arg = selectedSpecies.name() + ":" + selectedElement.name() + ":" + selectedTier.name();
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

        for (int i = 0; i < slots.length; i++) {
            EquipmentSlot slot = slots[i];
            int[] cost = HuntGearFactory.getArmorCost(slot, selectedTier);
            boolean canCraft = prof.hasMaterials(selectedSpecies, selectedElement, cost);
            int rowY = topPos + 92 + i * 30;

            DarkButton craftBtn = new DarkButton(leftPos + 356, rowY, 66, 20,
                    Component.literal(canCraft ? "§aВыковать" : "§8Мало"), b -> {
                PacketDistributor.sendToServer(new HuntNetworking.HuntActionPayload("CRAFT_ARMOR", arg, slot.name()));
            });
            craftBtn.active = canCraft;
            this.addRenderableWidget(craftBtn);
        }

        int[] wCost = HuntGearFactory.getWeaponCost(selectedTier);
        boolean canWeapon = prof.hasMaterials(selectedSpecies, selectedElement, wCost);
        DarkButton wBtn = new DarkButton(leftPos + 356, topPos + 92 + 4 * 30, 66, 20,
                Component.literal(canWeapon ? "§eВыковать" : "§8Мало"), b -> {
            PacketDistributor.sendToServer(new HuntNetworking.HuntActionPayload("CRAFT_WEAPON", arg, ""));
        });
        wBtn.active = canWeapon;
        this.addRenderableWidget(wBtn);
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
        this.hoveredStack = ItemStack.EMPTY;
        this.hoveredTooltip = null;
        super.render(g, mouseX, mouseY, partialTick);

        g.drawString(this.font, "§6⚔ ЖУРНАЛ ОХОТНИКА", leftPos + 10, topPos + 9, 0xFFFFFFFF);
        g.fill(leftPos + 10, topPos + 45, leftPos + boxW - 10, topPos + 46, 0xFF5A4832);

        HuntStorage.HuntProfile prof = HuntNetworking.CLIENT_PROFILE;

        if (activeTab == 0) renderBestiary(g, prof);
        else if (activeTab == 1) renderCraft(g, prof, mouseX, mouseY);
        else if (activeTab == 2) renderMaterials(g, prof, mouseX, mouseY);
        else if (activeTab == 3) renderStats(g, prof);

        String footer = activeTab == 1
                ? "§8Наведите на предмет, чтобы увидеть все бонусы • Клавиша: [Ю / .]"
                : (activeTab != 3
                ? "§8Колёсико — список монстров • §a•§8Мир §c•§8Незер §d•§8Энд • [Ю / .]"
                : "§8Клавиша открытия: [Ю / .] (настраивается в управлении)");
        g.drawString(this.font, footer, leftPos + 10, topPos + boxH - 13, 0xFF777777);

        if (!this.hoveredStack.isEmpty()) {
            g.renderTooltip(this.font, this.hoveredStack, mouseX, mouseY);
        } else if (this.hoveredTooltip != null) {
            g.renderComponentTooltip(this.font, this.hoveredTooltip, mouseX, mouseY);
        }
    }

    private void renderBestiary(GuiGraphics g, HuntStorage.HuntProfile prof) {
        int x = leftPos + 118;
        int y = topPos + 91;
        int kills = prof.getComboKills(selectedSpecies, selectedElement, selectedTier);

        g.drawString(this.font, selectedTier.prefix + selectedElement.colorCode + "§l" + selectedElement.displayName + " " + selectedSpecies.displayName, x, y, 0xFFFFFFFF);

        String statLine = String.format(Locale.ROOT, "§7Убито: §f%d §8| §7ХП §fx%.1f §8| §7Урон §fx%.1f §8| §7Свет: %s",
                kills, selectedTier.mobHpMult, selectedTier.mobDmgMult, selectedElement.getGlowLabel(selectedTier));

        g.pose().pushPose();
        g.pose().translate(x, y + 13, 0);
        g.pose().scale(0.88f, 0.88f, 1.0f);

        int maxW = 340;
        g.drawString(this.font, statLine, 0, 0, 0xFFFFFFFF);
        g.drawWordWrap(this.font, Component.literal("§7" + selectedSpecies.description + " " + selectedElement.bestiaryDesc), 0, 14, maxW, 0xFFCCCCCC);

        g.drawString(this.font, "§6Сет стихии:", 0, 42, 0xFFFFFFFF);
        g.drawString(this.font, "§f• 2/4: §7" + selectedElement.armor2Desc, 0, 53, 0xFFFFFFFF);
        g.drawString(this.font, "§f• 4/4: §7" + selectedElement.getArmor4Desc(selectedTier), 0, 64, 0xFFFFFFFF);

        g.drawString(this.font, "§aСет вида (4/4 " + selectedSpecies.genitiveName + "):", 0, 80, 0xFFFFFFFF);
        g.drawString(this.font, "§f" + selectedSpecies.setBonusName + " — §7" + selectedSpecies.setBonusDesc, 0, 91, 0xFFFFFFFF);

        String cd = String.format(Locale.ROOT, "%.1f", selectedTier.weaponCooldownTicks / 20.0);
        g.drawString(this.font, "§eОружие: " + selectedElement.colorCode + selectedSpecies.weaponNoun + " §8(КД " + cd + "с)", 0, 108, 0xFFFFFFFF);
        g.drawWordWrap(this.font, Component.literal("§7" + selectedElement.weaponDesc), 0, 119, maxW, 0xFFCCCCCC);

        String spawnInfo = selectedTier == HuntTier.ARCH_TEMPERED ? "§cШанс спавна: 0.5% • Дроп: Закал. + Архи-трофеи"
                : (selectedTier == HuntTier.TEMPERED ? "§dШанс спавна: 2.0% • Дроп: Закалённые трофеи"
                : "§8Шанс спавна: 25.5% • Обычная добыча (4 редкости)");
        g.drawString(this.font, spawnInfo, 0, 144, 0xFFFFFFFF);

        g.pose().popPose();
    }

    private void renderCraft(GuiGraphics g, HuntStorage.HuntProfile prof, int mouseX, int mouseY) {
        int x = leftPos + 116;
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        String[] names = {"Шлем", "Нагрудник", "Поножи", "Ботинки"};

        for (int i = 0; i < slots.length; i++) {
            int rowY = topPos + 90 + i * 30;
            ItemStack preview = (this.minecraft != null && this.minecraft.level != null)
                    ? HuntGearFactory.createArmor(this.minecraft.level.registryAccess(), selectedSpecies, selectedElement, selectedTier, slots[i])
                    : ItemStack.EMPTY;
            drawCraftRow(g, preview, x, rowY,
                    selectedTier.prefix + selectedElement.colorCode + selectedElement.displayName + " " + names[i],
                    formatCost(prof, selectedSpecies, selectedElement, HuntGearFactory.getArmorCost(slots[i], selectedTier)),
                    mouseX, mouseY);
        }

        int wY = topPos + 90 + 4 * 30;
        ItemStack wPreview = HuntGearFactory.createWeapon(selectedSpecies, selectedElement, selectedTier);
        String wTitle = (selectedTier == HuntTier.NORMAL ? "§e★ " : selectedTier.prefix)
                + selectedElement.colorCode + selectedElement.displayName + " " + selectedSpecies.weaponNoun;
        drawCraftRow(g, wPreview, x, wY, wTitle,
                formatCost(prof, selectedSpecies, selectedElement, HuntGearFactory.getWeaponCost(selectedTier)),
                mouseX, mouseY);
    }

    private void drawCraftRow(GuiGraphics g, ItemStack preview, int x, int rowY, String title, String costStr, int mouseX, int mouseY) {
        g.renderItem(preview, x, rowY + 3);
        g.drawString(this.font, title, x + 20, rowY + 2, 0xFFFFFFFF);

        g.pose().pushPose();
        g.pose().translate(x + 20, rowY + 13, 0);
        g.pose().scale(0.78f, 0.78f, 1.0f);
        g.drawString(this.font, costStr, 0, 0, 0xFFFFFFFF);
        g.pose().popPose();

        if (!preview.isEmpty() && mouseX >= x && mouseX < x + 236 && mouseY >= rowY && mouseY < rowY + 26) {
            this.hoveredStack = preview;
        }
    }

    private String formatCost(HuntStorage.HuntProfile p, HuntSpecies s, HuntElement e, int[] cost) {
        StringBuilder sb = new StringBuilder();
        HuntElement.TrophyRarity[] rarities = HuntElement.TrophyRarity.values();
        for (int i = 0; i < rarities.length; i++) {
            if (cost[i] <= 0) continue;
            int have = p.getMaterial(s, e, rarities[i]);
            String col = have >= cost[i] ? "§a" : "§c";
            String name;
            if (rarities[i] == HuntElement.TrophyRarity.TEMPERED) name = "Зак.";
            else if (rarities[i] == HuntElement.TrophyRarity.ARCH) name = "Арх.";
            else {
                name = s.lootNames[i];
                if (name.length() > 4) name = name.substring(0, 3) + ".";
            }
            sb.append(col).append(name).append(have).append("/").append(cost[i]).append(" ");
        }
        return sb.toString().trim();
    }

    private void renderMaterials(GuiGraphics g, HuntStorage.HuntProfile prof, int mouseX, int mouseY) {
        HuntElement[] elems = HuntElement.values();
        HuntElement.TrophyRarity[] rarities = HuntElement.TrophyRarity.values();

        int startX = leftPos + 116;
        int startY = topPos + 54;
        int gridX = startX + 62;
        int colW = 41;

        g.drawString(this.font, "§6" + selectedSpecies.displayName, startX, startY, 0xFFFFFFFF);
        g.fill(gridX + 4 * colW - 3, startY - 2, gridX + 4 * colW - 2, startY + 172, 0xFF4A3B28);

        for (int r = 0; r < rarities.length; r++) {
            String lbl;
            if (rarities[r] == HuntElement.TrophyRarity.TEMPERED) lbl = "Закал.";
            else if (rarities[r] == HuntElement.TrophyRarity.ARCH) lbl = "Архи";
            else {
                lbl = selectedSpecies.lootNames[r];
                if (lbl.length() > 6) lbl = lbl.substring(0, 5) + ".";
            }
            int cx = gridX + r * colW;
            g.pose().pushPose();
            g.pose().translate(cx, startY + 1, 0);
            g.pose().scale(0.82f, 0.82f, 1.0f);
            g.drawString(this.font, rarities[r].colorCode + lbl, 0, 0, 0xFFFFFFFF);
            g.pose().popPose();
        }

        for (int eIdx = 0; eIdx < elems.length; eIdx++) {
            HuntElement e = elems[eIdx];
            int rowY = startY + 20 + eIdx * 25;
            g.drawString(this.font, e.colorCode + e.displayName, startX, rowY + 4, 0xFFFFFFFF);

            for (int rIdx = 0; rIdx < rarities.length; rIdx++) {
                HuntElement.TrophyRarity r = rarities[rIdx];
                int qty = prof.getMaterial(selectedSpecies, e, r);
                int colX = gridX + rIdx * colW;
                g.renderItem(new ItemStack(r.iconItem), colX, rowY);
                g.drawString(this.font, qty > 0 ? "§f" + qty : "§80", colX + 17, rowY + 4, 0xFFFFFFFF);

                if (mouseX >= colX && mouseX < colX + colW && mouseY >= rowY && mouseY < rowY + 18) {
                    this.hoveredTooltip = List.of(
                            Component.literal(r.colorCode + selectedSpecies.getLootName(r) + " §7(" + e.colorCode + e.displayName + "§7)"),
                            Component.literal("§8" + r.rarityLabel + " • В наличии: §f" + qty)
                    );
                }
            }
        }
    }

    private void renderStats(GuiGraphics g, HuntStorage.HuntProfile prof) {
        int x = leftPos + 18;
        int y = topPos + 54;

        g.drawString(this.font, "§7Ранг охотника: " + prof.getRankName(), x, y, 0xFFFFFFFF);
        g.drawString(this.font, "§7Всего побеждено: §f" + prof.totalHunts
                + " §8(§d◈ " + prof.getTierKills(HuntTier.TEMPERED)
                + " §8| §4♛ " + prof.getTierKills(HuntTier.ARCH_TEMPERED) + "§8)", x, y + 15, 0xFFFFFFFF);
        g.drawString(this.font, "§7Выковано снаряжения: §f" + prof.craftsDone, x, y + 30, 0xFFFFFFFF);
        g.drawString(this.font, "§7Крупнейший трофей: " + prof.getCrownLabel(), x, y + 45, 0xFFFFFFFF);

        g.drawString(this.font, "§6По стихиям:", x, y + 70, 0xFFFFFFFF);
        HuntElement[] elems = HuntElement.values();
        for (int i = 0; i < elems.length; i++) {
            HuntElement e = elems[i];
            int k = prof.getElementKills(e);
            int rowY = y + 86 + i * 16;
            g.drawString(this.font, e.colorCode + e.displayName + "§7: §f" + k, x, rowY, 0xFFFFFFFF);
            int barW = Math.min(100, k * 5);
            g.fill(x + 92, rowY + 2, x + 192, rowY + 8, 0xFF222222);
            if (barW > 0) {
                g.fill(x + 92, rowY + 2, x + 92 + barW, rowY + 8, 0xFF000000 | e.rgbColor);
            }
        }

        int rx = leftPos + 236;
        g.drawString(this.font, "§6Топ видов:", rx, y + 70, 0xFFFFFFFF);
        HuntSpecies[] sorted = Arrays.copyOf(HuntSpecies.values(), HuntSpecies.values().length);
        Arrays.sort(sorted, (a, b) -> Integer.compare(prof.getSpeciesKills(b), prof.getSpeciesKills(a)));
        for (int i = 0; i < 6 && i < sorted.length; i++) {
            HuntSpecies sp = sorted[i];
            g.drawString(this.font, "§f" + sp.displayName + "§7: §e" + prof.getSpeciesKills(sp), rx, y + 86 + i * 16, 0xFFFFFFFF);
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
