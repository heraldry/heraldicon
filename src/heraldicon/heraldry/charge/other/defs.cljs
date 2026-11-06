(ns heraldicon.heraldry.charge.other.defs
  (:require
   [clojure.string :as str]
   [heraldicon.heraldry.charge.other.colour :as other.colour]
   [heraldicon.heraldry.charge.tincture-modifier :as tincture-modifier]
   [heraldicon.svg.core :as svg]
   [heraldicon.util.cache :as cache]
   [heraldicon.util.colour :as colour]))

(defn- get-replacement [kind provided-placeholder-colours]
  (let [replacement (get provided-placeholder-colours kind)]
    (when-not (or (nil? replacement)
                  (= replacement :none))
      replacement)))

(defn- layer-separator-mask-colour [hide-lower-layer?]
  (if hide-lower-layer?
    "#000"
    "none"))

(def ^:private make-mask
  (cache/memoize
   ::make-mask
   (fn make-mask [data placeholder-colours provided-placeholder-colours
                  outline-mode hide-lower-layer?]
     (let [mask (other.colour/replace-colours
                 data
                 (fn [colour]
                   (if (other.colour/url? colour)
                     "none"
                     (let [kind (other.colour/modifier placeholder-colours (colour/normalize colour))
                           replacement (get-replacement kind provided-placeholder-colours)]
                       (cond
                         (or (= kind :keep)
                             (and (= outline-mode :remove)
                                  (= kind :outline))
                             replacement) "#fff"
                         (= kind :layer-separator) (layer-separator-mask-colour hide-lower-layer?)
                         :else "#000")))))
           mask-base (other.colour/replace-colours
                      data
                      (fn [colour]
                        (if (other.colour/url? colour)
                          "none"
                          (let [kind (other.colour/modifier placeholder-colours (colour/normalize colour))]
                            (if (= kind :layer-separator)
                              (layer-separator-mask-colour hide-lower-layer?)
                              "#fff")))))
           mask-inverted (other.colour/replace-colours
                          data
                          (fn [colour]
                            (if (other.colour/url? colour)
                              "none"
                              (let [kind (other.colour/modifier placeholder-colours (colour/normalize colour))
                                    replacement (get-replacement kind provided-placeholder-colours)]
                                (cond
                                  (or (= kind :keep)
                                      (and (not= outline-mode :primary)
                                           (= kind :outline))
                                      replacement) "#000"
                                  (= kind :layer-separator) (layer-separator-mask-colour hide-lower-layer?)
                                  :else "#fff")))))]
       [mask mask-inverted mask-base]))))

(defn- def-id
  "An id for a memoized def. It counts in the cache store, which lives as long as
  the memoized defs do; uid/current-id is reset per render and could hand out an
  id a cached def already uses."
  [prefix]
  (str prefix "-" (::def-count (swap! cache/store update ::def-count (fnil inc 0)))))

(defn- mask-def [prefix content]
  (let [id (def-id prefix)]
    {:id id
     :content (svg/make-unique-ids content id)}))

;; ids and content are memoized together on the inputs, so identical masks share
;; their id, and an id can never refer to different content
(def masks
  (cache/memoize
   ::masks
   (fn masks [data placeholder-colours provided-placeholder-colours
              outline-mode hide-lower-layer?]
     (let [[mask mask-inverted mask-base] (make-mask data placeholder-colours provided-placeholder-colours
                                                     outline-mode hide-lower-layer?)]
       {:mask (mask-def "charge-mask" mask)
        :mask-inverted (mask-def "charge-mask-inverted" mask-inverted)
        :mask-base (mask-def "charge-mask-base" mask-base)}))))

;; where the parts of the given kinds show, so a pattern can be drawn there in
;; the field's frame; a pattern filling the parts directly would follow the
;; charge's transform and any transforms inside the charge's SVG
(def pattern-mask
  (cache/memoize
   ::pattern-mask
   (fn pattern-mask [data placeholder-colours kinds hide-lower-layer?]
     (mask-def "charge-pattern-mask"
               (other.colour/replace-colours
                data
                (fn [colour]
                  (if (other.colour/url? colour)
                    "none"
                    (let [kind (other.colour/modifier placeholder-colours (colour/normalize colour))]
                      (cond
                        (kinds kind) "#fff"
                        (and (= kind :layer-separator)
                             (not hide-lower-layer?)) "none"
                        :else "#000")))))))))

(defn- shading-mask-colour [placeholder-colours layer-separator-colour]
  (fn [colour]
    (if (other.colour/url? colour)
      "none"
      (case (other.colour/modifier placeholder-colours (colour/normalize colour))
        :outline "#000000"
        :shadow "none"
        :highlight "none"
        :layer-separator layer-separator-colour
        "#ffffff"))))

(defn- shading-colour [kind placeholder-colours layer-separator-colour]
  (let [[own-kind other-kind qualifiers] (case kind
                                           :shadow [:shadow :highlight tincture-modifier/shadow-qualifiers]
                                           :highlight [:highlight :shadow tincture-modifier/highlight-qualifiers])]
    (fn [colour]
      (if (other.colour/url? colour)
        colour
        (let [colour-lower (colour/normalize colour)
              modifier (other.colour/modifier placeholder-colours colour-lower)
              specific (qualifiers (other.colour/qualifier placeholder-colours colour-lower))]
          (cond
            specific specific
            (= modifier own-kind) "#ffffff"
            (= modifier other-kind) "none"
            (= modifier :layer-separator) layer-separator-colour
            :else "#000000"))))))

(def ^:private shading-helper-mask
  (cache/memoize
   ::shading-helper-mask
   (fn shading-helper-mask [charge-without-shading placeholder-colours layer-separator-colour]
     (mask-def "charge-shading-helper"
               (other.colour/replace-colours charge-without-shading
                                             (shading-mask-colour placeholder-colours layer-separator-colour))))))

;; the helper keeps shading off outlines; it doesn't depend on the kind, so shadow and
;; highlight share it
(def shading-mask
  (cache/memoize
   ::shading-mask
   (fn shading-mask [kind charge-without-shading charge placeholder-colours layer-separator-colour]
     (let [id (def-id (str "charge-" (name kind)))
           helper (shading-helper-mask charge-without-shading placeholder-colours layer-separator-colour)]
       {:id id
        :helper helper
        :content [:g {:mask (str "url(#" (:id helper) ")")}
                  (-> charge
                      (other.colour/replace-colours (shading-colour kind placeholder-colours layer-separator-colour))
                      (svg/make-unique-ids id))]}))))

(def clip-path
  (cache/memoize
   ::clip-path
   (fn clip-path [charge-shapes base-width base-height]
     {:id (def-id "charge-clip")
      :content (if (empty? charge-shapes)
                 [:rect {:x 0
                         :y 0
                         :width base-width
                         :height base-height}]
                 (for [path charge-shapes]
                   ^{:key path}
                   [:path {:d (str/join " " path)}]))})))
