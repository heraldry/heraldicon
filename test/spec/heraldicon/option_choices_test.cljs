(ns spec.heraldicon.option-choices-test
  "Every value a choice option offers in the editor must pass the entity spec
  the backend validates saves with, or saving the entity fails."
  (:require
   [cljs.spec.alpha :as s]
   [cljs.test :refer-macros [deftest is]]
   [heraldicon.heraldry.field.core :as field]
   [heraldicon.heraldry.template :as template]
   [heraldicon.interface :as interface]
   [heraldicon.options :as options]
   [heraldicon.shared]
   [re-frame.db]
   [spec.heraldicon.specs]))

(def ^:private arms
  (-> template/arms-entity
      (assoc :name "choices")
      (update-in [:data :achievement] merge
                 {:coat-of-arms
                  (assoc template/coat-of-arms
                         :field {:type :heraldry.field.type/per-pale
                                 :line template/line
                                 :fields (field/raw-default-fields :heraldry.field.type/per-pale nil nil nil nil)
                                 :components [(assoc template/ordinary
                                                     :cottising {:cottise-1 template/cottise})
                                              template/charge
                                              template/charge-group
                                              template/semy]})
                  :helms (assoc template/helms
                                :elements [(update template/helm :components conj
                                                   template/torse
                                                   template/crest-charge-group)])
                  :ornaments (assoc template/ornaments
                                    :elements [template/motto
                                               template/slogan
                                               template/mantling-charge
                                               template/compartment-charge
                                               template/ornament-charge-group])})))

(def ^:private root-path
  [:test :arms])

(defn- option-leaf? [option]
  (keyword? (:type option)))

(defn- choice-options
  "[relative-path option] for each choice option in the options map, nested
  option maps included."
  [options]
  (mapcat (fn [[k option]]
            (cond
              (not (map? option)) nil
              (option-leaf? option) (when (= (:type option) :option.type/choice)
                                      [[[k] option]])
              :else (map (fn [[path option]]
                           [(into [k] path) option])
                         (choice-options option))))
          options))

(defn- data-paths
  "The path of every map in the data, relative to it."
  [data]
  (cons []
        (mapcat (fn [[k v]]
                  (map #(into [k] %)
                       (cond
                         (map? v) (data-paths v)
                         (vector? v) (mapcat (fn [index element]
                                               (when (map? element)
                                                 (map #(into [index] %) (data-paths element))))
                                             (range)
                                             v))))
                data)))

(defn- choices-by-path
  "{path-in-entity option} for every choice option of the entity's data.
  A component's own :type is left out: the editor fills in a new type's data when it
  changes, so a bare type swap isn't something a save sends."
  [entity]
  (binding [interface/*static-cache* (atom {})]
    (reset! re-frame.db/app-db (assoc-in {} root-path entity))
    (into {}
          (for [data-path (data-paths entity)
                [option-path option] (choice-options (interface/get-options {:path (into root-path data-path)}))
                :when (not= option-path [:type])]
            [(into data-path option-path) option]))))

(defn- problems-at
  "The spec problems at path or below it. Setting an option of a component the
  data doesn't have yet, e.g. a second cottise, creates the component without
  a :type, a problem at an ancestor of path, whatever the value."
  [entity path value]
  (filter #(= (take (count path) (:in %)) path)
          (::s/problems (s/explain-data :heraldicon.entity/arms (assoc-in entity path value)))))

(defn- invalid-choices [entity]
  (for [[path {:keys [choices]}] (choices-by-path entity)
        value (keys (options/choices->map choices))
        :let [problems (problems-at entity path value)]
        :when (seq problems)]
    {:path path
     :value value
     :via (-> problems first :via last)}))

(deftest fixture-is-valid
  (is (= (s/explain-data :heraldicon.entity/arms arms) nil)))

(deftest fixture-covers-choices
  (let [paths (choices-by-path arms)]
    (is (contains? paths [:data :achievement :render-options :escutcheon]))
    (is (contains? paths [:data :achievement :coat-of-arms :field :line :type]))
    (is (contains? paths [:data :achievement :coat-of-arms :field :components 0 :line :fimbriation :mode]))))

(deftest every-choice-value-passes-the-spec
  (is (= (vec (invalid-choices arms)) [])))
