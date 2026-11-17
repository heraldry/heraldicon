(ns heraldicon.heraldry.escutcheon-test
  (:require
   [cljs.test :refer-macros [deftest is testing]]
   [heraldicon.heraldry.escutcheon :as escutcheon]))

(deftest flag-without-dimensions
  (testing "missing flag values fall back to the option defaults"
    (is (= (escutcheon/data :flag nil nil nil nil nil)
           (escutcheon/data :flag 3 2 0 0 0)))
    (is (= (escutcheon/data :flag 5 nil nil nil nil)
           (escutcheon/data :flag 5 2 0 0 0)))))
