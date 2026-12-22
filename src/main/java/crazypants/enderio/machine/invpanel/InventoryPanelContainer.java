package crazypants.enderio.machine.invpanel;

import java.awt.Point;
import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ICrafting;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.inventory.Slot;
import net.minecraft.inventory.SlotCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerDestroyItemEvent;

import com.enderio.core.client.gui.widget.GhostBackgroundItemSlot;
import com.enderio.core.client.gui.widget.GhostSlot;
import com.enderio.core.common.util.ItemUtil;

import cpw.mods.fml.common.FMLCommonHandler;
import crazypants.enderio.EnderIO;
import crazypants.enderio.Log;
import crazypants.enderio.machine.gui.AbstractMachineContainer;
import crazypants.enderio.machine.invpanel.server.ChangeLog;
import crazypants.enderio.machine.invpanel.server.InventoryDatabaseServer;
import crazypants.enderio.machine.invpanel.server.ItemEntry;
import crazypants.enderio.network.PacketHandler;

public class InventoryPanelContainer extends AbstractMachineContainer<TileInventoryPanel> implements ChangeLog {

    /** Left edge of the main panel. The column left of it holds the buttons, the filter and the stored recipes. */
    /** Left column: buttons, filter, input slots and stored recipes, two slots wide. */
    public static final int LEFT_X = 0;
    public static final int LEFT_WIDTH = 44;
    public static final int PANEL_X = LEFT_X + LEFT_WIDTH + 1;

    /** Slots for items that go into the network, below the filter. */
    public static final int INPUT_SLOT_X = LEFT_X + 5;
    public static final int INPUT_SLOT_Y = 46;
    public static final int INPUT_COLUMNS = 2;
    public static final int INPUT_ROWS = 5;
    public static final int PANEL_WIDTH = 195;

    public static final int CRAFTING_GRID_X = PANEL_X + 30;
    public static final int CRAFTING_RESULT_X = PANEL_X + 122;
    public static final int PLAYER_INV_X = PANEL_X + 8;

    // the buttons and the filter slot form a 2x2 grid aligned with the input slots
    public static final int FILTER_SLOT_X = LEFT_X + 23;
    public static final int FILTER_SLOT_Y = 24;

    // Slot positions of the default layout. The GUI moves the slots when it changes the number of item rows.
    public static final int DEFAULT_CRAFTING_TOP = 122;
    public static final int DEFAULT_INVENTORY_TOP = 190;

    public static final int ACTION_INSERT_HELD = 0;
    public static final int ACTION_INSERT_HELD_ONE = 1;
    public static final int ACTION_CLEAR_GRID = 2;

    private final HashSet<ItemEntry> changedItems;

    private Slot slotFilter;

    private int slotCraftResult;
    private int firstSlotCraftingGrid;
    private int firstSlotInput;
    private int endSlotInput;
    private int endSlotCraftingGrid;

    private boolean storedRecipeExists;

    public InventoryPanelContainer(InventoryPlayer playerInv, TileInventoryPanel te) {
        super(playerInv, te);
        te.eventHandler = this;

        if (te.getWorldObj().isRemote) {
            changedItems = null;
        } else {
            changedItems = new HashSet<>();
        }
    }

