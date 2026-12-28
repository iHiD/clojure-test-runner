#!/usr/bin/env bash

# Synopsis:
# Run a student's program once.
# The caller sets INTEROP_CALLS and INTEROP_REPLIES to the paths of two named
# pipes, and the program's library uses them.

# Arguments:
# $1: path to the directory that holds main.clj

# Output:
# The program's own output, error output and exit code.

# Example:
# ./bin/run-program.sh path/to/program/directory/

set -euo pipefail

if [[ -z "${1:-}" ]]; then
  >&2 echo "usage: ./bin/run-program.sh path/to/program/directory/"
  exit 1
fi

# The program inherits this open end of the calls pipe, so a caller that reads
# the pipe until it closes also reads the program's calls.
if [ -n "${INTEROP_CALLS:-}" ]; then
    exec 9> "${INTEROP_CALLS}"
    printf '@launched\ttests.results_per_test\ttests.task_ids\tprograms.stdout\tprograms.executed_lines\tprograms.stdout_per_line\n' >&9
fi

cd "${1}"
# bin/run-program.clj reads main.clj and runs it so that it reports each line it runs and each print with its line
# (see docs/programs/executed_lines.md and docs/programs/stdout_per_line.md).
exec bb --classpath .:/opt/test-runner/line-trace:/opt/test-runner/stdout-per-line /opt/test-runner/bin/run-program.clj main.clj
