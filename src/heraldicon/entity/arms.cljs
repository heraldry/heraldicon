(ns heraldicon.entity.arms
  (:require
   [clojure.walk :as walk]
   [heraldicon.config :as config]
   [heraldicon.entity.id :as id]))

(defn short-url [arms-data & {:keys [without-version?]}]
  (if (= (config/get :stage) "prod")
    (let [{:keys [id version]} arms-data]
      (when (and id version)
        (if without-version?
          (str "https://coa.to/" (id/for-url id))
          (str "https://coa.to/" (id/for-url id) "/" version))))
    "https://dev"))

(defn charge-variants [data]
  (->> data
       (tree-seq #(or (map? %)
                      (vector? %)
                      (seq? %)) seq)
       (filter #(and (map? %)
                     (some-> % :type namespace (= "heraldry.charge.type"))
                     (-> % :variant :id)))
       (map :variant)
       set))

(defn used-ribbons [data]
  (->> data
       (tree-seq #(or (map? %)
                      (vector? %)
                      (seq? %)) seq)
       (filter #(and (map? %)
                     (some-> % :type (isa? :heraldry/motto))
                     (:ribbon-variant %)))
       (map :ribbon-variant)
       set))

(defn used-escutcheons [data]
  (->> data
       (tree-seq #(or (map? %)
                      (vector? %)
                      (seq? %)) seq)
       (filter #(and (map? %)
                     (some-> % :type (isa? :heraldry.charge.type/escutcheon))
                     (:escutcheon %)
                     (-> %
                         :escutcheon
                         #{:none
                           :root}
                         not)))
       (map :escutcheon)
       set))

(defn- type->extent [orientation]
  ;; a :type next to an :extent can only come from a cached old client, which
  ;; makes it the more recent choice
  (if (contains? orientation :type)
    (-> orientation
        (assoc :extent (:type orientation))
        (dissoc :type))
    orientation))

(defn upgrade-data
  "Upgrades arms data written by older versions of the editor: renames
   :type to :extent in orientation maps."
  [data]
  (walk/postwalk (fn [node]
                   (if (and (map? node)
                            (map? (:orientation node)))
                     (update node :orientation type->extent)
                     node))
                 data))
