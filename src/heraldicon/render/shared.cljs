(ns heraldicon.render.shared
  (:require
   [heraldicon.context :as c]
   [heraldicon.interface :as interface]
   [heraldicon.render.options :as render.options]))

(defmethod interface/options :heraldry/render-options [context]
  (render.options/build {:mode (interface/get-raw-data (c/++ context :mode))
                         :texture (interface/get-raw-data (c/++ context :texture))
                         :escutcheon (interface/get-raw-data (c/++ context :escutcheon))
                         :scope (interface/get-raw-data (c/++ context :scope))
                         :collection? (= (interface/get-raw-data (c/++ (c/-- context) :type))
                                         :heraldicon.entity.collection/data)}))
