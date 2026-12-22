package crazypants.enderio.machine.invpanel;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import com.enderio.core.client.gui.button.IconButton;
import com.enderio.core.client.gui.button.MultiIconButton;
import com.enderio.core.client.gui.button.ToggleButton;
import com.enderio.core.client.gui.widget.GhostSlot;
import com.enderio.core.client.gui.widget.GuiToolTip;
import com.enderio.core.client.gui.widget.TextFieldEnder;
import com.enderio.core.client.handlers.SpecialTooltipHandler;
import com.enderio.core.client.render.EnderWidget;
import com.enderio.core.client.render.RenderUtil;
import com.enderio.core.common.util.ItemUtil;

import codechicken.nei.LayoutManager;
import yalter.mousetweaks.api.IMTModGuiContainer;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.Optional;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import crazypants.enderio.EnderIO;
import crazypants.enderio.config.Config;
import crazypants.enderio.fluid.Fluids;
import crazypants.enderio.gui.IconEIO;
import crazypants.enderio.machine.gui.GuiMachineBase;
import crazypants.enderio.machine.invpanel.client.CraftingHelper;
import crazypants.enderio.machine.invpanel.client.DatabaseView;
import crazypants.enderio.machine.invpanel.client.InventoryDatabaseClient;
import crazypants.enderio.machine.invpanel.client.ItemEntry;
import crazypants.enderio.machine.invpanel.client.SortOrder;
import crazypants.enderio.network.PacketHandler;
import crazypants.enderio.tool.SmartTank;

@SideOnly(Side.CLIENT)
@Optional.Interface(iface = "yalter.mousetweaks.api.IMTModGuiContainer", modid = "MouseTweaks")
public class GuiInventoryPanel extends GuiMachineBase<TileInventoryPanel> implements IMTModGuiContainer {

    private static final ResourceLocation CRAFTING_TABLE_TEXTURE = new ResourceLocation(
            "textures/gui/container/crafting_table.png");

    private static final int ID_SORT = 9876;
    private static final int ID_CLEAR = 9877;
    private static final int ID_SYNC = 9878;
    private static final int ID_EXPAND = 9879;

    private static final int PANEL_X = InventoryPanelContainer.PANEL_X;
    private static final int PANEL_WIDTH = InventoryPanelContainer.PANEL_WIDTH;
    /** Left column: buttons, filter slot and stored recipes. */
    private static final int LEFT_X = InventoryPanelContainer.LEFT_X;
    private static final int LEFT_WIDTH = InventoryPanelContainer.LEFT_WIDTH;
    /** The two columns of the 2x2 button grid, the same as the input slot columns. */
    private static final int LEFT_BUTTON_X = InventoryPanelContainer.INPUT_SLOT_X;
    private static final int LEFT_BUTTON_X2 = LEFT_BUTTON_X + 18;
    /** Stored recipes, two per row below the input slots. */
    private static final int RECIPE_X = InventoryPanelContainer.INPUT_SLOT_X;
    private static final int RECIPE_Y = InventoryPanelContainer.INPUT_SLOT_Y
            + InventoryPanelContainer.INPUT_ROWS * 18
            + 6;

    /** Right column: the fuel tank. */
    private static final int SIDE_X = PANEL_X + PANEL_WIDTH + 1;
    private static final int SIDE_WIDTH = 24;

    private static final ResourceLocation CREATIVE_TABS_TEXTURE = new ResourceLocation(
            "textures/gui/container/creative_inventory/tabs.png");
    private static final int SCROLL_X = PANEL_X + 8 + 9 * 18 + 4;
    private static final int SCROLL_WIDTH = 12;
    private static final int SCROLL_THUMB_HEIGHT = 15;

    /** The search field covers the right part of the header, aligned with the item grid. */
    private static final int SEARCH_X = PANEL_X + 8 + 5 * 18 + 6;
    private static final int SEARCH_WIDTH = PANEL_X + 8 + 9 * 18 - 2 - SEARCH_X;

    private static final int GRID_X = PANEL_X + 8;

    /** The clear button sits at the bottom right corner of the crafting grid. */
    private static final int CLEAR_X = InventoryPanelContainer.CRAFTING_GRID_X + 3 * 18 + 1;
    private static final int CLEAR_DY = 3 * 18 - 2 - 8;
    private static final int GRID_Y = 18;
    private static final int GHOST_COLUMNS = 9;
    private static final int MIN_ROWS = 2;
    private static final int SMALL_ROWS = 5;
    private static final int MAX_ROWS = 32;

    /** Height of everything except the item rows. */
    private static final int FIXED_HEIGHT = GRID_Y + 14 + 54 + 14 + 76 + 6;

    private static final int TANK_Y = 6;

    /** Bit in the stored sort mode that remembers if the GUI is expanded. */
    private static final int EXPANDED_FLAG = 0x100;

    private final DatabaseView view;

    private final TextFieldEnder tfFilter;
    private final IconButton btnSort;
    private final ToggleButton btnSync;
    private final IconButton btnExpand;
    private final GuiToolTip ttRefill;
    private int scrollMax;
    private boolean draggingThumb;
    private final ClearButton btnClear;
    private final GuiToolTip ttSetReceipe;

