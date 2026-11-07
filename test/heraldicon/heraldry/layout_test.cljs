(ns heraldicon.heraldry.layout-test
  (:require
   [cljs.test :refer-macros [are deftest]]
   [heraldicon.heraldry.layout :as layout]))

(defn- rounded [m]
  (update-vals m #(/ (js/Math.round (* % 1000)) 1000)))

(deftest grid-size
  (are [counts shape expected]
       (= (rounded (layout/grid-size 100 120 counts shape)) expected)

    ;; y follows x, parts square
    {:num-fields-x 6} {:aspect-ratio 1}
    {:num-fields-x 6 :num-fields-y 7.2 :part-width 16.667 :part-height 16.667}

    ;; fitted, the parts stretch to whole rows
    {:num-fields-x 6 :fit-to-field? true} {:aspect-ratio 1}
    {:num-fields-x 6 :num-fields-y 7 :part-width 16.667 :part-height 17.143}

    ;; x follows y
    {:num-fields-y 7} {:aspect-ratio 1}
    {:num-fields-x 5.833 :num-fields-y 7 :part-width 17.143 :part-height 17.143}

    {:num-fields-y 7 :fit-to-field? true} {:aspect-ratio 1}
    {:num-fields-x 6 :num-fields-y 7 :part-width 16.667 :part-height 17.143}

    ;; both given, fitting changes nothing
    {:num-fields-x 4 :num-fields-y 5 :fit-to-field? true} {:aspect-ratio 1}
    {:num-fields-x 4 :num-fields-y 5 :part-width 25 :part-height 24}

    ;; a fitted count is at least 1
    {:num-fields-y 20 :fit-to-field? true} {:aspect-ratio 0.01}
    {:num-fields-x 1 :num-fields-y 20 :part-width 100 :part-height 6}

    ;; potenty: n columns span n - 1/4 parts
    {:num-fields-x 6} {:aspect-ratio 0.5 :x-shift -0.25}
    {:num-fields-x 6 :num-fields-y 13.8 :part-width 17.391 :part-height 8.696}

    {:num-fields-y 13.8} {:aspect-ratio 0.5 :x-shift -0.25}
    {:num-fields-x 6 :num-fields-y 13.8 :part-width 17.391 :part-height 8.696}

    ;; endente: n rows span n/2 parts
    {:num-fields-x 4 :fit-to-field? true} {:aspect-ratio 2 :y-scale 0.5}
    {:num-fields-x 4 :num-fields-y 5 :part-width 25 :part-height 48}))
