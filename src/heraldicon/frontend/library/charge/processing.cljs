(ns heraldicon.frontend.library.charge.processing
  "Turns an uploaded charge SVG into the charge's EDN data and measures its size
  and outline."
  (:require
   [cljs.core.async :refer [go]]
   [cljs.core.async.interop :refer-macros [<p!]]
   [cljs.reader :as reader]
   [clojure.set :as set]
   [clojure.string :as str]
   [com.wsscode.async.async-cljs :refer [<? go-catch]]
   [heraldicon.frontend.canvas :as canvas]
   [heraldicon.heraldry.charge.other.colour :as other.colour]
   [heraldicon.math.bounding-box :as bb]
   [heraldicon.math.vector :as v]
   [heraldicon.svg.colourized-fills :as colourized-fills]
   [heraldicon.svg.core :as svg]
   [heraldicon.util.colour :as colour]
   [hickory.core :as hickory]))

(defn- find-colours [data & {:keys [attributes]
                             :or {attributes #{:fill :stroke :stop-color}}}]
  (->> data
       (tree-seq #(or (map? %)
                      (vector? %)
                      (seq? %)) seq)
       (filter #(and (vector? %)
                     (-> % count (= 2))
                     (attributes (first %))))
       (map second)
       (filter #(and (string? %)
                     (not= % "none")
                     (-> % (str/starts-with? "url") not)))
       (map str/lower-case)
       (map colour/normalize)
       (map str/lower-case)
       (filter #(re-matches #"^#[a-f0-9]{6}$" %))
       set))

(defn- parse-number-with-unit [s]
  (when s
    (let [[_ num unit] (re-matches #"(?i)^ *([0-9e.]*) *([a-z%]*)$" s)
          value (if (-> num count (= 0))
                  0
                  (js/parseFloat num))
          factor (case (str/lower-case unit)
                   "px" 1
                   "in" 96
                   "cm" 37.795
                   "mm" 3.7795
                   "pt" 1.3333
                   "pc" 16
                   "%" 1
                   1)]
      (* value factor))))

(defn- parse-width-height-from-viewbox [s]
  (when s
    (let [[_ x0 y0 x1 y1] (re-matches #"(?i)^ *(-?[0-9e.]*) *(-?[0-9e.]*) *(-?[0-9e.]*) *(-?[0-9e.]*)$" s)
          x0 (if (-> x0 count (= 0))
               0
               (js/parseFloat x0))
          y0 (if (-> y0 count (= 0))
               0
               (js/parseFloat y0))
          x1 (if (-> x1 count (= 0))
               0
               (js/parseFloat x1))
          y1 (if (-> y1 count (= 0))
               0
               (js/parseFloat y1))]
      (if (and x0 y0 y0 y1)
        [x0 y0 x1 y1]
        [nil nil nil nil]))))

(defn update-colours-map [charge-data]
  (let [existing-colours (:colours charge-data)
        colours (into {}
                      (map (fn [c]
                             [c :keep]))
                      (find-colours (-> charge-data :edn-data :data)))]
    (assoc charge-data
           :colours
           (merge colours
                  (select-keys existing-colours
                               (set/intersection
                                (-> colours
                                    keys
                                    set)
                                (-> existing-colours
                                    keys
                                    set)))))))

(defn- remove-invisible-colours [svg-data placeholder-colours]
  (if (empty? placeholder-colours)
    svg-data
    (-> svg-data
        (other.colour/remove-layer-separator placeholder-colours)
        (other.colour/remove-shading placeholder-colours))))

(defn- determine-charge-boundaries [svg-data colours]
  (go-catch
   (let [width (parse-number-with-unit (get-in svg-data [1 :width]))
         height (parse-number-with-unit (get-in svg-data [1 :height]))
         svg-data (remove-invisible-colours svg-data colours)
         [shift-x shift-y
          width height
          from-viewbox?] (let [[viewbox-x viewbox-y
                                viewbox-width viewbox-height] (parse-width-height-from-viewbox
                                                               (or (get-in svg-data [1 :viewbox])
                                                                   (get-in svg-data [1 :viewBox])))]
                           (if (and viewbox-width viewbox-height)
                             [viewbox-x viewbox-y viewbox-width viewbox-height true]
                             [0 0 width height false]))
         edn-data (assoc svg-data
                         0 :g
                         1 nil)
         naive-bounding-box (bb/from-vector-and-size
                             (v/Vector. shift-x shift-y)
                             width height)
         {:keys [bounding-box
                 shapes]} (<? (canvas/svg-shapes-and-bounding-box edn-data naive-bounding-box))]
     {:bounding-box (if (or (not from-viewbox?)
                            (< (bb/width bounding-box) width)
                            (< (bb/height bounding-box) height))
                      bounding-box
                      naive-bounding-box)
      :shapes shapes})))

(def ^:private import-svgo
  ;; svgo's browser build is an ES module outside the bundle, the browser imports it only once;
  ;; Closure can't compile a dynamic import(), so the function is created at runtime
  (js/Function. "return import(\"/js/svgo.browser.js\")"))

(defn- svgo-optimize [data]
  (-> (import-svgo)
      (.then (fn [^js svgo]
               (.optimize svgo
                          data
                          (clj->js
                           {:plugins [{:name "preset-default"
                                       :params {:overrides {:removeUnknownsAndDefaults false
                                                            :removeHiddenElems false
                                                            :convertPathData false
                                                            :mergePaths false}}}
                                      "removeScripts"]}))))))

(defn- parse-svg [raw-svg-data]
  (go-catch
   (-> raw-svg-data
       (svg/optimize (fn [data]
                       (go-catch
                        (<p! (svgo-optimize data)))))
       <?
       hickory/parse-fragment
       first
       hickory/as-hiccup
       svg/fix-string-style-values
       svg/process-style-blocks
       svg/strip-unnecessary-parts
       svg/fix-attribute-and-tag-names
       svg/remove-namespaced-elements
       ;; the boundaries should match what the charge looks like once saved
       svg/sanitize-charge-data)))

;; measuring before every save needs the SVG's root attributes, the editor
;; keeps one SVG at a time
(def ^:private last-parsed-svg
  (atom nil))

(defn- parse-svg-cached [raw-svg-data]
  (go-catch
   (let [{:keys [raw parsed]} @last-parsed-svg]
     (if (= raw raw-svg-data)
       parsed
       (let [parsed (<? (parse-svg raw-svg-data))]
         (reset! last-parsed-svg {:raw raw-svg-data
                                  :parsed parsed})
         parsed)))))

(defn- measure
  "Measures the charge without the colours that aren't drawn, e.g. shading, and
  moves it to the origin."
  [parsed-svg-data colours]
  (go-catch
   (let [{:keys [bounding-box
                 shapes]} (<? (determine-charge-boundaries parsed-svg-data colours))
         {shift-x :x
          shift-y :y} (bb/top-left bounding-box)]
     {:data (-> parsed-svg-data
                (assoc 0 :g
                       1 nil)
                svg/fix-stroke-and-fill
                (assoc-in [1 :transform]
                          (str "translate(" (- shift-x) "," (- shift-y) ")"))
                svg/add-ids)
      :bounding-box bounding-box
      :shapes shapes})))

(defn- children [data]
  (if (map? (second data))
    (drop 2 data)
    (rest data)))

(defn process-svg
  "Processes an uploaded SVG. With the charge's current EDN data the colourized
  fills are carried over: :transferred holds their colours, :untransferred those
  that couldn't be."
  [raw-svg-data colours & {:keys [current-data]}]
  (go-catch
   (let [parsed-svg-data (<? (parse-svg-cached raw-svg-data))
         colourized (when current-data
                      ;; colourize only sets fills; the root's default fill isn't in the SVG either
                      (set/difference (find-colours current-data :attributes #{:fill})
                                      (find-colours parsed-svg-data)
                                      #{"#000000"}))
         {:keys [data transferred]} (when (seq colourized)
                                      (colourized-fills/transfer current-data parsed-svg-data colourized))]
     (assoc (<? (measure (or data parsed-svg-data) colours))
            :transferred (set transferred)
            :untransferred (set/difference colourized transferred)))))

(defn measure-charge-data
  "Measures the charge's current EDN data again, e.g. after colours changed
  whether they're drawn. The SVG provides the area to measure in."
  [raw-svg-data colours current-data]
  (go-catch
   (let [[tag attrs] (<? (parse-svg-cached raw-svg-data))]
     (<? (measure (into [tag attrs] (children current-data)) colours)))))

(defn ^:export reprocess-charge-svg
  "Processes a charge's stored SVG like an upload, for the backend's charge
  migrations, which call it in headless Chrome. The colourized fills of the stored
  EDN data are carried over. Resolves to the :edn-data and :colours that saving
  the charge would store, and the :transferred and :untransferred colourized
  colours, as an EDN string."
  [raw-svg-data colours-edn edn-data-edn]
  (js/Promise.
   (fn [resolve reject]
     (go
       (try
         (let [colours (reader/read-string colours-edn)
               {:keys [data bounding-box shapes
                       transferred untransferred]} (<? (process-svg raw-svg-data colours
                                                                    :current-data (:data (reader/read-string edn-data-edn))))]
           (resolve (pr-str (assoc (update-colours-map
                                    {:colours colours
                                     :edn-data {:data (svg/strip-ids data)
                                                :width (bb/width bounding-box)
                                                :height (bb/height bounding-box)
                                                :shapes shapes}})
                                   :transferred transferred
                                   :untransferred untransferred))))
         (catch :default e
           (reject e)))))))
