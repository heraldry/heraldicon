(ns heraldicon.heraldry.field.environment
  (:require
   [heraldicon.math.bounding-box :as bb]
   [heraldicon.math.vector :as v]))

(defn create
  ([bounding-box] (create bounding-box nil))

  ([{:keys [min-x max-x
            min-y max-y]
     :as bounding-box} points & {:keys [root?]}]
   (let [top-left (v/Vector. min-x min-y)
         top-right (v/Vector. max-x min-y)
         bottom-left (v/Vector. min-x max-y)
         bottom-right (v/Vector. max-x max-y)
         [width height] (bb/size bounding-box)
         top (v/avg top-left top-right)
         bottom (v/avg bottom-left bottom-right)
         ;; not actually center, but chosen such that bend lines at 45° run together in it
         ;; TODO: this needs to be fixed to work with sub-fields, especially those where
         ;; the fess point calculated like this isn't even included in the field
         ;; update: for now only the root environment gets the "smart" fess point, the others
         ;; just get the middle, even if that'll break saltire-like divisions
         center (v/avg top-left bottom-right)
         fess-at-45-deg (v/Vector. (:x top) (+ min-y (/ (- max-x min-x) 2)))
         fess (or (:fess points)
                  (if (and root?
                           (< (:y fess-at-45-deg) (:y center)))
                    fess-at-45-deg
                    center))
         left (v/Vector. min-x (:y fess))
         right (v/Vector. max-x (:y fess))
         honour (v/avg top fess)
         nombril (v/avg honour bottom)
         chief (v/avg top honour)
         base (v/avg bottom nombril)
         dexter (v/avg left (v/avg left fess))
         sinister (v/avg right (v/avg right fess))
         hoist (v/Vector. (min (+ min-x (/ (- max-y min-y) 2))
                               (:x center)) (:y center))
         fly (v/Vector. (max (- max-x (/ (- max-y min-y) 2))
                             (:x center)) (:y center))]
     {:bounding-box bounding-box
      :root? root?
      :width width
      :height height
      :points {:top-left top-left
               :top-right top-right
               :bottom-left bottom-left
               :bottom-right bottom-right
               :top top
               :bottom bottom
               :fess fess
               :left left
               :center center
               :right right
               :honour honour
               :nombril nombril
               :chief chief
               :base base
               :dexter dexter
               :sinister sinister
               :hoist hoist
               :fly fly}})))

(defn clamp-to-bounding-box
  "Clamp an environment's bounding box to `parent-bounding-box`.

  Some escutcheons (e.g. French modern, English) declare a custom bounding box
  that is tighter than their outline, because the outline has little
  nibs/notches that aren't real corner points. The partition shape stays the
  full outline (so those nibs render and dividing lines split them cleanly),
  but the subfield environments are derived from where the dividing lines meet
  that outline, so they'd otherwise stretch out to the nibs and throw off the
  fess point and charge placement.

  When the environment already fits inside the parent bounding box (the normal
  case) it is returned unchanged, so ordinary escutcheons are untouched."
  [{:keys [bounding-box]
    :as environment} parent-bounding-box]
  (let [clamped (bb/intersection bounding-box parent-bounding-box)]
    (if (= clamped bounding-box)
      environment
      (create clamped))))
