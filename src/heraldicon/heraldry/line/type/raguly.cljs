(ns heraldicon.heraldry.line.type.raguly)

(def pattern
  {:display-name :string.line.type/raguly
   :options [:eccentricity :height :size-reference :width :spacing :offset :mirrored? :flipped? :base-line]
   :function (fn [{:keys [eccentricity
                          height
                          width]}
                  _line-options]
               (let [half-width (/ width 2)
                     quarter-width (/ width 4)
                     height (* half-width height)
                     dx (-> width
                            (/ 2)
                            (* (-> eccentricity
                                   (* 0.7)
                                   (+ 0.3))))]
                 {:pattern ["l"
                            quarter-width 0
                            (- dx) (- height)
                            half-width 0
                            dx height
                            quarter-width 0]
                  :min (- height)
                  :max 0}))})
