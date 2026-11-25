(ns heraldicon.heraldry.charge.other-test
  (:require
   [cljs.test :refer-macros [deftest is testing]]
   [heraldicon.heraldry.charge.other :as other]
   [heraldicon.svg.core :as svg]))

(deftest with-fill-handlers
  (let [clicked (atom [])
        event #js {:stopPropagation (fn [])
                   :preventDefault (fn [])}
        data (#'other/with-fill-handlers
              (svg/sanitize-charge-data
               [:g {}
                [:path {:id "a" :fill "#ff0000" :d "M0 0h1"}]
                [:path {:d "M0 0h1"}]])
              #(swap! clicked conj %))
        [_ _ filled unfilled] data]
    (testing "an element with a fill reports its attributes when clicked"
      ((-> filled second :on-click) event)
      (is (= @clicked [{:id "a" :fill "#ff0000" :d "M0 0h1"}]))
      (is (= (-> filled second :style) {:cursor "pointer"})))

    (testing "an element without a fill stays as it is"
      (is (= unfilled [:path {:d "M0 0h1"}])))))
