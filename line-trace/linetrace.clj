(ns linetrace
  "Runs main.clj so that it reports each line it runs, and each local it binds, on the calls pipe.
  Babashka has no hook that is called on every line, so this reads the program's forms, inserts
  calls to `line` and `bound` in them, and evaluates them in order."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [babashka.process :as process]
            [edamame.core :as edamame]))

(def ^:private line-limit 10000)

(def ^:private out
  (when-let [path (System/getenv "INTEROP_CALLS")]
    (io/writer path :append true)))

(def ^:private state (atom {:off (nil? out) :lines 0 :last nil :seen {}}))

(defn- escape [field]
  (-> field
      (str/replace "\\" "\\\\")
      (str/replace "\t" "\\t")
      (str/replace "\n" "\\n")
      (str/replace "\r" "\\r")))

(defn- send! [& fields]
  (locking out
    (.write out (str (str/join "\t" fields) "\n"))
    (.flush out)))

(defn line
  "Sends that a line is about to run. Several forms on one line make one event."
  [n]
  (let [{:keys [off lines last]} @state]
    (when-not (or off (= last n))
      (if (>= lines line-limit)
        (do (swap! state assoc :off true)
            (send! "@lines_stopped" n))
        (do (swap! state assoc :last n :lines (inc lines))
            (send! "@line_started" n))))))

(defn- text [value]
  (let [printed (binding [*print-length* 20 *print-level* 3]
                  (if (fn? value) "<lambda>" (pr-str value)))]
    (if (> (count printed) 100) (str (subs printed 0 97) "...") printed)))

(defn bound
  "Sends that a line gave a local this value, and returns the value. A local that a loop
  binds again with the same value, or a def of the same value, is sent once."
  [n place name value]
  (when-not (:off @state)
    (let [printed (text value)]
      (when (or (nil? place) (not= printed (get-in @state [:seen place name])))
        (when place (swap! state assoc-in [:seen place name] printed))
        (send! "@variable_changed" n (escape name) (escape printed)))))
  value)

;; Rewriting the forms

(def ^:private untouched '#{ns quote defmacro comment require import var})

(declare rewrite)

(defn- at [form] (:line (meta form)))

(defn- keep-meta [new old]
  (if (instance? clojure.lang.IObj new) (with-meta new (merge (meta old) (meta new))) new))

(defn- names
  "The locals that a binding form (a symbol, or a vector or map that destructures) gives a value."
  [target]
  (cond
    (symbol? target) (if (or (= '& target) (str/starts-with? (name target) "_")) [] [target])
    (vector? target) (mapcat names (remove #{:as} target))
    (map? target) (concat (mapcat (fn [[k v]] (cond (#{:keys :syms :strs} k) (map (comp symbol name) v)
                                                    (= :as k) [v]
                                                    (= :or k) []
                                                    :else (names k)))
                                  target))
    :else []))

(defn- report [n place target]
  (for [local (names target)]
    `(bound ~n ~place ~(str local) ~local)))

(defn- statement
  "A form in a place where it runs as a step of its own, such as a body, starts its line."
  [form]
  (if-let [n (and (seq? form) (at form))]
    `(do (line ~n) ~(rewrite form))
    (rewrite form)))

(defn- body [forms] (map statement forms))

(defn- let-bindings [pairs]
  (vec (mapcat (fn [[target value]]
                 (let [n (or (at target) (at value))]
                   (concat [target (if n `(do (line ~n) ~(rewrite value)) (rewrite value))]
                           (mapcat (fn [r] ['_ r]) (report n nil target)))))
               (partition 2 pairs))))

(defn- arity [n [params & forms]]
  ;; The parameters arrive as changes on the function's own line.
  (let [given (report n nil params)]
    (list* params (concat (when (seq given) (cons `(line ~n) given)) (body forms)))))

(defn- function [[head & more :as form]]
  (let [[before arities] (split-with (complement #(or (vector? %) (seq? %))) more)
        n (at form)]
    (if (vector? (first arities))
      (concat [head] before (arity n arities))
      (concat [head] before (map #(keep-meta (arity n %) %) arities)))))

(defn- repeating
  "dotimes, doseq and loop: each turn reports its locals against the form's line."
  [[head bindings & forms :as form]]
  (let [n (at form)
        place (gensym "turn")
        pairs (partition 2 bindings)
        targets (map first (remove (comp keyword? first) pairs))]
    (concat [head (vec (mapcat (fn [[k v]] [k (rewrite v)]) pairs))]
            (mapcat #(report n (list 'quote place) %) targets)
            (body forms))))

(defn rewrite [form]
  (keep-meta
   (cond
     (seq? form)
     (let [[head & args] form]
       (cond
         (contains? untouched head) form
         (#{'defn 'defn- 'fn 'fn*} head) (if (= 'fn* head) (concat [head (first args)] (body (rest args))) (function form))
         (#{'let 'when-let 'if-let 'when-some 'if-some} head) (concat [head (let-bindings (first args))] (body (rest args)))
         (#{'loop 'dotimes 'doseq} head) (repeating form)
         (#{'do 'when 'when-not 'while 'when-first} head) (concat [head (rewrite (first args))] (body (rest args)))
         (= 'do head) (cons head (body args))
         (#{'if 'if-not} head) (concat [head (rewrite (first args))] (body (rest args)))
         (= 'cond head) (cons head (mapcat (fn [[test then]] [(rewrite test) (statement then)]) (partition 2 args)))
         :else (map rewrite form)))
     (vector? form) (mapv rewrite form)
     (map? form) (into {} (map (fn [[k v]] [(rewrite k) (rewrite v)]) form))
     :else form)
   form))

(defn- top-level [form]
  (let [n (and (seq? form) (at form))
        head (when (seq? form) (first form))]
    (cond
      (contains? untouched head) [form]
      (#{'defn 'defn-} head) [(rewrite form)]
      (= 'def head) [`(line ~n) (rewrite form) `(bound ~n nil ~(str (second form)) ~(second form))]
      n [`(line ~n) (rewrite form)]
      :else [(rewrite form)])))

(defn- parse [file]
  (try
    (edamame/parse-string-all (slurp file)
                              {:all true :location? (constantly true) :row-key :line :col-key :column
                               :auto-resolve {:current 'main}})
    (catch clojure.lang.ExceptionInfo _ nil)))

(defn run
  "Runs the file traced. bin/run-program.clj passes printlines/rewrite as prepare, which
  rewrites each form for stdout_per_line before the trace is added."
  ([file] (run file identity))
  ([file prepare]
   (if-let [forms (parse file)]
     (binding [*ns* *ns* *file* file]
       (doseq [form forms
               step (top-level (prepare form))]
         (eval step)))
     ;; If the file can't be read, Babashka takes over this process and reads it again untraced,
     ;; so its error and the line in it are the same as without the trace.
     (process/exec "bb" "--classpath" "." file))))

(when (= *file* (System/getProperty "babashka.file"))
  (run (first *command-line-args*)))
