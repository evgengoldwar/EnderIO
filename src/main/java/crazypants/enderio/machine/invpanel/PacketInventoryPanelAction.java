package crazypants.enderio.machine.invpanel;

import net.minecraft.entity.player.EntityPlayerMP;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

public class PacketInventoryPanelAction implements IMessage, IMessageHandler<PacketInventoryPanelAction, IMessage> {

    private int action;

    public PacketInventoryPanelAction() {}

    public PacketInventoryPanelAction(int action) {
        this.action = action;
    }

    @Override
    public void fromBytes(ByteBuf bb) {
        action = bb.readByte();
    }

    @Override
    public void toBytes(ByteBuf bb) {
        bb.writeByte(action);
    }

    @Override
    public IMessage onMessage(PacketInventoryPanelAction message, MessageContext ctx) {
        EntityPlayerMP player = ctx.getServerHandler().playerEntity;
        if (player.openContainer instanceof InventoryPanelContainer) {
            InventoryPanelContainer ipc = (InventoryPanelContainer) player.openContainer;
            switch (message.action) {
                case InventoryPanelContainer.ACTION_INSERT_HELD:
                    ipc.executeInsertHeld(player, false);
                    break;
                case InventoryPanelContainer.ACTION_INSERT_HELD_ONE:
                    ipc.executeInsertHeld(player, true);
                    break;
                case InventoryPanelContainer.ACTION_CLEAR_GRID:
                    ipc.executeClearCraftingGrid();
                    break;
                default:
                    break;
            }
        }
        return null;
    }
}
