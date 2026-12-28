// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

//
// Loads test-vector files from the test classpath. Files live under
// core/src/test/resources/<suite>/<name> and are reached via getResourceAsStream
// ("/<suite>/<name>"). The Swift analog is the bundle-based TestResource.
//
final class TestResource {

    private TestResource() {
    }

    static final String DECTEST = "dectest";
    static final String INTEL = "intel";
    static final String FPTEST = "fptest";
    static final String NATIVE = "native";

    /// Load a resource file (stem + extension, e.g. "dqAdd.decTest") as a UTF-8
    /// string. Throws if the resource is absent from the classpath.
    static String loadString(String fileName, String suite) {
        String path = "/" + suite + "/" + fileName;
        try (InputStream in = TestResource.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new RuntimeException("test resource '" + fileName + "' not found in suite '" + suite + "'");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException("failed reading resource " + path, e);
        }
    }

    /// Load a file at the top of resources/rosetta (outside the suite
    /// directories), e.g. "native.index".
    static String loadRosettaFile(String fileName) {
        String path = "/" + fileName;
        try (InputStream in = TestResource.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new RuntimeException("test resource '" + fileName + "' not found in resources/rosetta");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException("failed reading resource " + path, e);
        }
    }

    /// True if a suite file exists on the test classpath.
    static boolean exists(String fileName, String suite) {
        return TestResource.class.getResource("/" + suite + "/" + fileName) != null;
    }
}