    @Override
    protected void addMachineSlots(InventoryPlayer playerInv) {
        slotCraftResult = inventorySlots.size();
        addSlotToContainer(
                new SlotCrafting(
                        playerInv.player,
                        getInv(),
                        getInv(),
                        TileInventoryPanel.SLOT_CRAFTING_RESULT,
                        CRAFTING_RESULT_X,
                        DEFAULT_CRAFTING_TOP + 18) {

                    @Override
                    public void onPickupFromSlot(EntityPlayer player, ItemStack p_82870_2_) {
                        FMLCommonHandler.instance().firePlayerCraftingEvent(player, p_82870_2_, getInv());
                        boolean server = !player.worldObj.isRemote;
                        for (int i = TileInventoryPanel.SLOT_CRAFTING_START; i
                                < TileInventoryPanel.SLOT_CRAFTING_RESULT; i++) {
                            ItemStack itemstack = getInv().getStackInSlot(i);
                            if (itemstack == null) continue;

                            ItemStack consumed = itemstack.copy();
                            consumed.stackSize = 1;
                            getInv().decrStackSize(i, 1);
                            if (!itemstack.getItem().hasContainerItem(itemstack)) {
                                if (server) {
                                    // like an AE crafting terminal: take the ingredient from the network if possible
                                    refillFromNetwork(i, consumed);
                                }
                                continue;
                            }

                            ItemStack containerIS = itemstack.getItem().getContainerItem(itemstack);
                            if (containerIS == null) {
                                // e.g. a GregTech tool that broke during this craft
                                continue;
                            }
                            if (containerIS.isItemStackDamageable()
                                    && containerIS.getItemDamage() > containerIS.getMaxDamage()) {
                                MinecraftForge.EVENT_BUS.post(new PlayerDestroyItemEvent(player, containerIS));
                                continue;
                            }

                            // Tools (e.g. GregTech tools) return a damaged copy of themselves. Keep them in the
                            // grid so the recipe can be crafted again right away.
                            boolean keepInGrid = !itemstack.getItem().doesContainerItemLeaveCraftingGrid(itemstack)
                                    || containerIS.getItem() == itemstack.getItem();
                            if (keepInGrid && getInv().getStackInSlot(i) == null) {
                                getInv().setInventorySlotContents(i, containerIS);
                                continue;
                            }
                            if (server && insertIntoNetwork(containerIS)) continue;
                            if (player.inventory.addItemStackToInventory(containerIS)) continue;
                            if (getInv().getStackInSlot(i) == null) {
                                getInv().setInventorySlotContents(i, containerIS);
                            } else {
                                player.dropPlayerItemWithRandomChoice(containerIS, false);
                            }
                        }
                        if (server) {
                            sendChangeLog();
                        }
                    }

                    @Override
                    public ItemStack decrStackSize(int p_75209_1_) {
                        if (this.getHasStack()) {
                            // on a right click we are asked to craft half a result. Ignore that.
                            return super.decrStackSize(this.getStack().stackSize);
                        }
                        return super.decrStackSize(p_75209_1_);
                    }
                });

        firstSlotCraftingGrid = inventorySlots.size();
        for (int y = 0, i = TileInventoryPanel.SLOT_CRAFTING_START; y < 3; y++) {
            for (int x = 0; x < 3; x++, i++) {
                addSlotToContainer(
                        new Slot(getInv(), i, CRAFTING_GRID_X + x * 18, DEFAULT_CRAFTING_TOP + y * 18));
            }
        }
        endSlotCraftingGrid = inventorySlots.size();

        // items put here are moved into the network by the tile entity
        firstSlotInput = inventorySlots.size();
        for (int y = 0, i = TileInventoryPanel.SLOT_RETURN_START; y < INPUT_ROWS; y++) {
            for (int x = 0; x < INPUT_COLUMNS; x++, i++) {
                addSlotToContainer(new Slot(getInv(), i, INPUT_SLOT_X + x * 18, INPUT_SLOT_Y + y * 18));
            }
        }
        endSlotInput = inventorySlots.size();

        slotFilter = addSlotToContainer(
                new Slot(getInv(), TileInventoryPanel.SLOT_VIEW_FILTER, FILTER_SLOT_X, FILTER_SLOT_Y) {

                    @Override
                    public int getSlotStackLimit() {
                        return 1;
                    }
                });
    }

