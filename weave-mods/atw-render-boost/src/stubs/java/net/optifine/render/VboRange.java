package net.optifine.render;

import net.optifine.util.LinkedList;

/** Only names to compile against; OptiFine brings the class. */
public class VboRange {
    public int position, size;
    public native int getPosition();
    public native int getSize();
    public native int getPositionNext();
    public native LinkedList.Node<VboRange> getNode();
    public native VboRange getNext();
}
