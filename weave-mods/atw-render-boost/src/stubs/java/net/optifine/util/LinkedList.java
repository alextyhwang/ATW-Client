package net.optifine.util;

/** Only names to compile against; OptiFine brings the class. */
public class LinkedList<T> {
    public native Node<T> getFirst();
    public native boolean isEmpty();
    public native void addLast(Node<T> node);
    public native Node<T> remove(Node<T> node);

    public static class Node<T> {
        public native T getItem();
    }
}
