# Program runs: `executed_lines`

When `bin/run-program.sh` runs a program, the caller is told each line of `main.clj` as it runs.
A caller can use the lines to play the run back one line at a time.

## The events

An event is one line on the calls pipe, made of fields separated by tabs.
The first field is `@` and the event's name.
An event gets no reply.
Calls and events share one pipe, so the caller reads them in the order they happened.

| Event | Fields | When |
|---|---|---|
| `@line_started` | The line | Before each line of `main.clj` runs |
| `@variable_changed` | The line, the name, the value | Once for each local or `def` that a line gave a value |
| `@lines_stopped` | The line | After 10,000 `@line_started` events |

- Inside a field, a tab is written `\t`, a new line `\n`, a carriage return `\r` and a backslash `\\`.
- A line starts at each form that runs as a step of its own: a top-level form, each form in the body of a function, `let`, `loop`, `when`, `do`, `dotimes` or `doseq`, each branch of an `if`, and each result of a `cond`.
  Several forms on one line make one `@line_started`.
- Each binding of a `let` starts its own line, and its local is sent as soon as it has its value, against that line.
  So for `(def total (walk 2))`, the change to `total` arrives after the lines of `walk`, and it names the line of the `def`.
- A function's parameters are sent as changes on the line of its `defn` or `fn`, straight after that line's `@line_started`.
- The locals of `loop`, `dotimes` and `doseq` are sent at the start of each turn, against the line of the form.
  A `loop` local that a turn leaves with the same value isn't sent again.
- No event carries a depth.
- Each value is text in Clojure's printed form, cut at 100 characters, such as `"maze"`, `[1 2]` or `{:a 1}`.
  A function shows as `<lambda>`.
- After `@lines_stopped` the program carries on with no more line or variable events, and its calls still reach the caller.

For example, `program-tests/lines/main.clj` sends the lines in `program-tests/lines/expected_calls.txt`.
In this part of it, line 11 is `(def total (walk 1))`, and lines 4 to 9 are `walk`:

```
@line_started	11
@line_started	4
@variable_changed	4	steps	1
@line_started	5
@variable_changed	5	i	0
@line_started	6
move	6
@line_started	7
move	7
@line_started	8
@variable_changed	8	moved	2
@variable_changed	11	total	2
```

## How it works

Babashka has no hook that is called on every line.
`bin/run-program.sh` runs `bin/run-program.clj` with `main.clj`, which hands each form to `stdout-per-line/printlines.clj` and then to `line-trace/linetrace.clj`.
It reads the program's forms with their lines, inserts a call that starts a line in front of each step, and a call after each binding that sends the local, and then evaluates the forms in order.
A world's functions are macros that take the line from their own form, so the rewritten forms keep the lines they were read with.

If `main.clj` can't be read, such as when a bracket is missing, the tracer hands the process to `bb main.clj`, so the error and its line are the same as without the trace.
An error while the program runs names the same line of `main.clj` as before, and its stack trace ends with a few lines from the tracer.

## What it leaves out

- Only `main.clj` is traced.
- A change to an atom, such as `(swap! counter inc)`, isn't a new value for a local, so it isn't sent.
- A form inside a call or a macro that the tracer doesn't know, such as the steps of `->` or the body of `for`, is not a step of its own.
  Its calls still belong to the line that ran them.
- A local with a name that starts with `_` is left out.
- A program that runs code at read time, or depends on reading the file form by form, behaves differently, because the tracer reads the whole file before it runs any of it.

## What it costs

These were measured in the image on a Mac, where the image is emulated because Babashka's Alpine image is built for amd64 only.

- A short program runs about 0.015 seconds slower, on top of about 0.2 seconds.
- A full trace of 10,000 lines adds about 0.15 seconds.