    /**
     * Moves the slots to their place in the current GUI layout. Only used on the client.
     */
    public void setLayout(int craftingTop, int inventoryTop) {
        Slot result = getSlot(slotCraftResult);
        result.xDisplayPosition = CRAFTING_RESULT_X;
        result.yDisplayPosition = craftingTop + 18;
        for (int i = firstSlotCraftingGrid; i < endSlotCraftingGrid; i++) {
            Slot slot = getSlot(i);
            int idx = i - firstSlotCraftingGrid;
            slot.xDisplayPosition = CRAFTING_GRID_X + (idx % 3) * 18;
            slot.yDisplayPosition = craftingTop + (idx / 3) * 18;
        }
        for (int i = startPlayerSlot; i < endPlayerSlot; i++) {
            Slot slot = getSlot(i);
            int idx = i - startPlayerSlot;
            slot.xDisplayPosition = PLAYER_INV_X + (idx % 9) * 18;
            slot.yDisplayPosition = inventoryTop + (idx / 9) * 18;
        }
        for (int i = startHotBarSlot; i < endHotBarSlot; i++) {
            Slot slot = getSlot(i);
            slot.xDisplayPosition = PLAYER_INV_X + (i - startHotBarSlot) * 18;
            slot.yDisplayPosition = inventoryTop + 58;
        }
    }

