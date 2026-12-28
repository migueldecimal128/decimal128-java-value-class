// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TestResourceLoad {

    @Test
    void loadDqAdd() {
        String text = TestResource.loadString("dqAdd.decTest", TestResource.DECTEST);
        assertFalse(text.isEmpty());
        assertTrue(text.contains("dqadd"));
    }
}