    private final Rectangle inventoryArea = new Rectangle();
    private final Rectangle btnRefill = new Rectangle();
    private final Rectangle tankArea = new Rectangle();

    private boolean expanded;
    private boolean relayout;
    private int rows = SMALL_ROWS;
    private int craftingTop = InventoryPanelContainer.DEFAULT_CRAFTING_TOP;
    private int inventoryTop = InventoryPanelContainer.DEFAULT_INVENTORY_TOP;

    private int scrollPos;
    private int ghostSlotTooltipStacksize;

    private int pendingRefill;
    private int pendingRefillTicks;

    private final String headerCrafting;
    private final String headerStorage;
    private final String headerInventory;
    private final String infoTextOffline;

    private CraftingHelper craftingHelper;

    private final Rectangle btnAddStoredRecipe = new Rectangle();

    public GuiInventoryPanel(TileInventoryPanel te, Container container) {
        super(te, container, "inventorypanel");
        redstoneButton.visible = false;
        configB.visible = false;

        for (int i = 0; i < TileInventoryPanel.MAX_STORED_CRAFTING_RECIPES; i++) {
            ghostSlots.add(new RecipeSlot(i, RECIPE_X + (i % 2) * 18, RECIPE_Y + (i / 2) * 18));
        }

        this.view = new DatabaseView();

        int sortMode = te.getGuiSortMode();
        int sortOrderIdx = (sortMode >> 1) & 0x7F;
        SortOrder[] orders = SortOrder.values();
        if (sortOrderIdx >= 0 && sortOrderIdx < orders.length) {
            view.setSortOrder(orders[sortOrderIdx], (sortMode & 1) != 0);
        }
        expanded = (sortMode & EXPANDED_FLAG) != 0;

        FontRenderer fr = Minecraft.getMinecraft().fontRenderer;

        btnSort = new IconButton(this, ID_SORT, LEFT_BUTTON_X, 6, getSortOrderIcon()) {

            @Override
            public boolean mousePressed(Minecraft mc, int x, int y) {
                return mousePressedButton(mc, x, y, 0);
            }

            @Override
            public boolean mousePressedButton(Minecraft mc, int x, int y, int button) {
                if (button <= 1 && super.checkMousePress(mc, x, y)) {
                    toggleSortOrder(button == 0);
                    return true;
                }
                return false;
            }
        };

        btnSync = new ToggleButton(this, ID_SYNC, LEFT_BUTTON_X2, 6, IconEIO.CROSS, IconEIO.TICK);
        btnSync.setToolTip(EnderIO.lang.localize("gui.inventorypanel.tooltip.sync"));
        btnSync.setSelectedToolTip(EnderIO.lang.localize("gui.enabled"));
        btnSync.setUnselectedToolTip(EnderIO.lang.localize("gui.disabled"));
        btnSync.setSelected(getTileEntity().getGuiSync());
        if (!Loader.isModLoaded("NotEnoughItems")) {
            btnSync.enabled = false;
        }

        btnExpand = new IconButton(this, ID_EXPAND, LEFT_BUTTON_X, 24, IconEIO.SINGLE_PLUS);
        updateExpandButton();

        tfFilter = new TextFieldEnder(fr, SEARCH_X + 2, 6, SEARCH_WIDTH - 3, 10);
        tfFilter.setEnableBackgroundDrawing(false);
        setText(tfFilter, te.getGuiFilterString());

        btnClear = new ClearButton(this, ID_CLEAR, CLEAR_X, craftingTop + CLEAR_DY);

        textFields.add(tfFilter);

        headerCrafting = EnderIO.lang.localize("gui.inventorypanel.header.crafting");
        headerStorage = EnderIO.lang.localizeExact("tile.blockInventoryPanel.name");
        headerInventory = EnderIO.lang.localizeExact("container.inventory");
        infoTextOffline = EnderIO.lang.localize("gui.inventorypanel.info.offline");

        ArrayList<String> list = new ArrayList<>();

        SpecialTooltipHandler.addTooltipFromResources(list, "enderio.gui.inventorypanel.tooltip.filterslot.line");
        addToolTip(
                new GuiToolTip(
                        new Rectangle(
                                InventoryPanelContainer.FILTER_SLOT_X,
                                InventoryPanelContainer.FILTER_SLOT_Y,
                                16,
                                16),
                        list) {

                    @Override
                    public boolean shouldDraw() {
                        return !getContainer().getSlotFilter().getHasStack() && super.shouldDraw();
                    }
                });

        list.clear();
        SpecialTooltipHandler.addTooltipFromResources(list, "enderio.gui.inventorypanel.tooltip.refill.line");
        ttRefill = new GuiToolTip(btnRefill, list);
        ttRefill.setVisible(false);
        addToolTip(ttRefill);

        list.clear();

        SpecialTooltipHandler.addTooltipFromResources(list, "enderio.gui.inventorypanel.tooltip.setrecipe.line");
        ttSetReceipe = new GuiToolTip(btnRefill, list) {

            @Override
            public boolean shouldDraw() {
                return super.shouldDraw() && getContainer().hasCraftingRecipe();
            }
        };
        addToolTip(ttSetReceipe);

        list.clear();
        SpecialTooltipHandler.addTooltipFromResources(list, "enderio.gui.inventorypanel.tooltip.clear.line");
        btnClear.setToolTip(list.toArray(new String[list.size()]));

        if (!Config.inventoryPanelFree) {
            addToolTip(new GuiToolTip(tankArea, "") {

                @Override
                protected void updateText() {
                    text.clear();
                    text.add(EnderIO.lang.localize("gui.inventorypanel.tooltip.fuelTank"));
                    text.add(Fluids.toCapactityString(getTileEntity().fuelTank));
                }
            });
        }

        list.clear();
        SpecialTooltipHandler.addTooltipFromResources(list, "enderio.gui.inventorypanel.tooltip.addrecipe.line");
        addToolTip(new GuiToolTip(btnAddStoredRecipe, list));
    }

