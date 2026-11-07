(ns heraldicon.heraldry.layout
  (:require
   [heraldicon.context :as c]
   [heraldicon.interface :as interface]
   [heraldicon.math.vector :as v]))

(def fit-to-field-option
  {:type :option.type/boolean
   :default false
   :ui/label :string.option/fit-to-field?})

(defn- round-count [n]
  (max 1 (js/Math.round n)))

;; The counts and unstretched part size of a grid in a width x height area.
;; num-fields-x columns span x-scale * n + x-shift part widths, num-fields-y
;; rows span y-scale * n part heights. A nil count follows from the other one
;; via the parts' aspect-ratio (height / width), and fit-to-field? rounds it,
;; so the parts fill the area exactly.
(defn grid-size [width height {:keys [num-fields-x num-fields-y fit-to-field?]}
                 {:keys [aspect-ratio x-scale x-shift y-scale]
                  :or {x-scale 1
                       x-shift 0
                       y-scale 1}}]
  (let [part-width-for #(/ width (+ (* x-scale %) x-shift))
        part-height-for #(/ height y-scale %)]
    (if num-fields-x
      (let [part-width (part-width-for num-fields-x)
            num-fields-y (or num-fields-y
                             (cond-> (/ height y-scale (* part-width aspect-ratio))
                               fit-to-field? round-count))]
        {:num-fields-x num-fields-x
         :num-fields-y num-fields-y
         :part-width part-width
         :part-height (part-height-for num-fields-y)})
      (let [part-height (part-height-for num-fields-y)
            num-fields-x (cond-> (-> width
                                     (/ (/ part-height aspect-ratio))
                                     (- x-shift)
                                     (/ x-scale))
                           fit-to-field? round-count)]
        {:num-fields-x num-fields-x
         :num-fields-y num-fields-y
         :part-width (part-width-for num-fields-x)
         :part-height part-height}))))

;; Lays out a grid of parts in the environment, see grid-size. With both
;; counts on auto, num-fields-x takes its default. Stretch and offset apply
;; to the result.
(defn grid [context {:keys [width height points]} shape]
  (let [layout-context (c/++ context :layout)
        get-value #(interface/get-sanitized-data (c/++ layout-context %))
        x-given? (some? (interface/get-raw-data (c/++ layout-context :num-fields-x)))
        y-given? (some? (interface/get-raw-data (c/++ layout-context :num-fields-y)))
        default-num-fields-x (:default (interface/get-options (c/++ layout-context :num-fields-x)))
        fit? (get-value :fit-to-field?)
        size-for (fn [num-fields-x num-fields-y]
                   (grid-size width height
                              {:num-fields-x (or num-fields-x
                                                 (when-not num-fields-y
                                                   default-num-fields-x))
                               :num-fields-y num-fields-y
                               :fit-to-field? fit?}
                              shape))
        given-x (when x-given?
                  (get-value :num-fields-x))
        given-y (when y-given?
                  (get-value :num-fields-y))
        {:keys [num-fields-x num-fields-y]
         unstretched-part-width :part-width
         unstretched-part-height :part-height} (size-for given-x given-y)
        offset-x (get-value :offset-x)
        offset-y (get-value :offset-y)
        stretch-x (get-value :stretch-x)
        stretch-y (get-value :stretch-y)
        part-width (* unstretched-part-width stretch-x)
        part-height (* unstretched-part-height stretch-y)
        middle-x (/ width 2)
        middle-y (/ height 2)
        shift-x (- middle-x
                   (* middle-x stretch-x))
        shift-y (- middle-y
                   (* middle-y stretch-y))]
    {:start (v/add (:top-left points)
                   (v/Vector. (+ (* part-width offset-x) shift-x)
                              (+ (* part-height offset-y) shift-y)))
     :num-fields-x num-fields-x
     :num-fields-y num-fields-y
     :auto-num-fields-x (:num-fields-x (size-for nil given-y))
     :auto-num-fields-y (:num-fields-y (size-for given-x nil))
     :part-width part-width
     :part-height part-height}))

;; The count the grid would use with that count on auto and the other one as
;; it is. The context is the option's, two levels below the field or semy.
(defmethod interface/auto-value ::num-fields-x [_ context]
  (:auto-num-fields-x (interface/get-properties (c/-- context 2))))

(defmethod interface/auto-value ::num-fields-y [_ context]
  (:auto-num-fields-y (interface/get-properties (c/-- context 2))))
