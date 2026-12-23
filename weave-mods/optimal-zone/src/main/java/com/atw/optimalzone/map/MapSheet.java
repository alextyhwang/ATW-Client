package com.atw.optimalzone.map;

/** A picture of the map on the graphics card, with a copy of its ARGB values here. */
public interface MapSheet {
    int[] data();

    /** Sends part of the copy to the graphics card. */
    void upload(int x, int y, int width, int height);

    interface Maker {
        MapSheet make(String name, int width, int height);
    }
}
