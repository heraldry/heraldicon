(ns heraldicon.heraldry.line.closed-path
  (:require
   [heraldicon.heraldry.line.core :as line]
   [heraldicon.math.vector :as v]
   [heraldicon.svg.intersection :as intersection]
   [heraldicon.svg.path :as path]
   [heraldicon.util.cache :as cache]))

(def ^:private add-normals
  (cache/memoize
   ::add-normals
   (fn add-normals [points]
     (->> (concat [(last points)]
                  points
                  [(first points)])
          (partition 3 1)
          (mapv (fn [[p1 p2 p3]]
               ;; this adds the normal to the LEFT in vector direction p1 -> p3,
               ;; which for a clockwise closed path means the normals are pointing
               ;; outwards
                  (assoc p2 :normal (-> p3
                                        (v/sub p1)
                                        v/orthogonal
                                        v/normal))))))))

(defn- get-point-on-curve [points x-steps x]
  (let [index (-> x
                  (/ x-steps)
                  Math/floor
                  (mod (count points)))
        next-index (-> index
                       inc
                       (mod (count points)))
        p1 (get points index)
        p2 (get points next-index)
        t (mod x x-steps)]
    (-> (v/mul p1 t)
        (v/add (v/mul p2 (- 1 t)))
        (assoc :normal (-> (v/mul (:normal p1) t)
                           (v/add (v/mul (:normal p2) (- 1 t)))
                           v/normal)))))

(defn- dist-to-corner [x {corner-x :x} full-length]
  (min (-> x (- corner-x) Math/abs)
       (-> x (+ full-length) (- corner-x) Math/abs)
       (-> x (- corner-x) (- full-length) Math/abs)))

(defn- process-y-value [x y full-length corners damping-radius damping-mode]
  (let [process-fn (case damping-mode
                     :clamp-to-zero (constantly 0)
                     :linear-damping (fn [y dist]
                                       (-> dist
                                           (/ damping-radius)
                                           (* y)))
                     :square-root-damping (fn [y dist]
                                            (-> dist
                                                (/ damping-radius)
                                                Math/sqrt
                                                (* y))))]
    (if (zero? damping-radius)
      y
      (if-let [dist (->> corners
                         (keep (fn [corner]
                                 (let [dist (dist-to-corner x corner full-length)]
                                   (when (<= dist damping-radius)
                                     dist))))
                         sort
                         first)]
        (process-fn y dist)
        y))))

(def modify-path
  (cache/memoize
   ::modify-path
   (fn modify-path [path {:keys [type
                                 width
                                 spacing
                                 corner-damping-radius
                                 corner-damping-mode]
                          :as line} environment & {:keys [outer-shape?]}]
     (if (or (not (contains? line/kinds-pattern-map type))
             (empty? (path/sample-path path :num-points 2)))
       ;; the edge of a bordure or orle shrunk away entirely has nothing to
       ;; pattern; neither has a line without a known type, which an orle's
       ;; shape was seen to render with, likely before the line's options settled
       path
       (let [pattern-data (get line/kinds-pattern-map type)
             guiding-path (cond-> path
                            (not (path/clockwise? path)) (->
                                                           path/parse-path
                                                           path/reverse
                                                           path/to-svg))
             full-length (-> guiding-path
                             path/parse-path
                             path/length)
             repetitions (-> (/ full-length (* width (+ 1 (or spacing 0))))
                             Math/floor
                             inc)
             pattern-width (/ full-length repetitions)
             pattern-width-without-spacing (/ pattern-width (+ 1 (or spacing 0)))
             precision 0.05
             line-function (:function pattern-data)
             {line-data :line
              line-start :line-start
              real-pattern-width :pattern-width} (line/pattern-line-with-offset
                                                  (assoc line
                                                         :width pattern-width-without-spacing
                                                         :offset 0)
                                                  pattern-width-without-spacing
                                                  line-function
                                                  {:num-repetitions 1})
             offset (-> line
                        :offset
                        (or 0)
                        (* pattern-width-without-spacing))
             fess (-> environment :points :fess)
             top (-> environment :points :top)
             intersection (intersection/last-with-shape fess top guiding-path)
             start-offset (-> intersection
                              :t2
                              (* full-length))
             path-points (-> guiding-path
                             (path/sample-path :precision precision
                                               :start-offset start-offset)
                             add-normals)
             sample-total (count path-points)
             path-x-steps (/ full-length sample-total)
             line-pattern-path (-> line-data
                                   path/make-path
                                   (->> (str "M0,0")))
             line-pattern-parsed-path (path/parse-path line-pattern-path)
             sample-per-pattern (-> line-pattern-parsed-path
                                    path/length
                                    (/ precision)
                                    Math/floor)
             line-pattern-points (path/points line-pattern-parsed-path sample-per-pattern)
             corners (mapv (fn [{:keys [index]
                                 :as corner}]
                             (assoc corner :x (* index path-x-steps)))
                           (path/find-corners path-points precision 3))]
         (-> (for [pattern-i (range repetitions)
                   pattern-point line-pattern-points]
               (let [real-point (-> (v/add pattern-point line-start)
                                    (v/mul pattern-width)
                                    (v/div real-pattern-width))
                     x-in-pattern (:x real-point)
                     x-on-path (-> pattern-i
                                   (* full-length)
                                   (/ repetitions)
                                   (+ x-in-pattern)
                                   (+ offset))
                     point-on-curve (get-point-on-curve path-points path-x-steps x-on-path)
                     y-dir (:normal point-on-curve)
                     y-value (process-y-value x-on-path (:y real-point) full-length corners
                                              corner-damping-radius corner-damping-mode)]
            ;; the y-value will usually be negative, but the normals
            ;; will also point outwards from the shape, so this will
            ;; build a path on the inside of the shape
            ;; however, if outer-shape? is true, then flip the normal
                 (-> y-dir
                     (cond->
                       outer-shape? (v/mul -1))
                     (v/mul y-value)
                     (v/add point-on-curve))))
             (->> (map-indexed (fn [idx p]
                                 [(if (zero? idx)
                                    "M" "L") p])))
             path/make-path
             (str "z")))))))
