;; Turns the error that babashka printed when it stopped a program into an
;; error_raised event and one error_frame_added event for each place in
;; main.clj, one per line on the output.
;;
;; Usage: bb bin/program_errors.clj <error output> <folder of main.clj>
;;
;; Babashka prints the error as sections:
;;   ----- Error -----
;;   Type:     java.lang.ArithmeticException
;;   Message:  Divide by zero
;;   Location: /folder/main.clj:5:3
;;   ----- Context -----
;;   ----- Stack trace -----
;;   main/steps-left - /folder/main.clj:5:3

(require '[clojure.string :as str])

(def entry "main.clj")

(defn escape [field]
  (str/escape (str field) {\\ "\\\\" \tab "\\t" \newline "\\n" \return "\\r"}))

(defn event [& fields]
  (str/join "\t" (map escape fields)))

;; Each section starts with a line such as "----- Error -----". Anything the
;; program printed before the first one is left out.
(defn sections [lines]
  (reduce (fn [found line]
            (if-let [[_ heading] (re-find #"^----- (\w+(?: \w+)?) -+$" line)]
              (assoc found heading [] ::current heading)
              (if-let [heading (::current found)]
                (update found heading conj line)
                found)))
          {}
          lines))

;; A field's value can go on over several lines, until the next field.
(defn fields [lines]
  (loop [lines lines, name nil, found {}]
    (if-let [[line & more] (seq lines)]
      (cond
        (str/blank? line) (recur more name found)
        :else (if-let [[_ field value] (re-find #"^(\w+):\s+(.*)$" line)]
                (recur more field (assoc found field value))
                (recur more name (if name (update found name str "\n" line) found))))
      found)))

;; Babashka names main.clj by its full path when it runs the file, and by the
;; name it was given when the program evaluates it, as the line tracer does.
(defn place [location path]
  (when-let [[_ file line column] (re-find #"^(.+):(\d+):(\d+)$" (str/trim location))]
    (when (#{path entry} file) [line column])))

;; Babashka lists each call of a function twice: the line that was running
;; in it, then the line that defines it. Only the first is kept.
(defn frames [lines path]
  (->> lines
       (keep #(re-find #"^(\S+)\s+- (.+)$" %))
       (keep (fn [[_ name location]]
               (when-let [[line] (place location path)]
                 [line (if (= name "main") "" (str/replace name #"^main/" ""))])))
       (reduce (fn [[kept paired?] [_ name :as frame]]
                 (if (and (not paired?) (= name (second (peek kept))) (not= name ""))
                   [kept true]
                   [(conj kept frame) false]))
               [[] false])
       first))

(let [[output folder] *command-line-args*
      lines (drop-while #(not (str/starts-with? % "----- Error")) (str/split-lines (slurp output)))
      path (str folder "/" entry)
      found (sections lines)
      error (fields (get found "Error"))
      kind (case (get error "Phase") "parse" "syntax" "analysis" "compile" "runtime")
      ;; A form that isn't closed is placed where it opens, which is where it needs its closing bracket.
      opened (re-find #":edamame/opened-delimiter-loc \{:row (\d+), :col (\d+)\}" (get error "Data" ""))
      [line column] (if opened (rest opened) (place (get error "Location" "") path))
      places (when (= kind "runtime") (frames (get found "Stack trace") path))
      raw (str/trim-newline (str/replace (str/join "\n" lines) (str folder "/") ""))]
  (when (get error "Type")
    ;; Babashka gives its reader's and analyser's errors the type
    ;; clojure.lang.ExceptionInfo, which says nothing more, so they have no type.
    (println (apply event (concat ["@error_raised" kind (or line "") (if (= kind "runtime") (get error "Type") "") (get error "Message" "")]
                                  ["file" entry]
                                  (when column ["start_column" column])
                                  ["raw" raw])))
    (doseq [[line name] places]
      (println (event "@error_frame_added" line entry name)))))
