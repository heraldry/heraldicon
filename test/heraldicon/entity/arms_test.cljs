(ns heraldicon.entity.arms-test
  (:require
   [cljs.test :refer-macros [deftest is testing]]
   [heraldicon.entity.arms :as arms]))

(def ^:private pile
  {:type :heraldry.ordinary.type/pile
   :anchor {:point :chief}
   :orientation {:point :fess
                 :type :point}})

(defn- arms-with [component]
  {:achievement {:coat-of-arms {:type :heraldry/coat-of-arms
                                :field {:type :heraldry.field.type/plain
                                        :components [component]}}}})

(deftest upgrade-data
  (testing "orientation :type becomes :extent"
    (is (= (arms/upgrade-data (arms-with pile))
           (arms-with (assoc pile :orientation {:point :fess
                                                :extent :point})))))

  (testing "a :type from an old client wins over an existing :extent"
    (is (= (arms/upgrade-data (arms-with (assoc-in pile [:orientation :extent] :edge)))
           (arms-with (assoc pile :orientation {:point :fess
                                                :extent :point})))))

  (testing "other :type keys stay untouched"
    (let [data (arms-with (assoc pile :orientation {:point :fess}))]
      (is (= (arms/upgrade-data data) data))))

  (testing "nested fields are upgraded too"
    (let [per-pile {:type :heraldry.field.type/per-pile
                    :orientation {:point :bottom
                                  :type :edge}}]
      (is (= (arms/upgrade-data (arms-with {:type :heraldry.charge.type/roundel
                                            :field per-pile}))
             (arms-with {:type :heraldry.charge.type/roundel
                         :field (assoc per-pile :orientation {:point :bottom
                                                              :extent :edge})})))))

  (testing "charge group strips without a :type get one"
    (let [strip {:type :heraldry.charge-group.element.type/strip
                 :slots [0 0]}]
      (is (= (arms/upgrade-data (arms-with {:type :heraldry.charge-group.type/columns
                                            :strips [{:slots [0 0]} strip]}))
             (arms-with {:type :heraldry.charge-group.type/columns
                         :strips [strip strip]}))))))

(def ^:private lion
  {:type :heraldry.charge.type/lion
   :field {:type :heraldry.field.type/plain
           :tincture :or}})

(defn- subfield [field]
  {:type :heraldry.subfield.type/field
   :field field})

(defn- chequy [& subfields]
  {:type :heraldry.field.type/chequy
   :fields (vec subfields)})

(deftest scrub-hidden-data
  (testing "components and partitions in pattern subfields are dropped"
    (is (= (arms/scrub-hidden-data
            (arms-with (chequy (subfield {:type :heraldry.field.type/plain
                                          :tincture :azure
                                          :pattern-scaling 2
                                          :components [lion]})
                               (subfield {:type :heraldry.field.type/per-pale
                                          :fields [(subfield {:type :heraldry.field.type/plain
                                                              :tincture :gules})]
                                          :components [lion]}))))
           (arms-with (chequy (subfield {:type :heraldry.field.type/plain
                                         :tincture :azure
                                         :pattern-scaling 2})
                              (subfield {:type :heraldry.field.type/plain}))))))

  (testing "references and the pattern field's own components stay"
    (let [data (arms-with (assoc (chequy (subfield {:type :heraldry.field.type/plain
                                                    :tincture :azure})
                                         {:type :heraldry.subfield.type/reference
                                          :index 0})
                                 :components [lion]))]
      (is (= (arms/scrub-hidden-data data) data))))

  (testing "partition subfields keep their components"
    (let [data (arms-with {:type :heraldry.field.type/per-pale
                           :fields [(subfield (assoc (:field lion) :components [lion]))]})]
      (is (= (arms/scrub-hidden-data data) data))))

  (testing "nested pattern fields are scrubbed too"
    (is (= (arms/scrub-hidden-data
            (arms-with (assoc lion :field (chequy (subfield (assoc (:field lion) :components [lion]))))))
           (arms-with (assoc lion :field (chequy (subfield (:field lion)))))))))
