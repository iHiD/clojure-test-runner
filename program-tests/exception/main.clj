(ns main
  (:require [maze :refer :all]))

(defn steps-left [walked]
  (/ 10 walked))

(defn walk []
  (move)
  (steps-left 0))

(walk)
