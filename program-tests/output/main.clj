(ns main
  (:require [maze :refer :all]))

(defn step []
  (move)
  (println "moved"))

(println "Starting")
(step)
(print "a\t") (println "b\\c")
(run! print ["r" "r"])
(printf "%d moves" 3)
(def quiet (with-out-str (println "hidden")))
