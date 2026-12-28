// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT
package bench.telco;

import com.decimal128.java.Decimal128;
import com.decimal128.java.DecimalContext;
import com.decimal128.java.Rounding;

import java.io.*;

public final class TelcoBench {

    private static final int INNUMLEN = 8;
    private static final int MAXFILE = 255;

    // Portable big-endian 64-bit integer reader
    private static long readBeUint64(byte[] bytes) {
        return ((long) (bytes[0] & 0xFF) << 56) |
               ((long) (bytes[1] & 0xFF) << 48) |
               ((long) (bytes[2] & 0xFF) << 40) |
               ((long) (bytes[3] & 0xFF) << 32) |
               ((long) (bytes[4] & 0xFF) << 24) |
               ((long) (bytes[5] & 0xFF) << 16) |
               ((long) (bytes[6] & 0xFF) << 8)  |
               ((long) (bytes[7] & 0xFF));
    }

    public static void main(String[] args) {
        Decimal128 sumT = Decimal128.d128_zero(false, 0);
        Decimal128 sumB = Decimal128.d128_zero(false, 0);
        Decimal128 sumD = Decimal128.d128_zero(false, 0);

        Decimal128 baserate = Decimal128.parse("0.0013");
        Decimal128 distrate = Decimal128.parse("0.00894");
        Decimal128 basetax = Decimal128.parse("0.0675");
        Decimal128 disttax = Decimal128.parse("0.0341");
        Decimal128 quantum_hundredth = Decimal128.parse("0.01");

        DecimalContext ctxHalfEven = new DecimalContext(Rounding.TIES_TO_EVEN);
        DecimalContext ctxTowardZero = new DecimalContext(Rounding.TOWARD_ZERO);

        // Default input: the 1e6 primary workload from the decimal128-resources
        // submodule, located via the absolute `resources.dir` the run task injects.
        String resourcesDir = System.getProperty("resources.dir", "resources");
        String filein = resourcesDir + "/telco/expon180.1e6b";
        String fileou = System.getProperty("java.io.tmpdir") + "/benchmark/telco/out/java/telco.out";
        boolean calc = true;
        boolean tax = true;

        int j = 0;
        for (int i = 0; i < args.length; i++) {
            if (args[i].startsWith("-")) {
                if (args[i].equals("-nocalc")) {
                    calc = false;
                } else if (args[i].equals("-notax")) {
                    tax = false;
                } else {
                    System.out.printf("Flag '%s' ignored\n", args[i]);
                }
            } else {
                j++;
                if (j == 1) {
                    filein = args[i];
                } else if (j == 2) {
                    fileou = args[i];
                } else {
                    System.out.printf("Extra parameter '%s' ignored\n", args[i]);
                }
            }
        }

        System.out.printf("telco decimal128-java benchmark; processing '%s'\n", filein);

        File outf = new File(fileou);
        outf.getParentFile().mkdirs();
        if (outf.exists()) {
            outf.delete();
        }

        long tStart = System.nanoTime();

        int numbers = 0;
        try (BufferedInputStream inp = new BufferedInputStream(new FileInputStream(filein));
             BufferedWriter oup = new BufferedWriter(new FileWriter(fileou))) {

            byte[] buffer = new byte[INNUMLEN];
            while (inp.read(buffer) == INNUMLEN) {
                numbers++;
                String outStr;

                if (calc) {
                    long duration = readBeUint64(buffer);
                    int calltype = (int) (duration & 0x01);

                    Decimal128 n = Decimal128.d128_fromUInt64(duration);
                    Decimal128 rate = (calltype == 0) ? baserate : distrate;
                    Decimal128 p = rate.multiply(n);

                    // Round price to 2 decimal places using round-half-even
                    p = ctxHalfEven.quantized(p, quantum_hundredth);

                    Decimal128 t = p;
                    if (tax) {
                        // Truncate basic tax to 2 decimal places (round toward zero)
                        Decimal128 b = p.multiply(basetax);
                        b = ctxTowardZero.quantized(b, quantum_hundredth);
                        sumB = sumB.add(b);
                        t = t.add(b);

                        if (calltype != 0) {
                            // Truncate distance tax to 2 decimal places (round toward zero)
                            Decimal128 d = p.multiply(disttax);
                            d = ctxTowardZero.quantized(d, quantum_hundredth);
                            sumD = sumD.add(d);
                            t = t.add(d);
                        }
                    }
                    sumT = sumT.add(t);
                    outStr = t.toString();
                } else {
                    outStr = "0.77";
                }

                oup.write(outStr + "\r\n");
            }

        } catch (IOException e) {
            System.err.println("I/O Error: " + e.getMessage());
            System.exit(1);
        }

        long tFinis = System.nanoTime();
        double totalUs = (tFinis - tStart) / 1000.0;

        System.out.println("-- telco Java benchmark result --");
        System.out.printf("   %d numbers read from '%s'\n", numbers, filein);
        System.out.printf("   Time per number: %7.3fus [%d]\n", totalUs / numbers, numbers);
        System.out.println("--");
        System.out.println("   sumT = " + sumT);
        System.out.println("   sumB = " + sumB);
        System.out.println("   sumD = " + sumD);
    }
}
