package net.optifine.render;

/** Only names to compile against; OptiFine brings the class. */
public class VboRegion {
    public int glBufferId, positionTop, sizeUsed;
    public native void bindBuffer();
    public native void compactRanges(int most);
}
