package com.atw.optimalzone.map;

/** Capital letters and digits of five by five map pixels, drawn as plain shapes: no font to load, and the same in every Minecraft. */
final class MapLetters {
    static final int SIZE = 5;
    private static final String[] ROWS = {
        "A.###.#...#######...##...#", "B####.#...#####.#...#####.", "C.#####....#....#.....####", "D####.#...##...##...#####.", "E######....####.#....#####", "F######....####.#....#....",
        "G.#####....#..###...#.####", "H#...##...#######...##...#", "I.###...#....#....#...###.", "J..###...#....#.#..#..##..", "K#..#.#.#..##...#.#..#..#.", "L#....#....#....#....#####",
        "M#...###.###.#.##...##...#", "N#...###..##.#.##..###...#", "O.###.#...##...##...#.###.", "P####.#...#####.#....#....", "Q.###.#...##...##..#..##.#", "R####.#...#####.#..#.#...#",
        "S.#####.....###.....#####.", "T#####..#....#....#....#..", "U#...##...##...##...#.###.", "V#...##...#.#.#..#.#...#..", "W#...##...##.#.###.###...#", "X#...#.#.#...#...#.#.#...#",
        "Y#...#.#.#...#....#....#..", "Z#####...#...#...#...#####", "0.###.#..###.#.###..#.###.", "1..#...##....#....#...###.", "2####.....#.###.#....#####", "3####.....#.###.....#####.",
        "4#..#.#..#.#####...#....#.", "5######....####.....#####.", "6.###.#....####.#...#.###.", "7#####...#...#...#....#...", "8.###.#...#.###.#...#.###.", "9.###.#...#.####....#.###."};
    /** One bit for each pixel, by the letter's number. 0 where there is none. */
    private static final int[] SHAPES = new int[128];

    static {
        for (String row : ROWS) {
            int shape = 0;
            for (int i = 0; i < SIZE * SIZE; i++) if (row.charAt(1 + i) == '#') shape |= 1 << i;
            SHAPES[row.charAt(0)] = shape;
        }
    }

    private MapLetters() {}

    static boolean has(char letter) { return letter < SHAPES.length && SHAPES[letter] != 0; }

    /** With its middle at (x, y). One shape for each run of pixels. */
    static void draw(MapPen pen, char letter, float x, float y, int argb) {
        if (!has(letter)) return;
        int shape = SHAPES[letter];
        float left = x - SIZE / 2F, top = y - SIZE / 2F;
        for (int row = 0; row < SIZE; row++) {
            for (int from = 0; from < SIZE; from++) {
                if ((shape >> row * SIZE + from & 1) == 0) continue;
                int to = from + 1;
                while (to < SIZE && (shape >> row * SIZE + to & 1) != 0) to++;
                pen.rect(left + from, top + row, left + to, top + row + 1, argb);
                from = to;
            }
        }
    }
}
