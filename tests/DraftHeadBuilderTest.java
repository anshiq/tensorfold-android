package com.thinkoff.tensorfold;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The draft head's header holds the source's name, so its size depends on that name: every name must build.
 * By default a tiny checkpoint; with the argument "full" the real shape (sparse, all zeros; 450 MB written a name).
 */
public final class DraftHeadBuilderTest {
    private static int checks;

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        checks++;
    }

    public static void main(String[] args) throws Exception {
        boolean full = args.length > 0 && args[0].equals("full");
        int e = full ? 256 : 2, d = full ? 2048 : 64, mi = full ? 512 : 32;
        File dir = Files.createTempDirectory("drafthead").toFile();
        try {
            checkpoint(dir, e, d, mi);
            File out = new File(dir, DraftHeadBuilder.FILE_NAME);
            File part = new File(dir, DraftHeadBuilder.FILE_NAME + ".part");
            String[] names = {"Qwen4-35B-A3B-NVFP4", "Qwen4-35B-A3B-NVFP4-MTP-Dec8", "Qwen4-35B-A3B-Abliterated-NVFP4", "a"};
            for (String name : names) {
                check(DraftHeadBuilder.build(dir, name, null), name + " builds");
                check(out.isFile() && !part.exists(), name + " is finalized");
                long header;
                try (RandomAccessFile f = new RandomAccessFile(out, "r")) {
                    byte[] n = new byte[8];
                    f.readFully(n);
                    header = ByteBuffer.wrap(n).order(ByteOrder.LITTLE_ENDIAN).getLong();
                    byte[] h = new byte[(int) header];
                    f.readFully(h);
                    check(new String(h, StandardCharsets.UTF_8).contains("\"source_checkpoint\":\"" + name + "\""),
                            name + " is in the header");
                }
                // A gate, an up and a down matrix an expert: half a byte a weight, a scale per 16, one F32 scale.
                long data = 3L * e * ((long) d * mi / 2 + (long) d * mi / 16 + 4);
                check(out.length() == 8 + header + data, name + " has its size");
                if (full) check(DraftHeadBuilder.present(dir), name + " counts as present");
                check(out.delete(), "clean up");
            }
            check(!DraftHeadBuilder.build(dir, "stopped", (done, total) -> false), "stopping stops");
            check(!out.exists() && !part.exists(), "stopping leaves nothing behind");
        } finally {
            File[] left = dir.listFiles();
            if (left != null) for (File f : left) f.delete();
            dir.delete();
        }
        System.out.println("DraftHeadBuilderTest: " + checks + " checks passed");
    }

    private static void checkpoint(File dir, int e, int d, int mi) throws Exception {
        String gu = "mtp.layers.0.mlp.experts.gate_up_proj", dn = "mtp.layers.0.mlp.experts.down_proj";
        long a = 4L * e * mi * d, b = 2L * e * d * mi;
        byte[] header = ("{\"" + gu + "\":{\"dtype\":\"BF16\",\"shape\":[" + e + "," + 2 * mi + "," + d
                + "],\"data_offsets\":[0," + a + "]},\"" + dn + "\":{\"dtype\":\"BF16\",\"shape\":[" + e + "," + d + ","
                + mi + "],\"data_offsets\":[" + a + "," + (a + b) + "]}}").getBytes(StandardCharsets.UTF_8);
        try (RandomAccessFile f = new RandomAccessFile(new File(dir, "s.safetensors"), "rw")) {
            f.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(header.length).array());
            f.write(header);
            f.setLength(8 + header.length + a + b);
        }
        Files.write(new File(dir, "model.safetensors.index.json").toPath(), ("{\"weight_map\":{\"" + gu
                + "\":\"s.safetensors\",\"" + dn + "\":\"s.safetensors\"}}").getBytes(StandardCharsets.UTF_8));
    }
}
