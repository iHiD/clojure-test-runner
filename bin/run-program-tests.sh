#!/usr/bin/env bash

# Synopsis:
# Test bin/run-program.sh by running the program in program-tests/maze with a
# stand-in for the caller on the other end of the two named pipes.

# Output:
# One line per test, and the differences for each test that fails.

# Example:
# ./bin/run-program-tests.sh

set -uo pipefail

program_dir="$(realpath program-tests/maze)"
# bin/run-program.sh sends this line before the program starts.
launched=$'@launched\ttests.results_per_test\ttests.task_ids\tprograms.stdout\tprograms.executed_lines\tprograms.stdout_per_line\tprograms.structured_errors\n'
exit_code=0

# Runs the program, answers each call with the next argument (or "ok" once
# they run out), and compares the calls, the output and the exit code.
function check {
  check_program "${program_dir}" "$@"
}

# Like check, for the program in another folder. Each line's raw field is
# left out of the comparison, because it holds the whole of babashka's report,
# and an expected output of "-" isn't compared.
function check_program {
  local dir="${1}" name="${2}" expected_calls="${3}" expected_output="${4}" expected_exit_code="${5}"
  shift 5
  local work_dir line calls="" output actual_exit_code
  work_dir="$(mktemp -d)"
  mkfifo "${work_dir}/calls" "${work_dir}/replies"

  INTEROP_CALLS="${work_dir}/calls" INTEROP_REPLIES="${work_dir}/replies" \
    bin/run-program.sh "${dir}" > "${work_dir}/output" 2>&1 &
  local pid=$!

  exec 3< "${work_dir}/calls" 4> "${work_dir}/replies"
  while IFS= read -r line <&3; do
    calls+="${line%%$'\t'raw$'\t'*}"$'\n'
    [[ "${line}" == @* ]] && continue
    printf '%b\n' "${1:-ok}" >&4
    shift || true
  done
  exec 3<&- 4>&-

  wait "${pid}"
  actual_exit_code=$?
  output="$(cat "${work_dir}/output")"

  if [[ "${calls}" == "${expected_calls}" && ( "${expected_output}" == "-" || "${output}" == "${expected_output}" ) && "${actual_exit_code}" == "${expected_exit_code}" ]]; then
    echo "${name}: passed"
  else
    echo "${name}: failed"
    diff <(printf '%s' "${expected_calls}") <(printf '%s' "${calls}")
    diff <(echo "${expected_output}") <(echo "${output}")
    echo "exit code: expected ${expected_exit_code}, got ${actual_exit_code}"
    exit_code=1
  fi
}

check "calls carry their lines and replies reach the program" \
  "${launched}"$'program_started\t0\n@line_started\t4\nmove\t4\n@line_started\t5\ncan_move\t5\n@line_started\t6\nturn_left\t6\n@line_started\t8\n@stdout_written\t8\tfinished\\n\n@line_started\t9\n' "finished" 3 \
  'ok' 'ok' 'ok\ttrue' 'ok'

check "a false reply takes the other branch" \
  "${launched}"$'program_started\t0\n@line_started\t4\nmove\t4\n@line_started\t5\ncan_move\t5\n@line_started\t7\nturn_right\t7\n@line_started\t8\n@stdout_written\t8\tfinished\\n\n@line_started\t9\n' "finished" 3 \
  'ok' 'ok' 'ok\tfalse' 'ok'

check "an error reply stops the program with exit code 1" \
  "${launched}"$'program_started\t0\n@line_started\t4\nmove\t4\n' "" 1 \
  'ok' 'error\tYou walked into a wall'

check "a done reply stops the program with exit code 0" \
  "${launched}"$'program_started\t0\n@line_started\t4\nmove\t4\n' "" 0 \
  'ok' 'done'

program_dir="$(realpath program-tests/lines)"
check "lines, changes and calls match program-tests/lines/expected_calls.txt" \
  "$(cat program-tests/lines/expected_calls.txt)"$'\n' "" 0

program_dir="$(realpath program-tests/output)"
check "prints and calls match program-tests/output/expected_calls.txt" \
  "${launched}$(cat program-tests/output/expected_calls.txt)"$'\n' $'Starting\nmoved\na\tb\\c\nrr3 moves' 0

check_program "$(realpath program-tests/syntax-error)" "a syntax error is sent with the line where the form opens" \
  "${launched}"$'program_started\t0\nmove\t4\n@error_raised\tsyntax\t5\t\tEOF while reading, expected ) to match ( at [5,1]\tfile\tmain.clj\tstart_column\t1\n' \
  - 1 'ok' 'ok'

check_program "$(realpath program-tests/exception)" "an error is sent with the places in main.clj that led to it" \
  "${launched}"$'program_started\t0\n@line_started\t11\n@line_started\t8\nmove\t8\n@line_started\t9\n@line_started\t4\n@variable_changed\t4\twalked\t0\n@line_started\t5\n@error_raised\truntime\t5\tjava.lang.ArithmeticException\tDivide by zero\tfile\tmain.clj\tstart_column\t3\n@error_frame_added\t5\tmain.clj\tsteps-left\n@error_frame_added\t9\tmain.clj\twalk\n' \
  - 1 'ok' 'ok'

exit ${exit_code}