    /**
     * Inserts the stack into the network. Server only.
     *
     * @return true if the whole stack was inserted
     */
    private boolean insertIntoNetwork(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0) {
            return true;
        }
        TileInventoryPanel te = getInventoryPanel();
        InventoryDatabaseServer db = te.getDatabaseServer();
        if (db != null && db.insertItems(stack, te) > 0) {
            sendChangeLog();
        }
        return stack.stackSize <= 0;
    }

    /**
     * Puts one item that was used for crafting back into the crafting grid, taking it from the network. Server only.
     */
    private void refillFromNetwork(int slot, ItemStack consumed) {
        if (!consumed.isStackable()) {
            return;
        }
        ItemStack current = getInv().getStackInSlot(slot);
        if (current != null && !ItemUtil.areStackMergable(current, consumed)) {
            return;
        }
        TileInventoryPanel te = getInventoryPanel();
        InventoryDatabaseServer db = te.getDatabaseServer();
        if (db == null || !db.isOperational()) {
            return;
        }
        ItemEntry entry = db.lookupItem(consumed, null, false);
        if (entry == null || db.extractItems(entry, 1, te) <= 0) {
            return;
        }
        ItemStack refilled;
        if (current == null) {
            refilled = consumed.copy();
        } else {
            refilled = current.copy();
            refilled.stackSize++;
        }
        getInv().setInventorySlotContents(slot, refilled);
    }

    /**
     * Inserts the item held by the player into the network. Server only.
     */
    public void executeInsertHeld(EntityPlayerMP player, boolean single) {
        ItemStack held = player.inventory.getItemStack();
        if (held == null || held.stackSize <= 0) {
            return;
        }
        ItemStack toInsert = held.copy();
        if (single) {
            toInsert.stackSize = 1;
        }
        int count = toInsert.stackSize;
        insertIntoNetwork(toInsert);
        int inserted = count - toInsert.stackSize;
        if (inserted > 0) {
            held.stackSize -= inserted;
            if (held.stackSize <= 0) {
                player.inventory.setItemStack(null);
            }
            player.updateHeldItem();
        }
    }

    /**
     * Moves the content of the crafting grid into the network, or into the player inventory if the network is full.
     * Server only.
     */
    public void executeClearCraftingGrid() {
        for (Slot slot : getCraftingGridSlots()) {
            if (slot.getHasStack()) {
                ItemStack stack = slot.getStack().copy();
                insertIntoNetwork(stack);
                if (stack.stackSize > 0) {
                    mergeItemStack(stack, startPlayerSlot, endHotBarSlot, false);
                }
                slot.putStack(stack.stackSize > 0 ? stack : null);
            }
        }
    }

    public boolean isCraftingGridEmpty() {
        for (Slot slot : getCraftingGridSlots()) {
            if (slot.getHasStack()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Asks the server to move the content of the crafting grid into the network. Client only.
     */
    public void requestClearCraftingGrid() {
        if (!isCraftingGridEmpty()) {
            PacketHandler.INSTANCE.sendToServer(new PacketInventoryPanelAction(ACTION_CLEAR_GRID));
        }
    }

    /**
     * Asks the server to insert the item held by the player into the network. Client only.
     */
    public void requestInsertHeld(boolean single) {
        PacketHandler.INSTANCE.sendToServer(
                new PacketInventoryPanelAction(single ? ACTION_INSERT_HELD_ONE : ACTION_INSERT_HELD));
    }

    @Override
    public ItemStack slotClick(int slotId, int button, int mode, EntityPlayer player) {
        if (mode == 1 && slotId == slotCraftResult) {
            return shiftCraft(player);
        }
        return super.slotClick(slotId, button, mode, player);
    }

    /**
     * Shift-click on the crafting result: crafts up to one stack of the result, refilling the grid from the network.
     * Vanilla would do this recursively, which could get very deep with the network refilling the grid.
     */
    private ItemStack shiftCraft(EntityPlayer player) {
        Slot slot = getSlot(slotCraftResult);
        ItemStack first = slot.getStack();
        if (first == null || !slot.canTakeStack(player)) {
            return null;
        }
        first = first.copy();
        int limit = Math.max(1, first.getMaxStackSize());
        int crafted = 0;
        ItemStack result = null;
        while (crafted < limit) {
            ItemStack current = slot.getStack();
            if (current == null || !current.isItemEqual(first) || !ItemStack.areItemStackTagsEqual(current, first)) {
                break;
            }
            ItemStack moved = transferStackInSlot(player, slotCraftResult);
            if (moved == null) {
                break;
            }
            result = moved;
            crafted += moved.stackSize;
        }
        return result;
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int slotIndex) {
        boolean fromGrid = slotIndex >= firstSlotCraftingGrid && slotIndex < endSlotCraftingGrid;
        if (!fromGrid) {
            return super.transferStackInSlot(player, slotIndex);
        }
        Slot slot = getSlot(slotIndex);
        if (slot == null || !slot.getHasStack() || player.worldObj.isRemote) {
            // the network is only known on the server, the client gets the result from it
            return null;
        }
        ItemStack stack = slot.getStack().copy();
        ItemStack original = stack.copy();
        insertIntoNetwork(stack);
        if (stack.stackSize > 0) {
            mergeItemStack(stack, startPlayerSlot, endHotBarSlot, false);
        }
        if (stack.stackSize == original.stackSize) {
            return null;
        }
        slot.putStack(stack.stackSize > 0 ? stack : null);
        return original;
    }

    public void createGhostSlots(List<GhostSlot> slots) {
        slots.add(new GhostBackgroundItemSlot(EnderIO.itemBasicFilterUpgrade, FILTER_SLOT_X, FILTER_SLOT_Y));
    }

    @Override
    public Point getPlayerInventoryOffset() {
        return new Point(PLAYER_INV_X, DEFAULT_INVENTORY_TOP);
    }

    @Override
    public void onContainerClosed(EntityPlayer player) {
        super.onContainerClosed(player);
        if (!getInv().getWorldObj().isRemote) {
            ((TileInventoryPanel) getInv()).eventHandler = null;
        }
        removeChangeLog();
    }

    public TileInventoryPanel getInventoryPanel() {
        return (TileInventoryPanel) getInv();
    }

    public Slot getSlotFilter() {
        return slotFilter;
    }

    public List<Slot> getCraftingGridSlots() {
        return inventorySlots.subList(firstSlotCraftingGrid, endSlotCraftingGrid);
    }

    public Slot getCraftingResultSlot() {
        return getSlot(slotCraftResult);
    }

    public List<Slot> getInputSlots() {
        return inventorySlots.subList(firstSlotInput, endSlotInput);
    }

    public List<Slot> getPlayerInventorySlots() {
        return inventorySlots.subList(startPlayerSlot, endPlayerSlot);
    }

    public List<Slot> getPlayerHotbarSlots() {
        return inventorySlots.subList(startHotBarSlot, endHotBarSlot);
    }

    private void removeChangeLog() {
        if (changedItems != null) {
            InventoryDatabaseServer db = getInventoryPanel().getDatabaseServer();
            if (db != null) {
                db.removeChangeLog(this);
            }
        }
    }

    @Override
    public void removeCraftingFromCrafters(ICrafting crafting) {
        super.removeCraftingFromCrafters(crafting);
        removeChangeLog();
    }

    @Override
    public void addCraftingToCrafters(ICrafting crafting) {
        if (changedItems != null) {
            sendChangeLog();
        }
        super.addCraftingToCrafters(crafting);
        if (changedItems != null) {
            InventoryDatabaseServer db = getInventoryPanel().getDatabaseServer();
            if (db != null) {
                db.addChangeLog(this);
                if (crafting instanceof EntityPlayerMP) {
                    try {
                        byte[] compressed = db.compressItemList();
                        PacketItemList pil = new PacketItemList(getInventoryPanel(), db.getGeneration(), compressed);
                        PacketHandler.sendTo(pil, (EntityPlayerMP) crafting);
                    } catch (IOException ex) {
                        Logger.getLogger(InventoryPanelContainer.class.getName())
                                .log(Level.SEVERE, "Exception while compressing item list", ex);
                    }
                }
            }
        }
    }

    @Override
    public void onCraftMatrixChanged(IInventory inv) {
        InventoryCrafting tmp = new InventoryCrafting(new Container() {

            @Override
            public boolean canInteractWith(EntityPlayer ep) {
                return false;
            }
        }, 3, 3);

        for (int i = 0; i < 9; i++) {
            tmp.setInventorySlotContents(i, getInv().getStackInSlot(i));
        }

        getInv().setInventorySlotContents(
                9,
                CraftingManager.getInstance().findMatchingRecipe(tmp, getInv().getWorldObj()));

        checkCraftingRecipes();
    }

    public void checkCraftingRecipes() {
        storedRecipeExists = false;
        int storedCraftingRecipes = getInventoryPanel().getStoredCraftingRecipes();
        if (hasCraftingRecipe() && storedCraftingRecipes > 0) {
            List<Slot> craftingGrid = getCraftingGridSlots();
            for (int idx = 0; idx < storedCraftingRecipes; idx++) {
                if (getInventoryPanel().getStoredCraftingRecipe(idx).isEqual(craftingGrid)) {
                    storedRecipeExists = true;
                    break;
                }
            }
        }
    }

    @Override
    public boolean func_94530_a(ItemStack par1, Slot slot) {
        return !(slot instanceof SlotCrafting) && super.func_94530_a(par1, slot);
    }

    public boolean hasCraftingRecipe() {
        return getSlot(slotCraftResult).getHasStack();
    }

    public boolean hasNewCraftingRecipe() {
        return hasCraftingRecipe() && !storedRecipeExists;
    }

    @Override
    protected List<SlotRange> getTargetSlotsForTransfer(int slotIndex, Slot slot) {
        if (slotIndex == slotCraftResult || (slotIndex >= firstSlotInput && slotIndex < endSlotInput)) {
            return Collections.singletonList(getPlayerInventorySlotRange(true));
        }
        if (slotIndex >= startPlayerSlot && slotIndex < endHotBarSlot) {
            // shift click from the player inventory: into the input slots
            return Collections.singletonList(new SlotRange(firstSlotInput, endSlotInput, false));
        }
        return Collections.emptyList();
    }

    @Override
    public void entryChanged(ItemEntry entry) {
        changedItems.add(entry);
    }

    @Override
    public void databaseReset() {
        changedItems.clear();
    }

    @Override
    public void sendChangeLog() {
        if (!changedItems.isEmpty() && !crafters.isEmpty()) {
            InventoryDatabaseServer db = getInventoryPanel().getDatabaseServer();
            if (db != null) {
                try {
                    byte[] compressed = db.compressChangedItems(changedItems);
                    PacketItemList pil = new PacketItemList(getInventoryPanel(), db.getGeneration(), compressed);
                    for (Object crafting : crafters) {
                        if (crafting instanceof EntityPlayerMP) {
                            PacketHandler.sendTo(pil, (EntityPlayerMP) crafting);
                        }
                    }
                } catch (IOException ex) {
                    Logger.getLogger(InventoryPanelContainer.class.getName())
                            .log(Level.SEVERE, "Exception while compressing changed items", ex);
                }
            }
        }
        changedItems.clear();
    }

    public int getSlotIndex(IInventory inv, int index) {
        for (int i = 0; i < inventorySlots.size(); i++) {
            Slot slot = (Slot) inventorySlots.get(i);
            if (slot.isSlotInInventory(inv, index)) {
                return i;
            }
        }
        return -1;
    }

    public void executeFetchItems(EntityPlayerMP player, int generation, int dbID, int targetSlot, int count) {
        TileInventoryPanel te = getInventoryPanel();
        InventoryDatabaseServer db = te.getDatabaseServer();
        if (db == null || db.getGeneration() != generation || !db.isCurrent()) {
            return;
        }
        ItemEntry entry = db.getExistingItem(dbID);
        if (entry != null) {
            ItemStack targetStack;
            Slot slot;
            int maxStackSize;

            if (targetSlot < 0) {
                slot = null;
                targetStack = player.inventory.getItemStack();
                maxStackSize = player.inventory.getInventoryStackLimit();
            } else {
                slot = getSlot(targetSlot);
                targetStack = slot.getStack();
                maxStackSize = slot.getSlotStackLimit();
            }

            ItemStack tmpStack = new ItemStack(entry.getItem(), 0, entry.meta);

            Log.info(
                    "Loading item from ID " + entry.itemID
                            + ". Result: "
                            + Item.itemRegistry.getNameForObject(tmpStack.getItem())
                            + "  side: "
                            + FMLCommonHandler.instance().getEffectiveSide());

            tmpStack.stackTagCompound = entry.nbt;
            maxStackSize = Math.min(maxStackSize, tmpStack.getMaxStackSize());

            if (targetStack != null && targetStack.stackSize > 0) {
                if (!ItemUtil.areStackMergable(tmpStack, targetStack)) {
                    return;
                }
            } else {
                targetStack = tmpStack.copy();
            }

            count = Math.min(count, maxStackSize - targetStack.stackSize);
            if (count > 0) {
                int extracted = db.extractItems(entry, count, te);
                if (extracted > 0) {
                    targetStack.stackSize += extracted;

                    sendChangeLog();

                    if (slot != null) {
                        slot.putStack(targetStack);
                    } else {
                        player.inventory.setItemStack(targetStack);
                        player.updateHeldItem();
                    }
                }
            }
        }
    }

    public boolean moveItems(int fromSlot, int toSlotStart, int toSlotEnd, int amount) {
        if (!executeMoveItems(fromSlot, toSlotStart, toSlotEnd, amount)) {
            return false;
        }
        if (getInv().getWorldObj().isRemote) {
            PacketHandler.INSTANCE.sendToServer(new PacketMoveItems(fromSlot, toSlotStart, toSlotEnd, amount));
        }
        return true;
    }

    public boolean executeMoveItems(int fromSlot, int toSlotStart, int toSlotEnd, int amount) {
        if ((fromSlot >= toSlotStart && fromSlot < toSlotEnd) || toSlotEnd <= toSlotStart || amount <= 0) {
            return false;
        }

        Slot srcSlot = getSlot(fromSlot);
        ItemStack src = srcSlot.getStack();
        if (src != null) {
            ItemStack toMove = src.copy();
            toMove.stackSize = Math.min(src.stackSize, amount);
            int remaining = src.stackSize - toMove.stackSize;
            if (mergeItemStack(toMove, toSlotStart, toSlotEnd, false)) {
                remaining += toMove.stackSize;
                if (remaining == 0) {
                    srcSlot.putStack(null);
                } else {
                    src.stackSize = remaining;
                    srcSlot.onSlotChanged();
                }
                return true;
            }
        }
        return false;
    }
}