    @Override
    public void onGuiClosed() {
        int sortMode = (view.getSortOrder().ordinal() << 1);
        if (view.isSortOrderInverted()) {
            sortMode |= 1;
        }
        if (expanded) {
            sortMode |= EXPANDED_FLAG;
        }
        getTileEntity().setGuiParameter(sortMode, tfFilter.getText(), btnSync.isSelected());
        super.onGuiClosed();
    }

    public void setCraftingHelper(CraftingHelper craftingHelper) {
        if (this.craftingHelper != null) {
            this.craftingHelper.remove();
        }
        this.craftingHelper = craftingHelper;
        pendingRefill = 0;
        ttRefill.setVisible(craftingHelper != null);
        ttSetReceipe.setVisible(craftingHelper == null);
        if (craftingHelper != null) {
            craftingHelper.install(this);
        }
    }

    /**
     * Fills the crafting grid once the server has emptied it.
     */
    public void scheduleRefill(int amount) {
        pendingRefill = amount;
        pendingRefillTicks = 0;
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (relayout) {
            relayout = false;
            initGui();
        }
        if (pendingRefill > 0) {
            pendingRefillTicks++;
            if (craftingHelper == null || pendingRefillTicks > 40) {
                pendingRefill = 0;
            } else if (pendingRefillTicks >= 2 && getContainer().isCraftingGridEmpty()) {
                int amount = pendingRefill;
                pendingRefill = 0;
                craftingHelper.refill(this, amount);
            }
        }
    }

    public void fillFromStoredRecipe(int index, boolean shift) {
        StoredCraftingRecipe recipe = getTileEntity().getStoredCraftingRecipe(index);
        if (recipe == null) {
            return;
        }
        CraftingHelper helper = CraftingHelper.createFromRecipe(recipe);
        setCraftingHelper(helper);
        if (helper.matchesGrid(getContainer().getCraftingGridSlots())) {
            helper.refill(this, shift ? 64 : 1);
        } else {
            getContainer().requestClearCraftingGrid();
            scheduleRefill(shift ? 64 : 1);
        }
    }

