(ns heraldicon.heraldry.position-test
  (:require
   [cljs.test :refer-macros [are deftest]]
   [heraldicon.heraldry.position :as position]
   [heraldicon.math.vector :as v]))

(def ^:private environment
  {:width 100
   :height 60
   :points {:top (v/Vector. 50 0)
            :fess (v/Vector. 50 30)}})

(deftest anchor-and-orientation
  (are [alignment width expected]
       (= (-> (position/calculate-anchor-and-orientation environment
                                                         {:point :top :alignment alignment}
                                                         {:point :fess}
                                                         width
                                                         90)
              (update-vals (fn [{:keys [x y]}]
                             [(Math/round x) (Math/round y)])))
          expected)

    ;; the edge runs along the tangent from the anchor's circle to the orientation point
    :left 40 {:real-anchor [35 13] :real-orientation [50 30]}

    ;; the anchor's circle contains the orientation point, so there's no tangent
    :left 80 {:real-anchor [50 0] :real-orientation [50 30]}
    :right 80 {:real-anchor [50 0] :real-orientation [50 30]}))
