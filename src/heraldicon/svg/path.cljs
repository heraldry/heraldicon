(ns heraldicon.svg.path
  (:refer-clojure :exclude [reverse])
  (:require
   ["paper" :as paper]
   ["paperjs-offset" :refer [PaperOffset]]
   [clojure.string :as str]
   [heraldicon.math.curve.catmullrom :as catmullrom]
   [heraldicon.math.vector :as v]
   [heraldicon.util.cache :as cache]
   [taoensso.timbre :as log]))

(defn stitch [path]
  ;; TODO: this can be improved, it already broke some things and caused unexpected behaviour,
  ;; because the 'e' was not part of the pattern
  (str/replace path #"^M[ ]*-?[0-9.e]+[, ] *-?[0-9.e]+" ""))

(defn make-path [v]
  (cond
    (string? v) v
    (and (map? v)
         (:x v)
         (:y v)) (v/->str v)
    (sequential? v) (str/join " " (map make-path v))
    :else (str v)))

(defn parse-path [path]
  (paper/Path. path))

(defn closed?
  "True when the path data forms an explicitly closed loop (carries a `z`, which
  Paper surfaces as `.closed`). Shrink/offset/escutcheon shapes are closed; open
  line segments are not."
  [path]
  (boolean (.-closed ^js/Object (parse-path path))))

(defn translate
  ([path {:keys [x y]}]
   (.translate path x y))
  ([path dx dy]
   (.translate path dx dy)))

(defn scale [path sx sy & {:keys [center]
                           :or {center v/zero}}]
  (.scale path sx sy (when center
                       (paper/Point. (:x center) (:y center)))))

(defn rotate [path angle & {:keys [center]
                            :or {center v/zero}}]
  (.rotate path angle (when center
                        (paper/Point. (:x center) (:y center)))))

(defn reverse [path]
  (doto path .reverse))

(defn to-svg [^js/Object path & {:keys [relative?
                                        from-zero?]}]
  (cond-> (.-pathData path)
    (or relative?
        from-zero?) stitch
    from-zero? (->> (str "M0,0 "))))

(defn get-start-pos [^js/Object path]
  (let [path-data (.-pathData path)
        regex #"^M[ ]*(-?[0-9.e]+)[, ] *(-?[0-9.e]+).*"
        [_ x y] (re-matches regex path-data)]
    (v/Vector. (js/parseFloat x) (js/parseFloat y))))

(defn- move-to [p]
  (str "M" (v/->str p)))

(defn line-to [p]
  (str " l" (v/->str p) " "))

(defn bezier-to-relative [[p1 cp1 cp2 p2]]
  (str "c" (v/->str (v/sub cp1 p1)) "," (v/->str (v/sub cp2 p1)) "," (v/->str (v/sub p2 p1))))

(defn curve-to-relative [curve]
  (let [start (ffirst curve)
        parts (js/Array. (move-to start))]
    (doseq [[{x1 :x y1 :y} cp1 cp2 p2] curve]
      (.push parts (str "c"
                        (- (:x cp1) x1) "," (- (:y cp1) y1) ","
                        (- (:x cp2) x1) "," (- (:y cp2) y1) ","
                        (- (:x p2) x1) "," (- (:y p2) y1))))
    (.join parts "")))

(defn catmullrom-path
  "Build an SVG path string through `points` using catmull-rom. When the source
  contour is a closed loop, drop the trailing point that coincides with the
  start (the samplers repeat it at offset = length), spline the points as a
  periodic loop, and append `z`. The explicit close matters for stroked output
  (e.g. fimbriation), which would otherwise show end-caps at the seam."
  [points closed-loop?]
  (let [points (cond-> (vec points)
                 (and closed-loop?
                      (> (count points) 1)
                      (< (v/abs (v/sub (first points) (last points))) 1e-6)) pop)]
    (cond-> (-> points
                (catmullrom/catmullrom :closed? closed-loop?)
                curve-to-relative)
      closed-loop? (str "z"))))

(defn- points-with-offset [^js/Object path n start-offset]
  ;; Slow path: wrapping arc-length offset, used by round-corners/clockwise?.
  ;; Keeps the original getPointAt approach since it's not the squiggle hot path.
  (let [total-length (.-length path)
        n-dec (dec n)]
    (loop [i 0
           acc (transient [])]
      (if (< i n)
        (let [x (-> total-length (* i) (/ n-dec) (+ start-offset) (mod total-length))
              p (.getPointAt path x)]
          (recur (inc i)
                 (if p
                   (conj! acc (v/Vector. (.-x p) (.-y p)))
                   acc)))
        (persistent! acc)))))

(defn- points-uniform [^js/Object path n]
  ;; Fast path: no offset, uniform arc-length sampling.
  ;; Walks the curves array once with a single forward pointer to find which
  ;; curve each sample falls on, then calls curve.getTimeAt(within-curve-offset)
  ;; for the arc-length → t conversion on that curve alone. This avoids the
  ;; full-path linear scan that path.getPointAt does on every call (O(curves)
  ;; per sample), while producing bit-identical sample positions.
  (let [curves (.getCurves path)
        num-curves (.-length curves)
        ;; Collect per-curve lengths (Paper.js caches _length after first call).
        curve-lengths (js/Array. num-curves)
        total-length (loop [ci 0
                            total 0.0]
                       (if (< ci num-curves)
                         (let [cl ^js (.getLength (aget curves ci))]
                           (aset curve-lengths ci cl)
                           (recur (inc ci) (+ total cl)))
                         total))
        step (/ total-length (dec n))]
    ;; Single forward pass: advance ci (curve index) and si (sample index)
    ;; together. curve-end tracks the arc-length at the end of the current curve.
    (loop [ci 0
           curve-end (aget curve-lengths 0)
           si 0
           acc (transient [])]
      (cond
        (= si n)
        (persistent! acc)

        ;; Advance to the next curve when the current sample arc-offset has
        ;; passed the end of this curve (and it's not the last sample).
        (and (< ci (dec num-curves))
             (> (* si step) curve-end))
        (let [next-ci (inc ci)]
          (recur next-ci
                 (+ curve-end (aget curve-lengths next-ci))
                 si
                 acc))

        :else
        (let [curve (aget curves ci)
              cl (aget curve-lengths ci)
              curve-start (- curve-end cl)
              arc-offset (* si step)
              within-curve (- arc-offset curve-start)
              ;; getTimeAt converts arc-length offset within this curve to the
              ;; bezier t parameter using Newton's method — same as getPointAt
              ;; does internally, but scoped to just this curve, not the whole path.
              t (if (< cl 1e-10)
                  0.0
                  (min 1.0 (max 0.0 ^js (.getTimeAt curve within-curve))))
              p ^js (.getPointAtTime curve t)]
          (recur ci curve-end (inc si) (conj! acc (v/Vector. (.-x p) (.-y p)))))))))

(defn points [^js/Object path n & {:keys [start-offset]}]
  (let [total-length (.-length path)
        n (if (= n :length)
            (-> total-length
                Math/floor
                inc)
            n)]
    (cond
      ;; an empty path or a lone moveto, e.g. a shape shrunk away entirely
      (zero? (.-length (.getCurves path))) []
      start-offset (points-with-offset path n start-offset)
      (> n 1) (points-uniform path n)
      :else (let [p (.getPointAt path 0)]
              (if p [(v/Vector. (.-x p) (.-y p))] [])))))

(defn length [path]
  (.-length path))

(def sample-path
  (cache/memoize
   ::sample-path
   (fn sample-path [path & {:keys [start-offset
                                   precision
                                   num-points]}]
     (let [parsed-path (parse-path path)
           full-length (length parsed-path)
           n (or num-points
                 (-> full-length
                     (/ precision)
                     Math/floor))]
       (points parsed-path n :start-offset start-offset)))))

(def ^:private simplify-path
  (cache/memoize
   ::simplify-path
   (fn simplify-path [path smoothing]
     (catmullrom-path (sample-path path :precision smoothing)
                      (closed? path)))))

(defn clockwise? [path]
  (let [points (sample-path path :num-points 20)]
    (->> (conj points (first points))
         (partition 2 1)
         (map (fn [[{x1 :x y1 :y}
                    {x2 :x y2 :y}]]
                (* (- x2 x1) (+ y1 y2))))
         (reduce + 0)
         ;; we're in an upside down cartesian system, so negative
         ;; here means clockwise, the case 0 means the path doesn't
         ;; have a dominant clockwise or counter-clockwise portion,
         ;; so "false" also is the correct value for that case
         neg?)))

(defn find-corners [points precision detection-radius]
  (let [d (/ detection-radius precision)
        sample-total (count points)
        cutoff-angle 45
        cutoff-cos-angle (-> cutoff-angle
                             (* Math/PI)
                             (/ 180)
                             Math/cos
                             Math/abs)
        deduping-index-radius d
        raw-corners (->> (range sample-total)
                         (map (fn [index]
                                (let [p (get points index)
                                      p1 (get points (mod (- index d) sample-total))
                                      p2 (get points (mod (+ index d) sample-total))
                                      arm1 (v/sub p1 p)
                                      arm2 (v/sub p2 p)
                                      cos-angle (v/cos-angle arm1 arm2)]
                                  [index cos-angle])))
                         (reduce (fn [aggregator [index cos-angle]]
                                   (if (< (Math/abs cos-angle) cutoff-cos-angle)
                                     (if-let [{last-index :index
                                               last-cos-angle :cos-angle} (last aggregator)]
                                       (if (<= (- index last-index)
                                               deduping-index-radius)
                                         (if (< (Math/abs cos-angle) (Math/abs last-cos-angle))
                                           (-> aggregator
                                               pop
                                               (conj {:index index
                                                      :cos-angle cos-angle}))
                                           aggregator)
                                         (conj aggregator {:index index
                                                           :cos-angle cos-angle}))
                                       [{:index index
                                         :cos-angle cos-angle}])
                                     aggregator))
                                 []))
        first-corner (first raw-corners)
        last-corner (last raw-corners)]
    (if (and (> (count raw-corners) 1)
             (-> (:index first-corner)
                 (+ sample-total)
                 (- (:index last-corner))
                 Math/abs
                 (<= deduping-index-radius)))
      (if (< (:cos-angle first-corner)
             (:cos-angle last-corner))
        (-> raw-corners
            drop-last
            vec)
        (subvec raw-corners 1))
      raw-corners)))

(defn- add-max-radius-to-corners [corners num-points]
  (case (count corners)
    0 []
    1 (let [corner (first corners)]
        [(assoc corner
                :max-radius-left (-> num-points
                                     (quot 2)
                                     dec)
                :max-radius-right (-> num-points
                                      (quot 2)
                                      dec))])
    (->> (concat [(last corners)] corners [(first corners)])
         (partition 3 1)
         (mapv (fn [[{previous-index :index} {index :index :as corner} {next-index :index}]]
                 (assoc corner
                        :max-radius-left (-> index
                                             (- previous-index)
                                             (mod num-points)
                                             (quot 2)
                                             dec)
                        :max-radius-right (-> next-index
                                              (- index)
                                              (mod num-points)
                                              (quot 2)
                                              dec)))))))

(defn round-corners [path corner-radius smoothing]
  (cond-> (if (zero? corner-radius)
            path
            (let [precision 0.1
                  path-points (sample-path path
                                           :start-offset 0
                                           :precision precision)
                  sample-total (count path-points)
                  diff-index (-> corner-radius
                                 (/ precision)
                                 Math/floor)
                  ;; the loop walks the corners in path order, except that a corner whose
                  ;; rounding wraps past the end of the path must come first, because the
                  ;; path then starts after it
                  corners (let [corners (add-max-radius-to-corners (find-corners path-points precision 3)
                                                                   sample-total)
                                {:keys [index max-radius-right]} (peek corners)]
                            (if (and index
                                     (>= (+ index (min diff-index max-radius-right))
                                         sample-total))
                              (into [(peek corners)] (pop corners))
                              corners))]
              (-> (loop [[corner & rest] corners
                         new-path-points []
                         last-index 0
                         final-index (count path-points)]
                    (if-let [{:keys [index max-radius-left max-radius-right]} corner]
                      (let [start-index (-> index
                                            (- (min diff-index max-radius-left))
                                            (mod sample-total))
                            end-index (-> index
                                          (+ (min diff-index max-radius-right))
                                          (mod sample-total))
                            corner-p (get path-points index)
                            start-p1 (get path-points start-index)
                            start-p2 (get path-points (-> start-index
                                                          inc
                                                          (mod sample-total)))
                            end-p1 (get path-points end-index)
                            end-p2 (get path-points (-> end-index
                                                        dec
                                                        (mod sample-total)))
                            patch-path (make-path
                                        [["M" start-p1]
                                         ["L" start-p2]
                                         ["C"
                                          (-> corner-p
                                              (v/sub start-p2)
                                              (v/mul 0.5)
                                              (v/add start-p2))
                                          (-> corner-p
                                              (v/sub end-p2)
                                              (v/mul 0.5)
                                              (v/add end-p2))
                                          end-p2]
                                         ["L" end-p1]])
                            rounded-corner-points (sample-path patch-path
                                                               :precision precision)
                            new-last-index (inc end-index)
                            new-final-index (if (> start-index end-index)
                                              start-index
                                              final-index)
                            new-path-points (-> new-path-points
                                                (cond->
                                                  (and (<= 0 start-index)
                                                       (< start-index end-index)
                                                       (< end-index (count path-points))) (concat (subvec path-points last-index start-index)))
                                                (concat rounded-corner-points)
                                                vec)]
                        (recur rest new-path-points new-last-index new-final-index))
                      (cond-> new-path-points
                        (< last-index final-index) (concat (subvec path-points last-index final-index)))))
                  (catmullrom-path (closed? path)))))
    (pos? smoothing) (simplify-path smoothing)))

(defn arc [point-1 anchor-out anchor-in point-2 & {:keys [mirror-at]}]
  (let [[point-1 anchor-out anchor-in point-2] (cond->> [point-1 anchor-out anchor-in point-2]
                                                 mirror-at (map (fn [{:keys [x y]}]
                                                                  (v/Vector. (- (* 2 (:x mirror-at)) x) y))))]
    ["c"
     (v/sub anchor-out point-1)
     (v/sub anchor-in point-1)
     (v/sub point-2 point-1)]))

(defn- shape? [shape]
  (not (str/blank? shape)))

(defn- apply-offset [shape distance join]
  (when (shape? shape)
    (let [original-path (paper/Path. shape)
          path (some-> (.offset PaperOffset
                                original-path
                                distance
                                (clj->js {:join join
                                          :insert false}))
                       .-pathData)
          ;; there might be multiple closed paths in the result, find the one with the largest area
          ;; and assume that's the one we want
          sub-paths (some-> path
                            (str/split #"[zZ]"))
          longest (some->> sub-paths
                           (sort-by (fn [path]
                                      (-> (paper/Path. (str path "z"))
                                          .-area
                                          Math/abs)) >)
                           first)]
      (when longest
        (paper/Path. (str longest "z"))))))

(def ^:private shrink-step
  (cache/memoize
   ::shrink-step
   (fn shrink-step [shape distance join]
     (when (shape? shape)
       (let [original-path (paper/Path. shape)
             outline-left (apply-offset shape (- distance) join)]
        ;; The path might be clockwise, then (- distance) is the
        ;; correct offset for the inner path; we expect that path
        ;; to surround a smaller area, so use it, if that's true, otherwise
        ;; use the offset on the other side (distance).
        ;; Escutcheon paths are clockwise, so testing for that
        ;; first should avoid having to do both calculations in
        ;; most cases.
         (if (<= (Math/abs (.-area outline-left))
                 (Math/abs (.-area original-path)))
           (.-pathData outline-left)
           (.-pathData (apply-offset shape distance join))))))))

(defn- safe-shrink-step [shape distance join]
  (try
    (shrink-step shape distance join)
    (catch :default _
      (log/error nil "Endless loop while using paperjs-offset"))))

(defn- shrink-stepwise [shape distance join]
  (let [max-step 1]
    (loop [shape shape
           distance distance]
      (cond
        ;; repeated (- distance max-step) can leave a float residue like 1.8e-15,
        ;; and offsetting by such a distance overflows the stack in paperjs-offset
        (< distance 1e-6) shape
        (<= distance max-step) (safe-shrink-step shape distance join)
        :else (let [next-shape (safe-shrink-step shape max-step join)]
                (if next-shape
                  (recur next-shape (- distance max-step))
                  shape))))))

(defn- keeps-distance?
  "Whether the outline of candidate stays inside shape and about distance away
  from its outline, as a correct inward offset does. Offsets that went wrong
  either loop back to the outline or collapse into slivers near it."
  [shape candidate distance]
  (when (shape? candidate)
    (let [original-path (paper/Path. shape)
          candidate-path (paper/Path. candidate)
          candidate-length (.-length candidate-path)
          num-samples 60]
      (and (pos? candidate-length)
           (every? (fn [i]
                     (let [^js point (.getPointAt candidate-path (* candidate-length (/ i num-samples)))]
                       (and point
                            (.contains original-path point)
                            (>= (.getDistance (.getNearestPoint original-path point) point)
                                (* 0.8 distance)))))
                   (range num-samples))))))

(def shrink-shape
  "Shrinks shape by distance. Offsetting in small steps is usually more exact,
  but artifacts at concave rounded corners can add up until the shape collapses
  far too early; a single offset by the full distance avoids that, but loops on
  some intricate outlines. Of the two, the larger result that keeps the distance
  wins."
  (cache/memoize
   ::shrink-shape
   (fn shrink-shape [shape distance join]
     (when (shape? shape)
       (let [join (case join
                    :round "round"
                    :bevel "bevel"
                    "miter")
             stepwise (shrink-stepwise shape distance join)]
         (if (<= distance 1)
           stepwise
           (let [valid (filter #(keeps-distance? shape % distance)
                               [stepwise
                                (safe-shrink-step shape distance join)])]
             (if (seq valid)
               (apply max-key #(Math/abs (.-area (paper/Path. %))) valid)
               stepwise))))))))

(defn intersect-shapes [shape1 shape2]
  (when (and (shape? shape1) (shape? shape2))
    (-> (paper/Path. shape1)
        (.intersect (paper/Path. shape2))
        .-pathData)))

(defn subtract-shape [shape1 shape2]
  (if (shape? shape2)
    (when (shape? shape1)
      (-> (paper/Path. shape1)
          (.subtract (paper/Path. shape2))
          .-pathData))
    shape1))
