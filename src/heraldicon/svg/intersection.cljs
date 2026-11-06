(ns heraldicon.svg.intersection
  (:require
   ["paper" :as paper]
   [heraldicon.math.vector :as v]
   [heraldicon.util.cache :as cache]))

(def ^:private path-intersection
  (cache/memoize
   ::path-intersection
   (fn path-intersection [path1 path2]
     (try
       (let [p1 (paper/Path. path1)
             p2 (paper/Path. path2)]
         (into []
               (map (fn [^js/Object location]
                      (assoc (v/Vector. (.. location -point -x)
                                        (.. location -point -y))
                             :t1 (/ (.. location -offset) (.-length p1))
                             :t2 (/ (.. location -intersection -offset) (.-length p2)))))
               (.getIntersections p1 p2)))
       (catch :default _
         ; TODO: This is a hack, sometimes moving ordinaries around will result in
         ; a temporary situation where the moved ordinary is still rendered in the wrong
         ; place, with certain properties becoming nil or otherwise unreliable.
         ; In that case these paths might contain "Infinity", which would crash the program,
         ; but a frame afterwards everything is updated properly and all is well.
         ; So for now catch this error and assume there's no intersection.
         [])))))

(defn with-shape [from to shape & {:keys [default?]}]
  (let [direction (v/normal (v/sub to from))
        inf (v/mul direction 1000)
        line-path (str "M" (v/->str (v/sub from inf))
                       "L" (v/->str (v/add to inf)))
        intersections (sort-by :t1 (path-intersection line-path shape))
        first-intersection (first intersections)
        last-intersection (last intersections)]
    (if (and default?
             (not last-intersection))
      [from to]
      [first-intersection last-intersection])))

(defn last-with-shape [from to shape & {:keys [default?
                                               relative?]}]
  (let [direction (if relative?
                    to
                    (v/sub to from))
        direction (v/normal direction)
        inf (v/mul direction 1000)
        line-path (str "M" (v/->str from)
                       "L" (v/->str (v/add from inf)))
        intersections (sort-by :t1 (filter (comp pos? :t1) (path-intersection line-path shape)))
        last-intersection (last intersections)]
    (if (and default?
             (not last-intersection))
      (if relative?
        (v/add to from)
        to)
      last-intersection)))
