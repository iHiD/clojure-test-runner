(ns printlines
  "Runs main.clj so that each print sends a stdout_written event, with the line that printed it,
  on the calls pipe. Babashka can't read the line of the running code from its call stack, so this
  reads the program's forms, passes each print function the line it is used on, and evaluates the
  forms in order."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [babashka.process :as process]
            [edamame.core :as edamame]))

(def ^:private calls
  (when-let [path (System/getenv "INTEROP_CALLS")]
    (io/writer path :append true)))

(def ^:private stdout *out*)

(defn- escape [field]
  (-> field
      (str/replace "\\" "\\\\")
      (str/replace "\t" "\\t")
      (str/replace "\n" "\\n")
      (str/replace "\r" "\\r")))

(defn printed
  "Calls a print function with *out* bound to a buffer, then passes on all it printed and sends it
  as one event. Text printed into with-out-str sends no event."
  [n print & args]
  (if-not (and calls (identical? *out* stdout))
    (apply print args)
    (let [buffer (java.io.StringWriter.)
          result (binding [*out* buffer] (apply print args))
          text (str buffer)]
      (when (seq text)
        (.write *out* text)
        (.flush *out*)
        (locking calls
          (.write calls (str "@stdout_written\t" n "\t" (escape text) "\n"))
          (.flush calls)))
      result)))

;; Rewriting the forms

(def ^:private prints
  '#{print println pr prn printf newline
     clojure.core/print clojure.core/println clojure.core/pr clojure.core/prn clojure.core/printf clojure.core/newline})

(def ^:private untouched '#{ns quote defmacro comment require import var})

(def ^:private naming '#{def defn defn- defonce fn})

(defn- at [form] (:line (meta form)))

(defn- keep-meta [new old]
  (if (instance? clojure.lang.IObj new) (with-meta new (merge (meta old) (meta new))) new))

(defn rewrite
  "Turns (println x) on line 4 into (printed 4 println x), and a print function passed as a value,
  as in (run! println xs), into one that knows the line it was passed on."
  ([form] (rewrite form nil))
  ([form n]
   (keep-meta
    (cond
      (seq? form)
      (let [[head & args] form
            n (or (at form) n)]
        (cond
          (contains? untouched head) form
          (and (contains? prints head) n) (list* `printed n head (map #(rewrite % n) args))
          (contains? naming head) (list* head (first args) (map #(rewrite % n) (rest args)))
          :else (list* (rewrite head n)
                       (map #(if (and (contains? prints %) n) (list `partial `printed n %) (rewrite % n)) args))))
      (vector? form) (mapv #(rewrite % n) form)
      (map? form) (into {} (map (fn [[k v]] [(rewrite k n) (rewrite v n)]) form))
      :else form)
    form)))

(defn- parse [file]
  (try
    (edamame/parse-string-all (slurp file)
                              {:all true :location? (constantly true) :row-key :line :col-key :column
                               :auto-resolve {:current 'main}})
    (catch clojure.lang.ExceptionInfo _ nil)))

(defn run [file]
  (if-let [forms (parse file)]
    (binding [*ns* *ns* *file* file]
      (doseq [form forms]
        (eval (rewrite form))))
    ;; If the file can't be read, Babashka takes over this process and reads it again as it is,
    ;; so its error and the line in it are the same as without this.
    (process/exec "bb" "--classpath" "." file)))

(when (= *file* (System/getProperty "babashka.file"))
  (run (first *command-line-args*)))
