(ns interop
  (:require [clojure.java.io :as io]
            [clojure.string :as str]))

(def ^:private calls (io/writer (System/getenv "INTEROP_CALLS")))
(def ^:private replies (io/reader (System/getenv "INTEROP_REPLIES")))

(defn exec [name line & args]
  (locking calls
    (.write calls (str (str/join "\t" (concat [name line] args)) "\n"))
    (.flush calls)
    (let [[status value] (str/split (or (.readLine replies) "") #"\t" 2)]
      (case status
        "ok" (or value "")
        "done" (System/exit 0)
        (System/exit 1)))))

(exec "program_started" 0)
