(ns maze
  (:require [interop]))

;; Each function is a macro, so that a call carries the line of the code that makes it.

(defmacro move []
  `(do (interop/exec "move" ~(:line (meta &form))) nil))

(defmacro turn-left []
  `(do (interop/exec "turn_left" ~(:line (meta &form))) nil))

(defmacro turn-right []
  `(do (interop/exec "turn_right" ~(:line (meta &form))) nil))

(defmacro can-move? []
  `(= "true" (interop/exec "can_move" ~(:line (meta &form)))))

(defmacro can-turn-left? []
  `(= "true" (interop/exec "can_turn_left" ~(:line (meta &form)))))

(defmacro can-turn-right? []
  `(= "true" (interop/exec "can_turn_right" ~(:line (meta &form)))))
