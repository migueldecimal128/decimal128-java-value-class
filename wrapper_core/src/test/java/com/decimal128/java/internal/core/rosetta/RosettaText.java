// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

package com.decimal128.java.internal.core.rosetta;

import java.util.ArrayList;
import java.util.List;

//
// Rosetta — the text primitives (Rosetta.md §5 support, §13).
//
// Every string/token operation the parsers and dialect need is named here, so
// the host's string API lives in ONE place. The parser bodies call only these
// named primitives; this is one of the three per-language artifacts (§11) — the
// C/Kotlin port reimplements this single file (strtok/strncmp/strchr/…) and the
// parsers transliterate unchanged. An absent index is the -1 sentinel.
//
final class RosettaText {

    private RosettaText() {
    }

    /// Tokenize on runs of space/tab, dropping empty tokens.
    static List<String> splitWhitespace(String s) {
        List<String> out = new ArrayList<>();
        int i = 0;
        int n = s.length();
        while (i < n) {
            while (i < n && (s.charAt(i) == ' ' || s.charAt(i) == '\t')) {
                i += 1;
            }
            if (i >= n) {
                break;
            }
            int start = i;
            while (i < n && s.charAt(i) != ' ' && s.charAt(i) != '\t') {
                i += 1;
            }
            out.add(s.substring(start, i));
        }
        return out;
    }

    /// Split into lines on newline, KEEPING empty lines so line-oriented callers
    /// can drop blanks themselves. A trailing '\r' is dropped so CRLF input is
    /// normalized — the behavior of Swift's isNewline-aware line splitter, which
    /// treats "\r\n" as a single newline (some dectest corpora are CRLF).
    static List<String> splitLines(String s) {
        List<String> out = new ArrayList<>();
        int start = 0;
        int n = s.length();
        int i = 0;
        while (i < n) {
            if (s.charAt(i) == '\n') {
                int end = (i > start && s.charAt(i - 1) == '\r') ? i - 1 : i;
                out.add(s.substring(start, end));
                start = i + 1;
            }
            i += 1;
        }
        int end = (n > start && s.charAt(n - 1) == '\r') ? n - 1 : n;
        out.add(s.substring(start, end));
        return out;
    }

    /// True iff `s` starts with `prefix`.
    static boolean hasPrefix(String s, String prefix) {
        return s.startsWith(prefix);
    }

    /// The first `n` characters of `s` (clamped).
    static String take(String s, int n) {
        int k = Math.min(Math.max(n, 0), s.length());
        return s.substring(0, k);
    }

    /// `s` with its first `n` characters removed (clamped).
    static String drop(String s, int n) {
        int k = Math.min(Math.max(n, 0), s.length());
        return s.substring(k);
    }

    /// `s` with leading/trailing space and tab removed.
    static String trim(String s) {
        int lo = 0;
        int hi = s.length();
        while (lo < hi && (s.charAt(lo) == ' ' || s.charAt(lo) == '\t')) {
            lo += 1;
        }
        while (hi > lo && (s.charAt(hi - 1) == ' ' || s.charAt(hi - 1) == '\t')) {
            hi -= 1;
        }
        return s.substring(lo, hi);
    }

    /// `s` with every occurrence of `ch` removed.
    static String removingChar(String s, char ch) {
        StringBuilder sb = new StringBuilder(s.length());
        int i = 0;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c != ch) {
                sb.append(c);
            }
            i += 1;
        }
        return sb.toString();
    }

    /// True iff every character of `s` is one of `allowed`. Vacuously true for
    /// the empty string.
    static boolean allCharsIn(String s, String allowed) {
        int i = 0;
        int n = s.length();
        while (i < n) {
            if (allowed.indexOf(s.charAt(i)) < 0) {
                return false;
            }
            i += 1;
        }
        return true;
    }

    /// The index of the first element equal to `target`, or -1 if absent.
    static int indexOf(List<String> items, String target) {
        return items.indexOf(target);
    }
}
