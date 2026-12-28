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

`bin/run-program.sh` starts by sending one line on the calls pipe, which names the runner's features: `@launched`, then `tests.results_per_test`, `tests.task_ids`, `programs.stdout`, `programs.executed_lines` and `programs.stdout_per_line`, separated by tabs.

With `programs.executed_lines`, the program sends an event before each line of `main.clj` it runs, and one for each local a line bound.
[docs/programs/executed_lines.md](docs/programs/executed_lines.md) describes the events.

With `programs.stdout_per_line`, the program sends an event for each print, with the line of `main.clj` that printed it.
[docs/programs/stdout_per_line.md](docs/programs/stdout_per_line.md) describes the events.

Build an uberjar:

    $ clojure -A:uberjar

Run that uberjar:

    $ java -jar clojure-test-runner.jar

## Documentation

The specification of the interface that the test runners must conform to is found in the [track-tooling](https://github.com/exercism/v3-docs/tree/master/anatomy/track-tooling) section of the v3-docs repo.

## Copyright

All content in this repository is copyright to Exercism and licenced under AGPL
