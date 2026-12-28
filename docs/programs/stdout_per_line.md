# Output (`programs.stdout_per_line`)

For each print, the program sends a `stdout_written` event.
Its fields are the line of `main.clj` that printed it and the text.
The caller then knows which calls each piece of output came between.
The text still goes to the program's output.

```
move	5
@stdout_written	6	moved\n
```

Babashka can't read the line of the running code from its call stack.
So `bin/run-program.sh` runs `main.clj` through `bin/run-program.clj`, which reads the program's forms and evaluates them in order.
`stdout-per-line/printlines.clj` rewrites each form first, and then `line-trace/linetrace.clj` adds the line events.
Before it evaluates a form, it turns each use of a print function into one that knows its line:

- `(println x)` on line 6 runs as `(printlines/printed 6 println x)`.
- A print function passed as a value, as in `(run! print xs)`, becomes one that knows the line it was passed on.

`printed` calls the print function with `*out*` bound to a buffer, then passes on all it printed and sends it as one event.

- `print`, `println`, `pr`, `prn`, `printf` and `newline` each send one event, with all the text the call printed.
- A tab, a new line, a carriage return and a backslash in the text are escaped, so one print is always one line on the pipe.
- Text printed inside `with-out-str` sends no event.
- Output written another way, such as with `(.write *out* "x")` or to `*err*`, sends no event.
- If `main.clj` can't be read, Babashka runs it as it is, so its error is the same as without the rewriting.
