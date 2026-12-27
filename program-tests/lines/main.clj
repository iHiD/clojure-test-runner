(ns main
  (:require [maze :refer :all]))

(defn walk [steps]
  (dotimes [i steps]
    (move)
    (move))
  (let [moved (* steps 2)]
    moved))

(def total (walk 1))
(let [doubled (* total 2)
      label "done\there"]
  (turn-left))
(loop [n 0]
  (when (< n 2)
    (recur (inc n))))
