(ns heraldicon.heraldry.charge.interface
  (:require
   [heraldicon.context :as c]
   [heraldicon.interface :as interface]
   [taoensso.timbre :as log]))

(defmulti display-name identity)

(declare options)

(defn- effective-type [context]
  (let [data (interface/get-raw-data (c/++ context :data))
        variant (interface/get-raw-data (c/++ context :variant))
        charge-type (interface/get-raw-data (c/++ context :type))]
    (if (or data
            (seq variant)
            (= charge-type :heraldry.charge.type/preview)
            ;; a type of an uploaded charge, e.g. :heraldry.charge.type/mullet, but
            ;; without its variant
            (and charge-type
                 (not (get-method options charge-type))))
      :heraldry.charge.type/other
      charge-type)))

(defmulti options effective-type)

(defmethod options nil [context]
  (log/warn :not-implemented "charge.options" context)
  [:<>])
