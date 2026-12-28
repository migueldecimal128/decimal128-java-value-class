#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 MiguelDecimal128
# SPDX-License-Identifier: MIT

#
# boundary-guard.sh — enforce the Primitive <-> core layering boundary (Java).
#
# Gradle already guarantees the primitive module cannot depend on core/wrapper
# at build time (the module graph is acyclic: core depends on primitive, so the
# reverse is a build error). This check covers the source-level erosion Gradle
# does not flag early or clearly: any `import` of a core/wrapper package from
# within the primitive module would quietly compromise Primitive's standing as
# a self-contained, portable conformance spec for the other cores.
#
# Pure grep: no JDK or Gradle needed, runs anywhere. Exits non-zero on the
# first rule violated, printing every offending line.

set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
cd "${REPO_ROOT}"

status=0

fail() {
    echo "boundary-guard: FAIL — $1"
    status=1
}

# Rule: nothing in the primitive module (main or test) may import a core or
# wrapper package. Primitive is the bottom layer and depends on no other.
if matches="$(grep -rn -E 'import +(static +)?com\.decimal128\.decimal128java\.(core|wrapper)' primitive/src 2>/dev/null)"; then
    fail "primitive must not depend on core/wrapper:"
    echo "${matches}"
fi

if [ "${status}" -eq 0 ]; then
    echo "boundary-guard: OK — Primitive layering boundary intact."
fi

exit "${status}"
