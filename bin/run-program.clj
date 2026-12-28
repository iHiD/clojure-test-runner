(ns run-program
  "Runs main.clj with both rewriters. printlines passes each print the line it is on
  (see docs/programs/stdout_per_line.md), and then linetrace adds the events for each line and
  local (see docs/programs/executed_lines.md). bin/run-program.sh puts both folders on the classpath."
  (:require [linetrace]
            [printlines]))

(linetrace/run (first *command-line-args*) printlines/rewrite)
