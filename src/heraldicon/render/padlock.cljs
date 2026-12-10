(ns heraldicon.render.padlock)

;; drawn instead of entities the viewer may not load, i.e. private charges and
;; arms of other users; both colours are kept, so tinctures don't apply to the
;; charge and it can't be mistaken for a heraldic padlock

(def ^:private fill-colour
  "#9a9a9a")

(def ^:private line-colour
  "#444444")

(def ^:private width
  100)

(def ^:private height
  130)

(def ^:private shackle
  "M22,62 V40 A28,28 0 0 1 78,40 V62 H64 V40 A14,14 0 0 0 36,40 V62 Z")

(def ^:private body
  "M16,58 H84 A8,8 0 0 1 92,66 V118 A8,8 0 0 1 84,126 H16 A8,8 0 0 1 8,118 V66 A8,8 0 0 1 16,58 Z")

(def ^:private keyhole
  "M42,84 A8,8 0 1 1 58,84 L54,90 V106 H46 V90 Z")

(def ^:private shape
  [:g {}
   [:path {:d shackle
           :fill fill-colour
           :stroke line-colour
           :stroke-width 3}]
   [:path {:d body
           :fill fill-colour
           :stroke line-colour
           :stroke-width 3}]
   [:path {:d keyhole
           :fill line-colour}]])

(def ^:private charge-size
  250)

;; the charge is fitted by its square canvas, without shapes, with the padlock
;; small in its middle, a tall padlock fitted to the space of a wide charge
;; would be huge
(def charge-entity
  {:type :heraldicon.entity.type/charge
   :data {:colours {fill-colour :keep
                    line-colour :keep}
          :edn-data {:width charge-size
                     :height charge-size
                     :shapes []
                     :data [:g {:transform (str "translate(" (/ (- charge-size width) 2)
                                                "," (/ (- charge-size height) 2) ")")}
                            shape]}}})

(defn badge
  "The padlock centred in a box of the given size, a third as wide."
  [box-width box-height]
  (let [scale (/ box-width 3 width)]
    [:g {:transform (str "translate(" (/ (- box-width (* width scale)) 2)
                         "," (/ (- box-height (* height scale)) 2) ")"
                         " scale(" scale ")")}
     shape]))

(defn inaccessible?
  "Whether loading an entity failed because it doesn't exist or the viewer may
  not see it."
  [{:keys [status error]}]
  (and (= status :error)
       (or (= (ex-cause error) :entity-not-found)
           ;; withheld content, as the API reports it
           (= (:type (ex-data error)) :client-entity-withheld))))
