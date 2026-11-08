(ns heraldicon.svg.colourized-fills
  "The charge editor's colourize mode gives elements of a charge's EDN data fills
  that its SVG doesn't have. Processing the SVG again has to carry them over."
  (:require
   [clojure.string :as str]
   [heraldicon.util.colour :as colour]))

(def ^:private drawing-elements
  #{"path" "circle" "ellipse" "rect" "polygon" "polyline" "line" "use" "text" "image"})

(defn- element? [node]
  (and (vector? node)
       (keyword? (first node))))

(defn- element-parts [node]
  (let [attrs (when (map? (second node))
                (second node))]
    {:tag (-> (name (first node))
              str/lower-case
              (str/replace #"^[^:]*:" ""))
     :attrs attrs
     :children (if attrs
                 (drop 2 node)
                 (rest node))}))

(defn- drawing-leaves
  "The drawing elements in document order, each with the fill it inherits if it has
  none of its own. Masks don't count, uploads strip them now."
  [data]
  (letfn [(leaves [node inherited-fill]
            (cond
              (element? node) (let [{:keys [tag attrs children]} (element-parts node)
                                    fill (or (:fill attrs) inherited-fill)]
                                (cond
                                  (= tag "mask") []
                                  (drawing-elements tag) [{:tag tag
                                                           :attrs attrs
                                                           :fill fill}]
                                  :else (mapcat #(leaves % fill) children)))
              (seq? node) (mapcat #(leaves % inherited-fill) node)
              :else []))]
    (vec (map-indexed #(assoc %2 :index %1) (leaves data nil)))))

(defn- set-leaf-fills
  "Sets the fill of the drawing leaves at the indices in fills, counted like
  drawing-leaves does."
  [data fills]
  (let [index (atom -1)]
    (letfn [(update-node [node]
              (cond
                (element? node) (let [{:keys [tag attrs children]} (element-parts node)]
                                  (cond
                                    (= tag "mask") node
                                    (drawing-elements tag) (if-let [fill (get fills (swap! index inc))]
                                                             (into [(first node) (assoc attrs :fill fill)] children)
                                                             node)
                                    :else (into (if attrs
                                                  [(first node) attrs]
                                                  [(first node)])
                                                (map update-node)
                                                children)))
                (seq? node) (doall (map update-node node))
                :else node))]
      (update-node data))))

(defn- subpath-count [{:keys [tag attrs]}]
  (if (= tag "path")
    (max 1 (count (re-seq #"[Mm]" (:d attrs ""))))
    1))

(defn- start-point [{:keys [tag attrs]}]
  (when (= tag "path")
    (some->> (:d attrs)
             (re-seq #"-?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?")
             (take 2)
             (map js/parseFloat))))

(defn- same-attributes? [old-leaf new-leaf]
  (and (= (:tag old-leaf) (:tag new-leaf))
       (= (dissoc (:attrs old-leaf) :d :fill :id :style)
          (dissoc (:attrs new-leaf) :d :fill :id :style))))

(defn- same-start? [old-leaf new-leaf]
  (let [old-start (start-point old-leaf)
        new-start (start-point new-leaf)]
    (or (not old-start)
        (not new-start)
        (every? #(<= (js/Math.abs %) 0.01) (map - old-start new-start)))))

(defn- take-merged
  "The consecutive new leaves that an old path merged, if they add up to its subpaths."
  [old-leaf new-leaves]
  (let [subpaths (subpath-count old-leaf)]
    (loop [taken []
           [new-leaf :as remaining] new-leaves
           total 0]
      (cond
        (= total subpaths) taken
        (or (> total subpaths)
            (not new-leaf)
            (not (same-attributes? old-leaf new-leaf))
            (and (seq taken)
                 (not= (:fill new-leaf) (:fill (first taken))))) nil
        :else (recur (conj taken new-leaf)
                     (rest remaining)
                     (+ total (subpath-count new-leaf)))))))

(defn- align-leaves
  "Pairs every old leaf with the new leaves it was made from, or returns nil if
  the two don't correspond. Older uploads had svgo merge paths with the same
  attributes, so an old path can stand for several consecutive new ones."
  [old-leaves new-leaves]
  (loop [[old-leaf & more-old] old-leaves
         new-leaves new-leaves
         pairs []]
    (if-not old-leaf
      (when (empty? new-leaves)
        pairs)
      (when-let [taken (and (seq new-leaves)
                            (same-start? old-leaf (first new-leaves))
                            (take-merged old-leaf new-leaves))]
        (recur more-old
               (drop (count taken) new-leaves)
               (conj pairs [old-leaf taken]))))))

(defn transfer
  "Gives the elements of new-data the fills among `colours` that the matching
  elements of old-data have, their own or inherited. Returns {:data :transferred},
  nil if the elements don't match."
  [old-data new-data colours]
  (when-let [pairs (align-leaves (drawing-leaves old-data) (drawing-leaves new-data))]
    (let [fills (into {}
                      (mapcat (fn [[old-leaf new-leaves]]
                                (let [fill (some-> (:fill old-leaf) colour/normalize)]
                                  (when (contains? colours fill)
                                    (map (fn [new-leaf]
                                           [(:index new-leaf) fill])
                                         new-leaves)))))
                      pairs)]
      {:data (set-leaf-fills new-data fills)
       :transferred (set (vals fills))})))
