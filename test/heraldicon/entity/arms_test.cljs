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
                                                              :extent :edge})}))))))
