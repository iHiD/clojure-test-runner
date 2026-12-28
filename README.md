# Clojure test runner

The test runner takes three parameters:

1. The slug of the exercise (e.g. `two-fer`).
2. A path to an input directory (with a trailing slash) containing the submitted solution file(s) and any other exercise file(s).
3. A path to an output directory (with a trailing slash).

- A file named `results.json` will be written to the output directory.
- The runner will exit with an exit code of 0 if it has run successfully, regardless of the status of the tests.

```bash
$ ./bin/run.sh <SLUG> <INPUT> <OUTPUT>
```

To run this project's tests (i.e. test the test runner):

    $ ./bin/run-tests-in-docker.sh

To test against the full clojure track and compare with with the results snapshots:

1. Clone the `exercism/clojure` repo to your local machine if you don't have it already
2. Run: `./bin/run-exercise-tests.clj path-to-clojure-repo` (defaults to `../clojure`)

To run a student's program:

    $ ./bin/run-program.sh <directory path to program>

It runs `main.clj` in that directory once with Babashka, with the directory on the classpath.
The caller sets `INTEROP_CALLS` and `INTEROP_REPLIES` to the paths of two named pipes before it starts the script, and the program's library uses them.
The program's output, error output and exit code are Babashka's own.
`bin/run-program-tests.sh` tests the script with the programs in `program-tests/`, and `bin/run-tests-in-docker.sh` runs it after the other tests.

`bin/run-program.sh` starts by sending one line on the calls pipe, which names the runner's features: `@launched`, then `tests.results_per_test`, `tests.task_ids`, `programs.stdout`, `programs.executed_lines`, `programs.stdout_per_line` and `programs.structured_errors`, separated by tabs.

With `programs.executed_lines`, the program sends an event before each line of `main.clj` it runs, and one for each local a line bound.
[docs/programs/executed_lines.md](docs/programs/executed_lines.md) describes the events.

With `programs.stdout_per_line`, the program sends an event for each print, with the line of `main.clj` that printed it.
[docs/programs/stdout_per_line.md](docs/programs/stdout_per_line.md) describes the events.

When Babashka stops the program with an error, `bin/run-program.sh` sends an `@error_raised` event on the calls pipe after the program has ended.
Babashka still prints the error to the error output, and the exit code is Babashka's.
The event's fields are the kind, the line, the type and the message, then `file`, `start_column` and `raw`.
`raw` is the report Babashka printed, without the program's folder.

- The kind is `syntax` for an error from Babashka's reader, such as a bracket that isn't closed.
  Its line and column are where the unclosed form opens.
- The kind is `compile` for an error from Babashka's analyser, such as `Unable to resolve symbol: jump`, which it finds before it runs the form.
- The kind is `runtime` for any other error.
  The type is the exception's class, such as `java.lang.ArithmeticException`, and an `@error_frame_added` event follows for each place in `main.clj` in the stack trace, innermost first.
  Its fields are the line, the file and the function, which is empty at the top level.
- A syntax or compile error has an empty type, because Babashka gives them all the type `clojure.lang.ExceptionInfo`.

```
@error_raised	syntax	5		EOF while reading, expected ) to match ( at [5,1]	file	main.clj	start_column	1	raw	----- Error -----...
```

```
@error_raised	runtime	5	java.lang.ArithmeticException	Divide by zero	file	main.clj	start_column	3	raw	----- Error -----...
@error_frame_added	5	main.clj	steps-left
@error_frame_added	9	main.clj	walk
@error_frame_added	11	main.clj	
```

Babashka reads a program one form at a time, so the calls before an error still happen.
`bin/program_errors.clj` reads the report from the error output, which goes through a file so the script can read it after the program ends.
A program that calls `System/exit`, or that the library stops after a failed call, sends no error.

Build an uberjar:

    $ clojure -A:uberjar

Run that uberjar:

    $ java -jar clojure-test-runner.jar

## Documentation

The specification of the interface that the test runners must conform to is found in the [track-tooling](https://github.com/exercism/v3-docs/tree/master/anatomy/track-tooling) section of the v3-docs repo.

## Copyright

All content in this repository is copyright to Exercism and licenced under AGPL
