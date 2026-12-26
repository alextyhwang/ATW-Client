package net.optifine.render;

import net.optifine.util.LinkedList;

/** Only names to compile against; OptiFine brings the class. */
public class VboRegion {
    public int glBufferId, positionTop, sizeUsed, capacity, vertexBytes;
    public java.nio.IntBuffer bufferIndexVertex, bufferCountVertex;
    public LinkedList<VboRange> rangeList;
    public VboRange compactRangeLast;
    public native void bindBuffer();
    public native void bufferData(java.nio.ByteBuffer data, VboRange range);
    public native void compactRanges(int most);
    public native void checkVboSize(int least);
    public native void deleteGlBuffers();
}
