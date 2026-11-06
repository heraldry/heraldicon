(ns heraldicon.heraldry.charge.other.colour
  (:require
   [clojure.string :as str]
   [heraldicon.heraldry.charge.tincture-modifier :as tincture-modifier]
   [heraldicon.svg.core :as svg]
   [heraldicon.util.cache :as cache]
   [heraldicon.util.colour :as colour]
   [heraldicon.util.walk :as util.walk]))

(defn url? [colour]
  (str/starts-with? colour "url"))

(defn modifier [placeholder-colours colour]
  (tincture-modifier/modifier (get placeholder-colours colour)))

(defn qualifier [placeholder-colours colour]
  (tincture-modifier/qualifier (get placeholder-colours colour)))

(defn- colour-attribute? [v]
  (and (vector? v)
       (->> v first (get #{:stroke :fill :stop-color}))))

(defn- remove-colours [data remove?]
  (util.walk/postwalk #(if (and (colour-attribute? %)
                                (remove? (second %)))
                         [(first %) "none"]
                         %)
                      data))

(def remove-outlines
  (cache/memoize
   ::remove-outlines
   (fn remove-outlines [data placeholder-colours]
     (remove-colours data #(or (url? %)
                               (= (modifier placeholder-colours (colour/normalize %)) :outline))))))

(def remove-shading
  (cache/memoize
   ::remove-shading
   (fn remove-shading [data placeholder-colours]
     (remove-colours data #(or (url? %)
                               (#{:shadow :highlight} (modifier placeholder-colours (colour/normalize %))))))))

(def remove-layer-separator
  (cache/memoize
   ::remove-layer-separator
   (fn remove-layer-separator [data placeholder-colours]
     (remove-colours data #(= (modifier placeholder-colours (colour/normalize %)) :layer-separator)))))

;; TODO: the function here prevents efficient memoization, because the calling
;; context uses anonymous functions that use closures
(defn replace-colours [data function]
  (util.walk/postwalk #(if (and (colour-attribute? %)
                                (-> % second string?)
                                (-> % second (not= "none")))
                         (let [colour (second %)
                               new-colour (function colour)]
                           (if (= new-colour colour)
                             %
                             [(first %) new-colour]))
                         %)
                      data))

(defn highlight-colour [colour highlight-colours]
  (if (-> colour colour/normalize highlight-colours)
    (let [l (-> (colour/brightness colour)
                (/ 250)
                (* 200)
                (+ 50))]
      (colour/hex-colour 0 l 0))
    (colour/desaturate colour)))

(def set-layer-separator-opacity
  (cache/memoize
   ::set-layer-separator-opacity
   (fn set-layer-separator-opacity [data layer-separator-colours opacity]
     (if (seq layer-separator-colours)
       (let [layer-separator-colours (set layer-separator-colours)]
         (util.walk/postwalk (fn [v]
                               (if (map? v)
                                 (loop [v v
                                        [[attribute opacity-attribute] & rest] [[:stroke :stroke-opacity]
                                                                                [:fill :fill-opacity]
                                                                                [:stop-color :stop-opacity]]]
                                   (let [new-v (cond-> v
                                                 (some-> (get v attribute)
                                                         colour/normalize
                                                         layer-separator-colours) (->
                                                                                    (assoc opacity-attribute opacity)
                                                                                    (cond->
                                                                                      (:opacity v) (assoc :opacity opacity))))]
                                     (if (seq rest)
                                       (recur new-v rest)
                                       new-v)))
                                 v))
                             data))
       data))))

(defn colours-for-modifier [placeholder-colours kind]
  (->> placeholder-colours
       (keep (fn [[colour placeholder]]
               (when (= placeholder kind)
                 (colour/normalize colour))))
       set))

(def clean-charge-data
  (cache/memoize
   ::clean-charge-data
   ;; sanitized here too, for charges saved before the backend did it
   (fn clean-charge-data [data]
     (-> data svg/sanitize-charge-data svg/strip-clip-paths))))

;; drawn on top of the masked field: replaced and kept colours, everything else
;; in the outline colour, see the comment in render-ir
(def colour-charge
  (cache/memoize
   ::colour-charge
   (fn colour-charge [data placeholder-colours picks outline-colour]
     (replace-colours
      data
      (fn [colour]
        (let [kind (modifier placeholder-colours (colour/normalize colour))]
          (or (get picks kind)
              (if (= kind :keep)
                colour
                outline-colour))))))))

;; the colours the masks would show: the field's colour where the field shows
;; through, the tinctures and kept colours where the coloured charge shows, and
;; the outline colour where only the base layer shows; transparent outlines
;; aren't a colour, so they keep the masks
(def colour-charge-directly
  (cache/memoize
   ::colour-charge-directly
   (fn colour-charge-directly [data placeholder-colours picks outline-colour outline-mode field-colour]
     (replace-colours
      data
      (fn [colour]
        (if (url? colour)
          "none"
          (let [kind (modifier placeholder-colours (colour/normalize colour))]
            (cond
              (get picks kind) (get picks kind)
              (= kind :keep) colour
              (= kind :layer-separator) "none"
              (and (= kind :outline)
                   (not= outline-mode :primary)) outline-colour
              :else field-colour))))))))
