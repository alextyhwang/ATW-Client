package com.atw.feel;

import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.S2FPacketSetSlot;

/**
 * The number of blocks in the hand while placing fast. The server answers every block with its own count, which is one ping old and makes the number jump
 * back up. An answer to an earlier block says nothing new, so the count stays; any other answer is taken as it is.
 */
public final class Count {
    private static final class Placed {
        final long at; final int slot, item; int left;
        Placed(long at, int slot, int item, int left) { this.at = at; this.slot = slot; this.item = item; this.left = left; }
    }
    private static final ArrayDeque<Placed> open = new ArrayDeque<>();
    private static ItemStack held;
    private static int heldCount;
    /** For the tests. */
    public static int kept, taken;

    private Count() {}

    static void clear() { open.clear(); }

    static void tick(long now) {
        double wait = (Math.max(Ping.ms(), 0) + 250) * 1e6;
        while (!open.isEmpty() && now - open.peek().at > wait) open.poll();
    }

    public static void placing() {
        held = Minecraft.getMinecraft().thePlayer.inventory.getCurrentItem();
        heldCount = held == null ? 0 : held.stackSize;
    }

    public static void placed() {
        ItemStack stack = held;
        held = null;
        if (stack == null || !Feel.on("count") || !(stack.getItem() instanceof ItemBlock) || stack.stackSize != heldCount - 1) return;
        open.add(new Placed(System.nanoTime(), Minecraft.getMinecraft().thePlayer.inventory.currentItem, net.minecraft.item.Item.getIdFromItem(stack.getItem()), stack.stackSize));
    }

    /** True if the server's count is only the answer to an earlier block and has nothing new to say. */
    public static boolean old(S2FPacketSetSlot packet) {
        if (open.isEmpty() || !Feel.on("count")) return false;
        try {
            int slot = packet.func_149173_d() - 36;
            if (packet.func_149175_c() != 0 || slot != open.peek().slot) return false;
            Placed first = open.poll();
            Ping.answer((System.nanoTime() - first.at) / 1e6);
            ItemStack stack = packet.func_149174_e();
            InventoryPlayer mine = Minecraft.getMinecraft().thePlayer.inventory;
            ItemStack now = mine.mainInventory[slot];
            boolean same = stack != null && net.minecraft.item.Item.getIdFromItem(stack.getItem()) == first.item
                    && (now == null ? open.stream().anyMatch(one -> one.left == 0) : now.getItem() == stack.getItem() && now.getMetadata() == stack.getMetadata());
            if (!same) { open.clear(); taken++; return false; }
            int refused = stack.stackSize - first.left;
            if (refused == 0 && !open.isEmpty()) { kept++; return true; }
            if (refused == 1 && !open.isEmpty()) {
                // This block was refused, the later ones are still on their way: one more than we thought.
                for (Placed one : open) one.left++;
                stack.stackSize = open.peekLast().left;
            } else if (refused != 0) open.clear();
            taken++;
            return false;
        } catch (Throwable error) { Feel.failed("count", error); return false; }
    }
}
