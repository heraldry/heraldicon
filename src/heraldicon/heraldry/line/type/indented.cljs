(ns heraldicon.heraldry.line.type.indented)

(def pattern
  {:display-name :string.line.type/indented
   :options [:height :size-reference :width :offset :flipped? :base-line]
   :option-overrides {[:width :default] 20}
   :function (fn [{:keys [height
                          width]}
                  _line-options]
               (let [quarter-width (/ width 4)
                     height (* quarter-width height)]
                 {:pattern ["l"
                            quarter-width (- height)
                            quarter-width height
                            quarter-width (- height)
                            quarter-width height]
                  :min (- height)
                  :max 0}))})
