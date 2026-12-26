(ns main
  (:require [maze :refer :all]))

(move)
(if (can-move?)
  (turn-left)
  (turn-right))
(println "finished")
(System/exit 3)
