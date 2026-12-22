package crazypants.enderio.machine.invpanel.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import codechicken.nei.PositionedStack;
import codechicken.nei.api.IOverlayHandler;
import codechicken.nei.recipe.GuiOverlayButton.ItemOverlayState;
import codechicken.nei.recipe.IRecipeHandler;
import crazypants.enderio.machine.invpanel.GuiInventoryPanel;
import crazypants.enderio.machine.invpanel.InventoryPanelContainer;
import crazypants.enderio.machine.invpanel.StoredCraftingRecipe;

public class InventoryPanelNEIOverlayHandler implements IOverlayHandler {

    /** Position of the top left slot of the crafting grid in NEI's crafting recipes. */
    public static final int NEI_OFFSET_X = 25;
    public static final int NEI_OFFSET_Y = 6;

    @Override
    public void overlayRecipe(GuiContainer gui, IRecipeHandler recipe, int recipeIndex, boolean shift) {
        GuiInventoryPanel guiInvPanel = (GuiInventoryPanel) gui;
        InventoryPanelContainer c = guiInvPanel.getContainer();
        List<PositionedStack> ingredients = recipe.getIngredientStacks(recipeIndex);

        ItemStack[][] slots = mapSlots(ingredients);
        if (slots == null) {
            guiInvPanel.setCraftingHelper(null);
            return;
        }
        CraftingHelperNEI helper = new CraftingHelperNEI(slots);
        guiInvPanel.setCraftingHelper(helper);
        if (shift) {
            if (helper.matchesGrid(c.getCraftingGridSlots())) {
                helper.refill(guiInvPanel, 64);
            } else {
                // the server moves the items of the grid into the network, fill the grid once that is done
                c.requestClearCraftingGrid();
                guiInvPanel.scheduleRefill(64);
            }
        }
    }

    /**
     * Marks the ingredients NEI shows as present or missing. Unlike the default implementation this also counts the
     * items stored in the inventory panel network, the same sources the panel uses when it fills the crafting grid.
     */
    @Override
    public List<ItemOverlayState> presenceOverlay(GuiContainer gui, IRecipeHandler recipe, int recipeIndex) {
        GuiInventoryPanel guiInvPanel = (GuiInventoryPanel) gui;
        InventoryPanelContainer c = guiInvPanel.getContainer();

        Map<Item, List<ItemStack>> available = new HashMap<>();
        addSlots(available, c.getCraftingGridSlots());
        addSlots(available, c.getPlayerInventorySlots());
        addSlots(available, c.getPlayerHotbarSlots());
        InventoryDatabaseClient db = guiInvPanel.getDatabase();
        if (db != null) {
            List<ItemEntry> entries = new ArrayList<>();
            db.getItems(entries);
            for (ItemEntry entry : entries) {
                if (entry.getCount() > 0) {
                    addStack(available, entry.makeItemStack());
                }
            }
        }

        List<ItemOverlayState> result = new ArrayList<>();
        for (PositionedStack ingredient : recipe.getIngredientStacks(recipeIndex)) {
            ItemStack used = findIngredient(available, ingredient);
            if (used != null) {
                used.stackSize--;
            }
            result.add(new ItemOverlayState(ingredient, used != null));
        }
        return result;
    }

    private static void addSlots(Map<Item, List<ItemStack>> available, Collection<Slot> slots) {
        for (Slot slot : slots) {
            ItemStack stack = slot.getStack();
            if (stack != null && stack.stackSize > 0) {
                addStack(available, stack.copy());
            }
        }
    }

    private static void addStack(Map<Item, List<ItemStack>> available, ItemStack stack) {
        if (stack.getItem() == null) {
            return;
        }
        List<ItemStack> list = available.get(stack.getItem());
        if (list == null) {
            list = new ArrayList<>();
            available.put(stack.getItem(), list);
        }
        list.add(stack);
    }

    private static ItemStack findIngredient(Map<Item, List<ItemStack>> available, PositionedStack ingredient) {
        for (ItemStack permutation : ingredient.items) {
            if (permutation == null) {
                continue;
            }
            List<ItemStack> list = available.get(permutation.getItem());
            if (list == null) {
                continue;
            }
            for (ItemStack stack : list) {
                if (stack.stackSize > 0 && (ingredient.contains(stack)
                        || StoredCraftingRecipe.isIngredientCompatible(permutation, stack))) {
                    return stack;
                }
            }
        }
        return null;
    }

    private static ItemStack[][] mapSlots(List<PositionedStack> ingredients) {
        ItemStack[][] slots = new ItemStack[9][];
        for (PositionedStack pstack : ingredients) {
            int dx = pstack.relx - NEI_OFFSET_X;
            int dy = pstack.rely - NEI_OFFSET_Y;
            if (dx < 0 || dy < 0 || dx % 18 != 0 || dy % 18 != 0 || dx / 18 > 2 || dy / 18 > 2) {
                return null;
            }
            slots[(dy / 18) * 3 + dx / 18] = pstack.items;
        }
        return slots;
    }
}
