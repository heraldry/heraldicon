(ns heraldicon.heraldry.geometry.chevron
  (:require
   [heraldicon.math.vector :as v]))

(defn arm-diagonals [chevron-angle origin-point anchor-point]
  (let [direction (-> (v/sub anchor-point origin-point)
                      v/normal
                      (v/mul 50)
                      (v/rotate (- chevron-angle)))
        direction (if (-> direction :y neg?)
                    (v/mul-components direction (v/Vector. 1 -1))
                    direction)
        direction (if (-> direction :y Math/abs (< 5))
                    (v/add direction (v/Vector. 0 5))
                    direction)
        left (v/rotate direction chevron-angle)
        right (v/rotate (v/mul-components direction (v/Vector. 1 -1)) chevron-angle)]
    [left right]))

(defn mirror-point [chevron-angle center point]
  (-> point
      (v/sub center)
      (v/rotate (- chevron-angle))
      (v/mul-components (v/Vector. 1 -1))
      (v/rotate chevron-angle)
      (v/add center)))
