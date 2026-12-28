#!/usr/bin/env bash

# Synopsis:
# Run a student's program once.
# The caller sets INTEROP_CALLS and INTEROP_REPLIES to the paths of two named
# pipes, and the program's library uses them.

# Arguments:
# $1: path to the directory that holds main.clj

# Output:
# The program's own output, error output and exit code.
# If babashka stops the program with an error, the script also sends an error_raised event
# to the caller, then an error_frame_added event for each place in main.clj that was running.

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
    printf '@launched\ttests.results_per_test\ttests.task_ids\tprograms.stdout\tprograms.executed_lines\tprograms.stdout_per_line\tprograms.structured_errors\n' >&9
fi

runner_dir="$(cd "$(dirname "$0")/.." && pwd)"

cd "${1}"

# bin/run-program.clj reads main.clj and runs it so that it reports each line it runs and each print with its line
# (see docs/programs/executed_lines.md and docs/programs/stdout_per_line.md).
# The program's error output goes through a file, so the error that babashka printed can be read from it.
# Only the end of a long error output is kept. When the caller stops the program with TERM,
# this script and the tail outlive it, so what the program wrote still reaches the error output.
error_output=$(mktemp)
exit_code_file=$(mktemp)
trap true TERM
{
    { bb --classpath .:/opt/test-runner/line-trace:/opt/test-runner/stdout-per-line /opt/test-runner/bin/run-program.clj main.clj && echo 0 > "${exit_code_file}" || echo $? > "${exit_code_file}"; } 2>&1 1>&3 3>&- |
        (trap '' TERM; exec tail -c 1048576 > "${error_output}")
} 3>&1
exit_code=$(cat "${exit_code_file}")
cat "${error_output}" >&2

if [ -n "${exit_code}" ] && [ "${exit_code}" -ne 0 ] && [ -n "${INTEROP_CALLS:-}" ]; then
    bb "${runner_dir}/bin/program_errors.clj" "${error_output}" "$(pwd -P)" >&9
fi
rm "${error_output}" "${exit_code_file}"
exit "${exit_code:-143}"
