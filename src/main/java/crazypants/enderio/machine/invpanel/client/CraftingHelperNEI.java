package crazypants.enderio.machine.invpanel.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import codechicken.nei.LayoutManager;
import codechicken.nei.OffsetPositioner;
import codechicken.nei.PositionedStack;
import codechicken.nei.api.DefaultOverlayRenderer;
import cpw.mods.fml.common.Optional;
import crazypants.enderio.machine.invpanel.GuiInventoryPanel;

public class CraftingHelperNEI extends CraftingHelper {

    public CraftingHelperNEI(ItemStack[][] ingredients) {
        super(ingredients);
    }

    @Override
    @Optional.Method(modid = "NotEnoughItems")
    public void install(GuiInventoryPanel gui) {
        super.install(gui);
        // NEI draws the overlay on the slots at the same position, so use the current position of the grid slots
        List<Slot> craftingGrid = gui.getContainer().getCraftingGridSlots();
        List<PositionedStack> list = new ArrayList<>();
        for (int idx = 0; idx < 9 && idx < craftingGrid.size(); idx++) {
            ItemStack[] ingredient = ingredients[idx];
            if (ingredient != null) {
                Slot slot = craftingGrid.get(idx);
                list.add(new PositionedStack(ingredient, slot.xDisplayPosition, slot.yDisplayPosition));
            }
        }
        LayoutManager.overlayRenderer = new DefaultOverlayRenderer(list, new OffsetPositioner(0, 0));
    }

    @Override
    @Optional.Method(modid = "NotEnoughItems")
    public void remove() {
        super.remove();
        LayoutManager.overlayRenderer = null;
    }
}
