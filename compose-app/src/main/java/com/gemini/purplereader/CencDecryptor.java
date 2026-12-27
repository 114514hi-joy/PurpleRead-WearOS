package com.gemini.purplereader;

import android.util.Base64;
import java.io.*;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/**
 * Pure-Java decoder for Fanqie official audio:
 * 1) Decodes `encryption_key` (spade_a) into the 16-byte AES-128 content key.
 * 2) Decrypts CENC (AES-128-CTR) `enca`/`encv` MP4 files in place, keeping box
 *    sizes identical (replacing sinf/senc/saio/saiz/sgpd/sbgp/pssh with `free`)
 *    so all stco/co64 chunk offsets remain valid.
 */
public final class CencDecryptor {

    static byte[] decodeSpadeA(String b64) {
        if (b64 == null || b64.trim().isEmpty()) return null;
        try {
            byte[] raw = Base64.decode(b64.trim(), Base64.DEFAULT);
            if (raw.length < 36) return null;
            int padLen = ((raw[0] & 0xFF) ^ (raw[1] & 0xFF) ^ (raw[2] & 0xFF)) - 48;
            if (padLen < 0 || raw.length - 1 - padLen < 33) return null;
            int innerLen = raw.length - 1 - padLen;
            int[] buf = new int[innerLen + 2];
            buf[0] = 0xFA;
            buf[1] = 0x55;
            for (int i = 0; i < innerLen; i++) {
                if (i + 2 < buf.length) buf[i + 2] = raw[1 + i] & 0xFF;
            }
            byte[] out = new byte[innerLen];
            for (int i = 0; i < innerLen; i++) {
                int x = ((raw[1 + i] & 0xFF) ^ buf[i]) - Integer.bitCount(i) - 21;
                while (x < 0) x += 255;
                out[i] = (byte) (x % 255);
            }
            int skip = Character.digit((char) (out[0] & 0xFF), 36);
            if (skip < 0) skip = 1;
            int start = Math.min(skip, Math.max(0, innerLen - 32));
            String hex = new String(out, start, 32, "US-ASCII").toLowerCase(Locale.US);
            if (!hex.matches("[0-9a-f]{32}")) {
                // Fallback: try offset 1
                if (innerLen >= 33) {
                    hex = new String(out, 1, 32, "US-ASCII").toLowerCase(Locale.US);
                }
                if (!hex.matches("[0-9a-f]{32}")) return null;
            }
            byte[] key = new byte[16];
            for (int i = 0; i < 16; i++) {
                key[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
            }
            return key;
        } catch (Throwable e) {
            android.util.Log.w("PurpleRead", "decodeSpadeA failed: " + e.getMessage());
            return null;
        }
    }

    static boolean isEncryptedMp4(File f) {
        if (f == null || !f.exists() || f.length() < 64) return false;
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            byte[] head = new byte[12];
            raf.readFully(head);
            String box = new String(head, 4, 4, "ISO-8859-1");
            if (!"ftyp".equals(box)) return false;
            return scanHasEnca(raf, 0, raf.length());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean scanHasEnca(RandomAccessFile raf, long start, long end) throws IOException {
        long pos = start;
        byte[] hdr = new byte[8];
        while (pos + 8 <= end) {
            raf.seek(pos);
            raf.readFully(hdr);
            long sz = u32(hdr, 0);
            String type = new String(hdr, 4, 4, "ISO-8859-1");
            int hl = 8;
            if (sz == 1) {
                if (pos + 16 > end) break;
                sz = raf.readLong();
                hl = 16;
            } else if (sz == 0) {
                sz = end - pos;
            }
            if (sz < hl || pos + sz > end) break;
            if ("enca".equals(type) || "encv".equals(type) || "sinf".equals(type)) return true;
            if ("moov".equals(type) || "trak".equals(type) || "mdia".equals(type)
                || "minf".equals(type) || "stbl".equals(type)) {
                if (scanHasEnca(raf, pos + hl, pos + sz)) return true;
            } else if ("stsd".equals(type)) {
                if (scanHasEnca(raf, pos + hl + 8, pos + sz)) return true;
            }
            pos += sz;
        }
        return false;
    }

    static boolean decryptMp4InPlace(File file, byte[] key) throws Exception {
        if (key == null || key.length != 16) return false;
        try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
            long len = raf.length();
            List<long[]> moovBoxes = findChildren(raf, 0, len, "moov");
            if (moovBoxes.isEmpty()) return false;
            long[] moov = moovBoxes.get(0);
            List<long[]> traks = findChildren(raf, moov[2], moov[1], "trak");
            boolean decryptedAny = false;
            Cipher aesEcb = Cipher.getInstance("AES/ECB/NoPadding");
            aesEcb.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"));

            for (long[] trak : traks) {
                List<long[]> mdias = findChildren(raf, trak[2], trak[1], "mdia");
                if (mdias.isEmpty()) continue;
                List<long[]> minfs = findChildren(raf, mdias.get(0)[2], mdias.get(0)[1], "minf");
                if (minfs.isEmpty()) continue;
                List<long[]> stbls = findChildren(raf, minfs.get(0)[2], minfs.get(0)[1], "stbl");
                if (stbls.isEmpty()) continue;
                long[] stbl = stbls.get(0);

                List<long[]> stsds = findChildren(raf, stbl[2], stbl[1], "stsd");
                List<long[]> sencs = findChildren(raf, stbl[2], stbl[1], "senc");
                List<long[]> stszs = findChildren(raf, stbl[2], stbl[1], "stsz");
                List<long[]> stscs = findChildren(raf, stbl[2], stbl[1], "stsc");
                List<long[]> stcos = findChildren(raf, stbl[2], stbl[1], "stco");
                List<long[]> co64s = findChildren(raf, stbl[2], stbl[1], "co64");

                if (stsds.isEmpty() || sencs.isEmpty() || stszs.isEmpty() || stscs.isEmpty()
                    || (stcos.isEmpty() && co64s.isEmpty())) {
                    continue;
                }

                long[] stsd = stsds.get(0);
                // stsd payload: version(1) + flags(3) + entryCount(4)
                long entryStart = stsd[2] + 8;
                List<long[]> encEntries = findChildren(raf, entryStart, stsd[1], "enca");
                boolean isVideo = false;
                if (encEntries.isEmpty()) {
                    encEntries = findChildren(raf, entryStart, stsd[1], "encv");
                    isVideo = true;
                }
                if (encEntries.isEmpty()) continue;
                long[] encEntry = encEntries.get(0);
                long entryChildStart = encEntry[2] + (isVideo ? 78 : 28);
                List<long[]> sinfs = findChildren(raf, entryChildStart, encEntry[1], "sinf");
                if (sinfs.isEmpty()) continue;
                long[] sinf = sinfs.get(0);

                String origFormat = null;
                int ivSize = 8;
                List<long[]> frmas = findChildren(raf, sinf[2], sinf[1], "frma");
                if (!frmas.isEmpty()) {
                    byte[] fb = new byte[4];
                    raf.seek(frmas.get(0)[2]);
                    raf.readFully(fb);
                    origFormat = new String(fb, "ISO-8859-1");
                }
                List<long[]> schis = findChildren(raf, sinf[2], sinf[1], "schi");
                if (!schis.isEmpty()) {
                    List<long[]> tencs = findChildren(raf, schis.get(0)[2], schis.get(0)[1], "tenc");
                    if (!tencs.isEmpty()) {
                        long tPay = tencs.get(0)[2];
                        // version(1) flags(3) res(1) crypt/skip(1) isProtected(1) ivSize(1) KID(16)
                        raf.seek(tPay + 7);
                        int sz = raf.readUnsignedByte();
                        if (sz == 8 || sz == 16) ivSize = sz;
                    }
                }
                if (origFormat == null || origFormat.length() != 4) continue;

                // Read sample sizes (stsz)
                long stszPay = stszs.get(0)[2];
                raf.seek(stszPay + 4);
                int defaultSampleSize = raf.readInt();
                int sampleCount = raf.readInt();
                int[] sampleSizes = new int[sampleCount];
                if (defaultSampleSize > 0) {
                    Arrays.fill(sampleSizes, defaultSampleSize);
                } else {
                    for (int i = 0; i < sampleCount; i++) sampleSizes[i] = raf.readInt();
                }

                // Read chunk offsets (stco or co64)
                long[] chunkOffsets;
                if (!stcos.isEmpty()) {
                    long p = stcos.get(0)[2];
                    raf.seek(p + 4);
                    int n = raf.readInt();
                    chunkOffsets = new long[n];
                    for (int i = 0; i < n; i++) chunkOffsets[i] = raf.readInt() & 0xFFFFFFFFL;
                } else {
                    long p = co64s.get(0)[2];
                    raf.seek(p + 4);
                    int n = raf.readInt();
                    chunkOffsets = new long[n];
                    for (int i = 0; i < n; i++) chunkOffsets[i] = raf.readLong();
                }

                // Read sample-to-chunk table (stsc)
                long stscPay = stscs.get(0)[2];
                raf.seek(stscPay + 4);
                int stscCount = raf.readInt();
                int[] firstChunk = new int[stscCount];
                int[] samplesPerChunk = new int[stscCount];
                for (int i = 0; i < stscCount; i++) {
                    firstChunk[i] = raf.readInt();
                    samplesPerChunk[i] = raf.readInt();
                    raf.readInt(); // sampleDescriptionIndex
                }

                // Build sample file offsets
                long[] sampleOffsets = new long[sampleCount];
                int sIdx = 0;
                int stscIdx = 0;
                for (int c = 0; c < chunkOffsets.length && sIdx < sampleCount; c++) {
                    int chunkNum1 = c + 1;
                    while (stscIdx + 1 < stscCount && firstChunk[stscIdx + 1] <= chunkNum1) {
                        stscIdx++;
                    }
                    int spc = samplesPerChunk[stscIdx];
                    long off = chunkOffsets[c];
                    for (int j = 0; j < spc && sIdx < sampleCount; j++) {
                        sampleOffsets[sIdx] = off;
                        off += sampleSizes[sIdx];
                        sIdx++;
                    }
                }

                // Decrypt samples using senc
                long sencPay = sencs.get(0)[2];
                raf.seek(sencPay);
                int sencFlags = raf.readInt() & 0xFFFFFF;
                boolean hasSubsamples = (sencFlags & 0x02) != 0;
                int sencCount = raf.readInt();
                long sencPos = sencPay + 8;
                byte[] iv = new byte[16];
                byte[] counter = new byte[16];
                byte[] keystream = new byte[16];
                byte[] ioBuf = new byte[65536];

                int count = Math.min(sampleCount, sencCount);
                for (int i = 0; i < count; i++) {
                    Arrays.fill(iv, (byte) 0);
                    raf.seek(sencPos);
                    raf.readFully(iv, 0, ivSize);
                    sencPos += ivSize;

                    int[][] subs = null;
                    if (hasSubsamples) {
                        int subCount = raf.readUnsignedShort();
                        sencPos += 2;
                        subs = new int[subCount][2];
                        for (int k = 0; k < subCount; k++) {
                            subs[k][0] = raf.readUnsignedShort();
                            subs[k][1] = raf.readInt();
                            sencPos += 6;
                        }
                    }

                    long sOff = sampleOffsets[i];
                    int sSize = sampleSizes[i];
                    if (sSize <= 0) continue;

                    System.arraycopy(iv, 0, counter, 0, 16);
                    int ksPos = 16; // force first block

                    if (subs == null || subs.length == 0) {
                        decryptRange(raf, sOff, sSize, aesEcb, counter, keystream, ksPos, ioBuf);
                    } else {
                        long cur = sOff;
                        for (int[] sub : subs) {
                            cur += sub[0]; // clear bytes
                            int encLen = sub[1];
                            if (encLen > 0) {
                                ksPos = decryptRange(raf, cur, encLen, aesEcb, counter, keystream, ksPos, ioBuf);
                                cur += encLen;
                            }
                        }
                    }
                }

                // Rewrite enca/encv -> origFormat and blank CENC signaling boxes to `free`
                raf.seek(encEntry[0] + 4);
                raf.write(origFormat.getBytes("ISO-8859-1"));
                turnIntoFree(raf, sinf);
                for (String drop : new String[]{"senc", "saio", "saiz", "sgpd", "sbgp"}) {
                    for (long[] b : findChildren(raf, stbl[2], stbl[1], drop)) {
                        turnIntoFree(raf, b);
                    }
                }
                for (long[] pssh : findChildren(raf, moov[2], moov[1], "pssh")) {
                    turnIntoFree(raf, pssh);
                }
                decryptedAny = true;
            }
            return decryptedAny;
        }
    }

    private static int decryptRange(RandomAccessFile raf, long offset, int length,
                                    Cipher aesEcb, byte[] counter, byte[] keystream,
                                    int ksPos, byte[] ioBuf) throws Exception {
        int remaining = length;
        long pos = offset;
        while (remaining > 0) {
            int chunk = Math.min(remaining, ioBuf.length);
            raf.seek(pos);
            raf.readFully(ioBuf, 0, chunk);
            for (int i = 0; i < chunk; i++) {
                if (ksPos >= 16) {
                    aesEcb.update(counter, 0, 16, keystream, 0);
                    incCounter(counter);
                    ksPos = 0;
                }
                ioBuf[i] = (byte) (ioBuf[i] ^ keystream[ksPos++]);
            }
            raf.seek(pos);
            raf.write(ioBuf, 0, chunk);
            pos += chunk;
            remaining -= chunk;
        }
        return ksPos;
    }

    private static void incCounter(byte[] counter) {
        for (int i = 15; i >= 8; i--) {
            int v = (counter[i] & 0xFF) + 1;
            counter[i] = (byte) v;
            if (v <= 0xFF) return;
        }
    }

    private static void turnIntoFree(RandomAccessFile raf, long[] box) throws IOException {
        // box = {start, end, payloadStart}
        raf.seek(box[0] + 4);
        raf.write(new byte[]{'f', 'r', 'e', 'e'});
        long left = box[1] - box[2];
        byte[] zeros = new byte[Math.min(4096, (int) Math.max(0, left))];
        raf.seek(box[2]);
        while (left > 0) {
            int w = (int) Math.min(left, zeros.length);
            raf.write(zeros, 0, w);
            left -= w;
        }
    }

    /** Returns list of {boxStart, boxEnd, payloadStart}. */
    private static List<long[]> findChildren(RandomAccessFile raf, long start, long end, String target) throws IOException {
        List<long[]> out = new ArrayList<>();
        long pos = start;
        byte[] hdr = new byte[8];
        while (pos + 8 <= end) {
            raf.seek(pos);
            raf.readFully(hdr);
            long sz = u32(hdr, 0);
            String type = new String(hdr, 4, 4, "ISO-8859-1");
            int hl = 8;
            if (sz == 1) {
                if (pos + 16 > end) break;
                sz = raf.readLong();
                hl = 16;
            } else if (sz == 0) {
                sz = end - pos;
            }
            if (sz < hl || pos + sz > end) break;
            if (target.equals(type)) {
                out.add(new long[]{pos, pos + sz, pos + hl});
            }
            pos += sz;
        }
        return out;
    }

    private static long u32(byte[] b, int o) {
        return ((long) (b[o] & 0xFF) << 24)
            | ((long) (b[o + 1] & 0xFF) << 16)
            | ((long) (b[o + 2] & 0xFF) << 8)
            | ((long) (b[o + 3] & 0xFF));
    }
}
