(ns heraldicon.entity.terms)

;; increment whenever the terms change, users then have to accept them again
(def current-version
  1)

(defn accepted? [version]
  (and (int? version)
       (>= version current-version)))