    private void computeLayout() {
        int maxRows = (height - FIXED_HEIGHT - 4) / 18;
        if (expanded) {
            rows = Math.min(MAX_ROWS, maxRows);
        } else {
            rows = Math.min(SMALL_ROWS, maxRows);
        }
        rows = Math.max(MIN_ROWS, rows);

        int gridBottom = GRID_Y + rows * 18;
        craftingTop = gridBottom + 14;
        inventoryTop = craftingTop + 54 + 14;
        ySize = FIXED_HEIGHT + rows * 18;

        // the whole grid including the gaps between the slots
        inventoryArea.setBounds(GRID_X - 1, GRID_Y - 1, GHOST_COLUMNS * 18, rows * 18);
        btnRefill.setBounds(PANEL_X + 150, craftingTop + 16, 20, 20);
        // the tank is as tall as the header and the item grid together
        tankArea.setBounds(SIDE_X + 4, TANK_Y, 16, gridBottom - 2 - TANK_Y);

        getContainer().setLayout(craftingTop, inventoryTop);

        // the item slots
        List<GhostSlot> slots = getGhostSlots();
        for (int i = slots.size() - 1; i >= 0; i--) {
            if (slots.get(i) instanceof InvSlot) {
                slots.remove(i);
            }
        }
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < GHOST_COLUMNS; x++) {
                slots.add(new InvSlot(GRID_X + x * 18, GRID_Y + y * 18));
            }
        }
    }

    @Override
    public void initGui() {
        computeLayout();
        super.initGui();
        updateSortButton();
        btnSort.onGuiInit();
        btnSync.onGuiInit();
        btnExpand.onGuiInit();
        btnClear.setPosition(CLEAR_X, craftingTop + CLEAR_DY);
        btnClear.onGuiInit();
        draggingThumb = false;
        setScrollPos(scrollPos);
        List<GhostSlot> slots = getGhostSlots();
        for (int i = slots.size() - 1; i >= 0; i--) {
            if (!(slots.get(i) instanceof InvSlot) && !(slots.get(i) instanceof RecipeSlot)) {
                slots.remove(i);
            }
        }
        getContainer().createGhostSlots(slots);
        updateGhostSlots();
        if (craftingHelper != null) {
            // the crafting grid may have moved
            craftingHelper.install(this);
        }
    }

    @Override
    public void actionPerformed(GuiButton b) {
        super.actionPerformed(b);
        if (b.id == ID_CLEAR) {
            getContainer().requestClearCraftingGrid();
            setCraftingHelper(null);
        } else if (b.id == ID_SYNC) {
            if (Loader.isModLoaded("NotEnoughItems")) {
                updateNEI(((ToggleButton) b).isSelected() ? tfFilter.getText() : "");
            }
        } else if (b.id == ID_EXPAND) {
            expanded = !expanded;
            updateExpandButton();
            // not right now, the button list is still in use by the mouse click handling
            relayout = true;
        }
    }

    private void updateExpandButton() {
        btnExpand.setIcon(expanded ? IconEIO.SINGLE_MINUS : IconEIO.SINGLE_PLUS);
        btnExpand.setToolTip(
                EnderIO.lang.localize(
                        expanded ? "gui.inventorypanel.tooltip.collapse" : "gui.inventorypanel.tooltip.expand"));
    }

    // --- background drawing ---

    private static final int COLOR_PANEL = 0xFFC6C6C6;
    private static final int COLOR_LIGHT = 0xFFFFFFFF;
    private static final int COLOR_SHADOW = 0xFF555555;
    private static final int COLOR_BORDER = 0xFF000000;
    private static final int COLOR_SLOT = 0xFF8B8B8B;
    private static final int COLOR_SLOT_DARK = 0xFF373737;

    private void drawPanel(int x, int y, int w, int h) {
        drawRect(x + 1, y, x + w - 1, y + 1, COLOR_BORDER);
        drawRect(x + 1, y + h - 1, x + w - 1, y + h, COLOR_BORDER);
        drawRect(x, y + 1, x + 1, y + h - 1, COLOR_BORDER);
        drawRect(x + w - 1, y + 1, x + w, y + h - 1, COLOR_BORDER);
        drawRect(x + 1, y + 1, x + w - 1, y + h - 1, COLOR_PANEL);
        drawRect(x + 1, y + 1, x + w - 2, y + 3, COLOR_LIGHT);
        drawRect(x + 1, y + 1, x + 3, y + h - 2, COLOR_LIGHT);
        drawRect(x + 3, y + h - 3, x + w - 1, y + h - 1, COLOR_SHADOW);
        drawRect(x + w - 3, y + 3, x + w - 1, y + h - 1, COLOR_SHADOW);
    }

    /** Draws a sunken frame, x/y is the position of the content (like an item in a slot). */
    private void drawSunken(int x, int y, int w, int h, int fill) {
        drawRect(x - 1, y - 1, x + w, y, COLOR_SLOT_DARK);
        drawRect(x - 1, y - 1, x, y + h, COLOR_SLOT_DARK);
        drawRect(x, y + h, x + w + 1, y + h + 1, COLOR_LIGHT);
        drawRect(x + w, y, x + w + 1, y + h + 1, COLOR_LIGHT);
        drawRect(x, y, x + w, y + h, fill);
    }

    private void drawSlot(int x, int y) {
        drawSunken(x, y, 16, 16, COLOR_SLOT);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float par1, int mouseX, int mouseY) {
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        int sx = guiLeft;
        int sy = guiTop;
        TileInventoryPanel te = getTileEntity();

        InventoryPanelContainer c = getContainer();
        int numStoredRecipes = te.getStoredCraftingRecipes();
        boolean showAddRecipe = numStoredRecipes < TileInventoryPanel.MAX_STORED_CRAFTING_RECIPES
                && c.hasNewCraftingRecipe();

        // left column with buttons, filter and stored recipes
        int recipeCells = numStoredRecipes + (showAddRecipe ? 1 : 0);
        int leftHeight = recipeCells > 0 ? RECIPE_Y + ((recipeCells + 1) / 2) * 18 + 3 : RECIPE_Y - 3;
        drawPanel(sx + LEFT_X, sy, LEFT_WIDTH, leftHeight);
        for (Slot slot : c.getInputSlots()) {
            drawSlot(sx + slot.xDisplayPosition, sy + slot.yDisplayPosition);
        }
        for (int i = 0; i < numStoredRecipes; i++) {
            drawSlot(sx + RECIPE_X + (i % 2) * 18, sy + RECIPE_Y + (i / 2) * 18);
        }

        // right column with the tank
        if (!Config.inventoryPanelFree) {
            drawPanel(sx + SIDE_X, sy, SIDE_WIDTH, tankArea.y + tankArea.height + 6);
        }
        // main panel
        drawPanel(sx + PANEL_X, sy, PANEL_WIDTH, ySize);

        // search field
        drawSunken(sx + SEARCH_X, sy + 4, SEARCH_WIDTH, 12, COLOR_SLOT);

        // scroll bar track
        drawSunken(sx + SCROLL_X, sy + GRID_Y, SCROLL_WIDTH, rows * 18 - 2, COLOR_SLOT);

        // item grid
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < GHOST_COLUMNS; x++) {
                drawSlot(sx + GRID_X + x * 18, sy + GRID_Y + y * 18);
            }
        }

        // crafting grid and result
        for (Slot slot : c.getCraftingGridSlots()) {
            drawSlot(sx + slot.xDisplayPosition, sy + slot.yDisplayPosition);
        }
        drawSunken(
                sx + InventoryPanelContainer.CRAFTING_RESULT_X - 4,
                sy + craftingTop + 18 - 4,
                24,
                24,
                COLOR_SLOT);

        // player inventory
        for (Slot slot : c.getPlayerInventorySlots()) {
            drawSlot(sx + slot.xDisplayPosition, sy + slot.yDisplayPosition);
        }
        for (Slot slot : c.getPlayerHotbarSlots()) {
            drawSlot(sx + slot.xDisplayPosition, sy + slot.yDisplayPosition);
        }

        // filter slot
        drawSlot(sx + InventoryPanelContainer.FILTER_SLOT_X, sy + InventoryPanelContainer.FILTER_SLOT_Y);

        // fuel tank
        SmartTank fuelTank = te.fuelTank;
        if (!Config.inventoryPanelFree) {
            drawSunken(sx + tankArea.x, sy + tankArea.y, tankArea.width, tankArea.height, COLOR_SLOT);
            if (fuelTank.getFluidAmount() > 0) {
                RenderUtil.renderGuiTank(
                        fuelTank.getFluid(),
                        fuelTank.getCapacity(),
                        fuelTank.getFluidAmount(),
                        sx + tankArea.x,
                        sy + tankArea.y,
                        zLevel,
                        tankArea.width,
                        tankArea.height);
            }
        }

        // crafting arrow
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager().bindTexture(CRAFTING_TABLE_TEXTURE);
        drawTexturedModalRect(sx + PANEL_X + 94, sy + craftingTop + 19, 90, 35, 22, 15);

        bindGuiTexture();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

        if (craftingHelper != null) {
            boolean hover = btnRefill.contains(mouseX - sx, mouseY - sy);
            int iconX = hover ? (isShiftKeyDown() ? 48 : 24) : 0;
            drawTexturedModalRect(sx + btnRefill.x - 2, sy + btnRefill.y - 2, iconX, 232, 24, 24);
        } else if (c.hasCraftingRecipe()) {
            boolean hover = btnRefill.contains(mouseX - sx, mouseY - sy);
            int iconX = hover ? 96 : 72;
            drawTexturedModalRect(sx + btnRefill.x - 2, sy + btnRefill.y - 2, iconX, 232, 24, 24);
        }

        if (showAddRecipe) {
            btnAddStoredRecipe.setBounds(
                    RECIPE_X + (numStoredRecipes % 2) * 18 + 2,
                    RECIPE_Y + (numStoredRecipes / 2) * 18 + 1,
                    12,
                    14);
            boolean hover = btnAddStoredRecipe.contains(mouseX - sx, mouseY - sy);
            drawTexturedModalRect(
                    sx + btnAddStoredRecipe.x - 2,
                    sy + btnAddStoredRecipe.y,
                    182,
                    hover ? 241 : 225,
                    15,
                    14);
        } else {
            btnAddStoredRecipe.width = 0;
            btnAddStoredRecipe.height = 0;
        }

        int headerColor = 0x404040;
        FontRenderer fr = getFontRenderer();
        fr.drawString(fr.trimStringToWidth(headerStorage, SEARCH_X - GRID_X - 3), sx + GRID_X, sy + 6, headerColor);
        fr.drawString(headerCrafting, sx + GRID_X, sy + craftingTop - 11, headerColor);
        fr.drawString(headerInventory, sx + GRID_X, sy + inventoryTop - 11, headerColor);

        super.drawGuiContainerBackgroundLayer(par1, mouseX, mouseY);

        view.setDatabase(getDatabase());
        view.setItemFilter(te.getItemFilter());
        view.updateFilter(tfFilter.getText());

        boolean update = view.sortItems();
        int oldScrollPos = scrollPos;
        scrollMax = Math.max(0, (view.getNumEntries() + GHOST_COLUMNS - 1) / GHOST_COLUMNS - rows);
        setScrollPos(scrollPos);
        if (update || scrollPos != oldScrollPos) {
            updateGhostSlots();
        }

        // scroll bar thumb
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager().bindTexture(CREATIVE_TABS_TEXTURE);
        drawTexturedModalRect(
                sx + SCROLL_X,
                sy + getThumbY(),
                scrollMax > 0 ? 232 : 244,
                0,
                SCROLL_WIDTH,
                SCROLL_THUMB_HEIGHT);

        if (te.isActive()) {
            tfFilter.setEnabled(true);
        } else {
            tfFilter.setEnabled(false);
            setText(tfFilter, "");
            fr.drawString(infoTextOffline, tfFilter.xPosition, tfFilter.yPosition, 0x404040);
        }
    }

    @Override
    protected void onTextFieldChanged(TextFieldEnder tf, String old) {
        if (tf == tfFilter && btnSync.isSelected() && tfFilter.isFocused() && Loader.isModLoaded("NotEnoughItems")) {
            updateNEI(tfFilter.getText());
        }
    }

    private void updateNEI(String text) {
        LayoutManager.searchField.setText(text);
    }

    /**
     * Formats an item count like AE2 does: small numbers are shown as they are, big numbers get a unit (K, M, G, T)
     * so they never need more than 4 characters.
     */
    public static String formatCount(long count) {
        if (count < 10000) {
            return Long.toString(count);
        }
        final String[] units = { "K", "M", "G", "T", "P" };
        int unit = -1;
        double value = count;
        while (value >= 1000 && unit < units.length - 1) {
            value /= 1000;
            unit++;
        }
        if (value < 10) {
            // e.g. 1.5M, always round down so the shown number is never more than what is there
            long tenths = (long) Math.floor(value * 10);
            if (tenths % 10 == 0) {
                return (tenths / 10) + units[unit];
            }
            return (tenths / 10) + "." + (tenths % 10) + units[unit];
        }
        return ((long) Math.floor(value)) + units[unit];
    }

    @Override
    protected void drawFakeItemStack(int x, int y, ItemStack stack) {
        FontRenderer font = stack.getItem().getFontRenderer(stack);
        if (font == null) {
            font = fontRendererObj;
        }
        itemRender.renderItemAndEffectIntoGUI(font, mc.renderEngine, stack, x, y);
        itemRender.renderItemOverlayIntoGUI(font, mc.renderEngine, stack, x, y, "");
        if (stack.stackSize > 1) {
            String str = formatCount(stack.stackSize);
            float scale = font.getUnicodeFlag() ? 0.85f : 0.5f;
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glPushMatrix();
            GL11.glTranslatef(x, y, 0);
            GL11.glScalef(scale, scale, 1);
            int size = (int) (16 / scale);
            font.drawStringWithShadow(str, size - font.getStringWidth(str) - 1, size - 8, 0xFFFFFF);
            GL11.glPopMatrix();
            GL11.glEnable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
        }
    }

    @Override
    protected void drawGhostSlotTooltip(GhostSlot slot, int mouseX, int mouseY) {
        ItemStack stack = slot.getStack();
        if (stack != null) {
            ghostSlotTooltipStacksize = stack.stackSize;
            try {
                renderToolTip(stack, mouseX, mouseY);
            } finally {
                ghostSlotTooltipStacksize = 0;
            }
        }
    }

    @Override
    public void drawHoveringText(List list, int mouseX, int mouseY, FontRenderer font) {
        if (ghostSlotTooltipStacksize >= 1000) {
            list.add(
                    EnumChatFormatting.WHITE + EnderIO.lang.localize(
                            "gui.inventorypanel.tooltip.itemsstored",
                            Integer.toString(ghostSlotTooltipStacksize)));
        }
        super.drawHoveringText(list, mouseX, mouseY, font);
    }

    public InventoryPanelContainer getContainer() {
        return (InventoryPanelContainer) inventorySlots;
    }

    public InventoryDatabaseClient getDatabase() {
        return getTileEntity().getDatabaseClient();
    }

    private IconEIO getSortOrderIcon() {
        SortOrder order = view.getSortOrder();
        boolean invert = view.isSortOrderInverted();
        switch (order) {
            case NAME:
                return invert ? IconEIO.SORT_NAME_UP : IconEIO.SORT_NAME_DOWN;
            case COUNT:
                return invert ? IconEIO.SORT_SIZE_UP : IconEIO.SORT_SIZE_DOWN;
            case MOD:
                return invert ? IconEIO.SORT_MOD_UP : IconEIO.SORT_MOD_DOWN;
            default:
                return null;
        }
    }

    void toggleSortOrder(boolean next) {
        SortOrder order = view.getSortOrder();
        SortOrder[] values = SortOrder.values();
        int idx = order.ordinal();
        if (next && view.isSortOrderInverted()) {
            order = values[(idx + 1) % values.length];
        } else if (!next && !view.isSortOrderInverted()) {
            if (idx == 0) {
                idx = values.length;
            }
            order = values[idx - 1];
        }
        view.setSortOrder(order, !view.isSortOrderInverted());
        updateSortButton();
    }

    private void updateSortButton() {
        SortOrder order = view.getSortOrder();
        ArrayList<String> list = new ArrayList<>();
        SpecialTooltipHandler.addTooltipFromResources(
                list,
                "enderio.gui.inventorypanel.tooltip.sort." + order.name().toLowerCase(Locale.US)
                        + (view.isSortOrderInverted() ? "_up" : "_down")
                        + ".line");
        btnSort.setIcon(getSortOrderIcon());
        btnSort.setToolTip(list.toArray(new String[list.size()]));
    }

    private void updateGhostSlots() {
        int index = scrollPos * GHOST_COLUMNS;
        int count = view.getNumEntries();
        for (GhostSlot ghostSlot : getGhostSlots()) {
            if (ghostSlot instanceof InvSlot) {
                InvSlot slot = (InvSlot) ghostSlot;
                if (index < count) {
                    slot.entry = view.getItemEntry(index);
                    slot.stack = slot.entry.makeItemStack();
                } else {
                    slot.entry = null;
                    slot.stack = null;
                }
                index++;
            }
        }
    }

    @Override
    public int getXSize() {
        return SIDE_X + SIDE_WIDTH;
    }

    @Override
    public int getYSize() {
        return FIXED_HEIGHT + SMALL_ROWS * 18;
    }

    // --- scroll bar ---

    private int getThumbY() {
        int range = rows * 18 - 2 - SCROLL_THUMB_HEIGHT;
        if (scrollMax <= 0) {
            return GRID_Y;
        }
        return GRID_Y + range * scrollPos / scrollMax;
    }

    private boolean isOverScrollTrack(int x, int y) {
        return x >= SCROLL_X && x < SCROLL_X + SCROLL_WIDTH && y >= GRID_Y && y < GRID_Y + rows * 18 - 2;
    }

    private void setScrollPos(int pos) {
        int newPos = Math.max(0, Math.min(scrollMax, pos));
        if (newPos != scrollPos) {
            scrollPos = newPos;
            updateGhostSlots();
        }
    }

    private void scrollBy(int amount) {
        setScrollPos(scrollPos + amount);
    }

    private void scrollToMouse(int y) {
        int range = rows * 18 - 2 - SCROLL_THUMB_HEIGHT;
        if (range <= 0 || scrollMax <= 0) {
            return;
        }
        int pos = y - GRID_Y - SCROLL_THUMB_HEIGHT / 2;
        setScrollPos((pos * scrollMax + range / 2) / range);
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long time) {
        if (draggingThumb) {
            scrollToMouse(y - guiTop);
            return;
        }
        super.mouseClickMove(x, y, button, time);
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int button) {
        if (button >= 0) {
            draggingThumb = false;
        }
        super.mouseMovedOrUp(x, y, button);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        if (button == 0 && isOverScrollTrack(x - guiLeft, y - guiTop)) {
            draggingThumb = true;
            scrollToMouse(y - guiTop);
            return;
        }
        super.mouseClicked(x, y, button);

        x -= guiLeft;
        y -= guiTop;

        if (btnRefill.contains(x, y)) {
            if (craftingHelper != null) {
                playClickSound();
                craftingHelper.refill(this, isShiftKeyDown() ? 64 : 1);
            } else if (getContainer().hasCraftingRecipe()) {
                playClickSound();
                setCraftingHelper(CraftingHelper.createFromSlots(getContainer().getCraftingGridSlots()));
            }
        }

        if (btnAddStoredRecipe.contains(x, y)) {
            TileInventoryPanel te = getTileEntity();
            if (te.getStoredCraftingRecipes() < TileInventoryPanel.MAX_STORED_CRAFTING_RECIPES
                    && getContainer().hasNewCraftingRecipe()) {
                StoredCraftingRecipe recipe = new StoredCraftingRecipe();
                if (recipe.loadFromCraftingGrid(getContainer().getCraftingGridSlots())) {
                    playClickSound();
                    te.addStoredCraftingRecipe(recipe);
                }
            }
        }
    }

    private void playClickSound() {
        mc.getSoundHandler()
                .playSound(PositionedSoundRecord.func_147674_a(new ResourceLocation("gui.button.press"), 1.0F));
    }

    @Override
    protected void mouseWheel(int x, int y, int delta) {
        super.mouseWheel(x, y, delta);

        if (draggingScrollbar == null) {
            x -= guiLeft;
            y -= guiTop;

            boolean shift = isShiftKeyDown();

            if (!shift && isOverScrollTrack(x, y)) {
                scrollBy(-Integer.signum(delta));
            } else if (inventoryArea.contains(x, y)) {
                if (!shift) {
                    scrollBy(-Integer.signum(delta));
                } else if (hoverGhostSlot instanceof InvSlot) {
                    InvSlot invSlot = (InvSlot) hoverGhostSlot;
                    InventoryDatabaseClient db = getDatabase();
                    if (invSlot.stack != null && invSlot.entry != null && db != null) {
                        ItemStack itemStack = mc.thePlayer.inventory.getItemStack();
                        if (itemStack == null || ItemUtil.areStackMergable(itemStack, invSlot.stack)) {
                            PacketHandler.INSTANCE
                                    .sendToServer(new PacketFetchItem(db.getGeneration(), invSlot.entry, -1, 1));
                        }
                    }
                }
            }
        }
    }

    @Override
    protected void ghostSlotClicked(GhostSlot slot, int x, int y, int button) {
        if (slot instanceof InvSlot) {
            InvSlot invSlot = (InvSlot) slot;
            InventoryDatabaseClient db = getDatabase();
            if (invSlot.entry != null && invSlot.stack != null && db != null) {
                int targetSlot;
                int count = Math.min(invSlot.stack.stackSize, invSlot.stack.getMaxStackSize());

                if (button == 0) {
                    if (isShiftKeyDown()) {
                        InventoryPlayer playerInv = mc.thePlayer.inventory;
                        targetSlot = playerInv.getFirstEmptyStack();
                        if (targetSlot >= 0) {
                            targetSlot = getContainer().getSlotIndex(playerInv, targetSlot);
                        }
                        if (targetSlot < 0) {
                            return;
                        }
                    } else {
                        targetSlot = -1;
                    }
                } else if (button == 1) {
                    targetSlot = -1;
                    if (isShiftKeyDown() || isCtrlKeyDown()) {
                        // like AE: shift + right click takes a single item
                        count = 1;
                    } else {
                        count = (count + 1) / 2;
                    }
                } else {
                    return;
                }

                PacketHandler.INSTANCE
                        .sendToServer(new PacketFetchItem(db.getGeneration(), invSlot.entry, targetSlot, count));
            }
        } else if (slot instanceof RecipeSlot) {
            RecipeSlot recipeSlot = (RecipeSlot) slot;
            if (recipeSlot.isVisible()) {
                if (button == 0) {
                    fillFromStoredRecipe(recipeSlot.index, isShiftKeyDown());
                } else if (button == 1) {
                    getTileEntity().removeStoredCraftingRecipe(recipeSlot.index);
                }
            }
        }
    }

    // --- Mouse Tweaks ---
    // Without this Mouse Tweaks does not know that the crafting result is an output slot, so dragging or scrolling
    // over it would treat it like a normal slot.

    @Override
    public int getAPIVersion() {
        return 1;
    }

    @Override
    public String getModName() {
        return "EnderIO";
    }

    @Override
    public boolean isMouseTweaksDisabled() {
        return false;
    }

    @Override
    public boolean isWheelTweakDisabled() {
        return false;
    }

    @Override
    public boolean isCraftingOutputSlot(Object modContainer, Object slot) {
        return slot != null && slot == getContainer().getCraftingResultSlot();
    }

    @Override
    public Object getModContainer() {
        return inventorySlots;
    }

    @Override
    public int getModSlotCount(Object modContainer) {
        return inventorySlots.inventorySlots.size();
    }

    @Override
    public Object getModSlot(Object modContainer, int slotNumber) {
        return inventorySlots.getSlot(slotNumber);
    }

    @Override
    public Object getModSelectedSlot(Object modContainer, int slotCount) {
        int mouseX = Mouse.getX() * width / mc.displayWidth - guiLeft;
        int mouseY = height - Mouse.getY() * height / mc.displayHeight - 1 - guiTop;
        for (int i = 0; i < slotCount && i < inventorySlots.inventorySlots.size(); i++) {
            Slot slot = inventorySlots.getSlot(i);
            if (mouseX >= slot.xDisplayPosition - 1 && mouseX < slot.xDisplayPosition + 17
                    && mouseY >= slot.yDisplayPosition - 1
                    && mouseY < slot.yDisplayPosition + 17) {
                return slot;
            }
        }
        return null;
    }

    @Override
    public void clickModSlot(Object modContainer, Object slot, int mouseButton, boolean shiftPressed) {
        mc.playerController.windowClick(
                inventorySlots.windowId,
                ((Slot) slot).slotNumber,
                mouseButton,
                shiftPressed ? 1 : 0,
                mc.thePlayer);
    }

    @Override
    @Optional.Method(modid = "MouseTweaks")
    public void disableRMBDragIfRequired(Object modContainer, Object firstSlot, boolean shouldClick) {
        yalter.mousetweaks.DeobfuscationLayer.disableVanillaRMBDrag(this);
        if (shouldClick && firstSlot != null) {
            clickModSlot(modContainer, firstSlot, 1, false);
        }
    }

    static class ClearButton extends MultiIconButton {

        ClearButton(GuiInventoryPanel gui, int id, int x, int y) {
            super(gui, id, x, y, EnderWidget.X_BUT, EnderWidget.X_BUT_PRESSED, EnderWidget.X_BUT_HOVER);
        }
    }

    static class InvSlot extends GhostSlot {

        ItemEntry entry;
        ItemStack stack;

        InvSlot(int x, int y) {
            this.x = x;
            this.y = y;
            this.grayOut = false;
            this.stackSizeLimit = Integer.MAX_VALUE;
        }

        @Override
        public ItemStack getStack() {
            return stack;
        }
    }

    class RecipeSlot extends GhostSlot {

        final int index;

        RecipeSlot(int index, int x, int y) {
            this.index = index;
            this.x = x;
            this.y = y;
        }

        @Override
        public ItemStack getStack() {
            TileInventoryPanel te = getTileEntity();
            StoredCraftingRecipe recipe = te.getStoredCraftingRecipe(index);
            return recipe != null ? recipe.getResult(te) : null;
        }

        @Override
        public boolean isVisible() {
            return index < getTileEntity().getStoredCraftingRecipes();
        }
    }
}
