(ns heraldicon.svg.colourized-fills-test
  (:require
   [cljs.test :refer-macros [deftest is testing]]
   [heraldicon.svg.colourized-fills :as colourized-fills]))

(deftest transfer
  (testing "fills move to the matching elements, including inherited ones"
    (is (= (colourized-fills/transfer [:g {:fill "#000000"}
                                       [:path {:d "M1 1h1" :fill "#1aca50"}]
                                       [:g {:fill "#9127b7"}
                                        [:path {:d "M2 2h1"}]]
                                       [:path {:d "M3 3h1" :fill "#ffffff"}]]
                                      [:svg {}
                                       [:path {:d "M 1 1 H 2" :fill "#f3f3f3"}]
                                       [:path {:d "M 2 2 H 3" :fill "#f3f3f3"}]
                                       [:path {:d "M 3 3 H 4" :fill "#ffffff"}]]
                                      #{"#1aca50" "#9127b7"})
           {:data [:svg {}
                   [:path {:d "M 1 1 H 2" :fill "#1aca50"}]
                   [:path {:d "M 2 2 H 3" :fill "#9127b7"}]
                   [:path {:d "M 3 3 H 4" :fill "#ffffff"}]]
            :transferred #{"#1aca50" "#9127b7"}})))

  (testing "a merged old path stands for the new paths it was made from"
    (is (= (:data (colourized-fills/transfer [:g {}
                                              [:path {:d "M1 1h1M5 5h1" :fill "#1aca50"}]]
                                             [:svg {}
                                              [:path {:d "M 1 1 H 2" :fill "#f3f3f3"}]
                                              [:path {:d "M 5 5 H 6" :fill "#f3f3f3"}]]
                                             #{"#1aca50"}))
           [:svg {}
            [:path {:d "M 1 1 H 2" :fill "#1aca50"}]
            [:path {:d "M 5 5 H 6" :fill "#1aca50"}]])))

  (testing "nothing is transferred if the elements don't correspond"
    (is (nil? (colourized-fills/transfer [:g {} [:path {:d "M1 1h1" :fill "#1aca50"}]]
                                         [:svg {} [:path {:d "M 9 9 H 10" :fill "#f3f3f3"}]]
                                         #{"#1aca50"})))
    (is (nil? (colourized-fills/transfer [:g {} [:path {:d "M1 1h1" :fill "#1aca50"}]]
                                         [:svg {}
                                          [:path {:d "M 1 1 H 2" :fill "#f3f3f3"}]
                                          [:path {:d "M 5 5 H 6" :fill "#f3f3f3"}]]
                                         #{"#1aca50"}))))

  (testing "masks are skipped, uploads strip them"
    (is (= (:transferred (colourized-fills/transfer [:g {}
                                                     [:mask {} [:rect {:width "1"}]]
                                                     [:path {:d "M1 1h1" :fill "#1aca50"}]]
                                                    [:svg {}
                                                     [:path {:d "M 1 1 H 2" :fill "#f3f3f3"}]]
                                                    #{"#1aca50"}))
           #{"#1aca50"}))))
