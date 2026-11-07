(ns heraldicon.entity.arms
  (:require
   [clojure.walk :as walk]
   [heraldicon.config :as config]
   [heraldicon.entity.id :as id]
   [heraldicon.heraldry.field.interface :as field.interface]))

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

(defn- add-strip-types [strips]
  (mapv (fn [strip]
          (cond-> strip
            (and (map? strip)
                 (not (:type strip))) (assoc :type :heraldry.charge-group.element.type/strip)))
        strips))

(defn upgrade-data
  "Upgrades arms data written by older versions of the editor:

  - renames :type to :extent in orientation maps
  - adds the missing :type to charge group strips, which switching a group to
    rows or columns created without one"
  [data]
  (walk/postwalk (fn [node]
                   (cond-> node
                     (and (map? node)
                          (map? (:orientation node))) (update :orientation type->extent)
                     (and (map? node)
                          (vector? (:strips node))) (update :strips add-strip-types)))
                 data))

(defn- pattern-field? [node]
  (and (map? node)
       (some-> node :type namespace (= "heraldry.field.type"))
       (field.interface/tinctures-only? (:type node))))

(defn- scrub-pattern-subfield [subfield]
  (if (= (:type subfield) :heraldry.subfield.type/field)
    (update subfield :field (fn [field]
                              (-> field
                                  (select-keys [:tincture
                                                :pattern-scaling
                                                :pattern-rotation
                                                :pattern-offset-x
                                                :pattern-offset-y])
                                  (assoc :type :heraldry.field.type/plain))))
    subfield))

(defn scrub-hidden-data
  "Reduces the subfields of pattern fields (chequy, lozengy, etc.) to what the
   editor shows for them. Anything else, e.g. components or a partition kept
   from before a type switch, is invisible and would only resurface on a switch
   back to a partition."
  [data]
  (walk/postwalk (fn [node]
                   (cond-> node
                     (and (pattern-field? node)
                          (:fields node)) (update :fields #(mapv scrub-pattern-subfield %))))
                 data))
