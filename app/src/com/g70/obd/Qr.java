package com.g70.obd;

/** A small QR code maker: bytes, error correction M, up to 62 characters. That is enough for a web address on the local network. */
final class Qr {
    private static final int[] DATA = {16, 28, 44, 32}, CHECK = {10, 16, 26, 18}, BLOCKS = {1, 1, 1, 2};

    /** Rows of modules, true is dark. mask -1 picks the best one. */
    static boolean[][] make(byte[] text, int mask) {
        int v = 1;
        while (v <= 4 && text.length + 2 > DATA[v - 1] * BLOCKS[v - 1]) v++;
        if (v > 4) throw new IllegalArgumentException("too long for this QR code");
        int size = DATA[v - 1], check = CHECK[v - 1], blocks = BLOCKS[v - 1], total = size * blocks;
        int[] d = new int[total];
        // 4 bits mode, 8 bits length, the text, then 4 zero bits: everything is shifted by half a byte.
        d[0] = 0x40 | text.length >> 4;
        d[1] = text.length << 4 & 0xff;
        for (int i = 0; i < text.length; i++) { int x = text[i] & 0xff; d[1 + i] |= x >> 4; d[2 + i] = x << 4 & 0xff; }
        for (int i = text.length + 2, k = 0; i < total; i++, k++) d[i] = k % 2 == 0 ? 0xEC : 0x11;
        int[] out = new int[total + check * blocks];
        for (int k = 0; k < blocks; k++) {
            int[] c = check(d, k * size, size, check);
            for (int i = 0; i < size; i++) out[i * blocks + k] = d[k * size + i];
            for (int i = 0; i < check; i++) out[total + i * blocks + k] = c[i];
        }
        if (mask >= 0) return draw(v, out, mask);
        boolean[][] best = null;
        int low = Integer.MAX_VALUE;
        for (int m = 0; m < 8; m++) { boolean[][] q = draw(v, out, m); int p = penalty(q); if (p < low) { low = p; best = q; } }
        return best;
    }

    private static int times(int a, int b) { int r = 0; for (; b > 0; b >>= 1) { if ((b & 1) != 0) r ^= a; a <<= 1; if (a > 255) a ^= 0x11D; } return r; }

    /** Reed-Solomon check bytes. */
    private static int[] check(int[] d, int from, int n, int count) {
        int[] g = new int[count];               // generator, without its leading 1
        g[count - 1] = 1;
        for (int i = 0, root = 1; i < count; i++, root = times(root, 2))
            for (int j = 0; j < count; j++) g[j] = times(g[j], root) ^ (j + 1 < count ? g[j + 1] : 0);
        int[] r = new int[count];
        for (int i = 0; i < n; i++) {
            int f = d[from + i] ^ r[0];
            System.arraycopy(r, 1, r, 0, count - 1);
            r[count - 1] = 0;
            for (int j = 0; j < count; j++) r[j] ^= times(g[j], f);
        }
        return r;
    }

    private static boolean[][] draw(int v, int[] bytes, int mask) {
        int n = 17 + 4 * v;
        boolean[][] q = new boolean[n][n], used = new boolean[n][n];
        for (int[] c : new int[][] {{3, 3}, {3, n - 4}, {n - 4, 3}}) for (int y = -4; y <= 4; y++) for (int x = -4; x <= 4; x++) {
            int a = c[0] + y, b = c[1] + x, r = Math.max(Math.abs(x), Math.abs(y));
            if (a >= 0 && b >= 0 && a < n && b < n) { q[a][b] = r != 2 && r != 4; used[a][b] = true; }
        }
        for (int i = 8; i < n - 8; i++) { q[6][i] = q[i][6] = i % 2 == 0; used[6][i] = used[i][6] = true; }
        if (v > 1) for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) { q[n - 7 + y][n - 7 + x] = Math.max(Math.abs(x), Math.abs(y)) != 1; used[n - 7 + y][n - 7 + x] = true; }
        // Format: error correction M is 00, then the mask, then 10 check bits.
        int f = mask, r = f;
        for (int i = 0; i < 10; i++) r = r << 1 ^ (r >> 9) * 0x537;
        f = (f << 10 | r) ^ 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean on = (f >> i & 1) != 0;
            int y = i < 6 ? i : i < 8 ? i + 1 : 8, x = i < 8 ? 8 : i == 8 ? 7 : 14 - i;
            if (i == 8) y = 8;
            q[y][x] = on; used[y][x] = true;
            if (i < 8) { q[8][n - 1 - i] = on; used[8][n - 1 - i] = true; } else { q[n - 15 + i][8] = on; used[n - 15 + i][8] = true; }
        }
        q[n - 8][8] = true; used[n - 8][8] = true;
        int bit = 0;
        for (int right = n - 1; right > 0; right -= 2) {
            if (right == 6) right = 5;
            for (int k = 0; k < n; k++) for (int j = 0; j < 2; j++) {
                int x = right - j, y = (right + 1 & 2) == 0 ? n - 1 - k : k;
                if (used[y][x]) continue;
                boolean on = bit < bytes.length * 8 && (bytes[bit >> 3] >> 7 - (bit & 7) & 1) != 0;
                bit++;
                q[y][x] = on ^ flip(mask, y, x);
            }
        }
        return q;
    }

    private static boolean flip(int m, int y, int x) {
        switch (m) {
            case 0: return (x + y) % 2 == 0;
            case 1: return y % 2 == 0;
            case 2: return x % 3 == 0;
            case 3: return (x + y) % 3 == 0;
            case 4: return (x / 3 + y / 2) % 2 == 0;
            case 5: return x * y % 2 + x * y % 3 == 0;
            case 6: return (x * y % 2 + x * y % 3) % 2 == 0;
            default: return ((x + y) % 2 + x * y % 3) % 2 == 0;
        }
    }

    /** Long runs, 2x2 blocks and an uneven amount of dark make a code harder to scan. */
    private static int penalty(boolean[][] q) {
        int n = q.length, p = 0, dark = 0;
        for (int i = 0; i < n; i++) for (int way = 0; way < 2; way++) for (int j = 1, run = 1; j <= n; j++) {
            boolean same = j < n && (way == 0 ? q[i][j] == q[i][j - 1] : q[j][i] == q[j - 1][i]);
            if (same) run++; else { if (run >= 5) p += run - 2; run = 1; }
        }
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            if (q[y][x]) dark++;
            if (y > 0 && x > 0 && q[y][x] == q[y - 1][x] && q[y][x] == q[y][x - 1] && q[y][x] == q[y - 1][x - 1]) p += 3;
        }
        return p + Math.abs(dark * 20 - n * n * 10) / (n * n) * 10;
    }
}
