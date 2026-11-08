(ns heraldicon.svg.core-test
  (:require
   [cljs.test :refer-macros [deftest is testing]]
   [heraldicon.svg.core :as svg]))

(deftest parse-css-rules
  (testing "rules with selector lists and declarations"
    (is (= (#'svg/parse-css-rules ".st0{fill:#FFFFFF;stroke-miterlimit:10;}\n.a, #b ,path { stroke : none }")
           [[[".st0"] {:fill "#FFFFFF" :stroke-miterlimit "10"}]
            [[".a" "#b" "path"] {:stroke "none"}]])))

  (testing "comments and at-rules are skipped"
    (is (= (#'svg/parse-css-rules (str "/* exported */ @import url(\"x.css\");\n"
                                       "@font-face { font-family: 'X'; src: url(data:font/woff;base64,AA) }\n"
                                       ".a{fill:red}\n"
                                       "@media screen { .b { fill: blue } }\n"
                                       ".c{stroke:green}"))
           [[[".a"] {:fill "red"}]
            [[".c"] {:stroke "green"}]])))

  (testing "semicolons inside parentheses or quotes don't split declarations"
    (is (= (#'svg/parse-css-rules ".d{ fill: url('data:image/png;base64,AA=='); stroke:none }")
           [[[".d"] {:fill "url('data:image/png;base64,AA==')" :stroke "none"}]])))

  (testing "broken input doesn't throw"
    (is (= (#'svg/parse-css-rules ".e{fill:red")
           [[[".e"] {:fill "red"}]]))))

(deftest sanitize-charge-data
  (testing "drawing elements and their attributes stay"
    (let [data [:svg {:viewBox "0 0 10 10"}
                [:defs {} [:linearGradient {:id "a"} [:stop {:offset "0"}]]]
                [:g {:fill "url(#a)" :transform "translate(1 1)"}
                 [:path {:d "M0 0h1"}]
                 [:use {:href "#b"}]
                 [:image {:href "data:image/png;base64,AAAA"}]]]]
      (is (= (svg/sanitize-charge-data data) data))))

  (testing "namespaced and lower-cased tags count as their element"
    (is (= (svg/sanitize-charge-data [:svg:g {} [:lineargradient {}]])
           [:svg:g {} [:lineargradient {}]])))

  (testing "elements outside the allowlist are removed"
    (is (= (svg/sanitize-charge-data [:svg {}
                                      [:foreignObject {} [:div {} "text"]]
                                      [:style {} ".a{}"]
                                      [:path {:d "M0 0"}]])
           [:svg {} nil nil [:path {:d "M0 0"}]])))

  (testing "event attributes are removed"
    (is (= (svg/sanitize-charge-data [:rect {:width "1" :onload "noop" :onClick "noop"}])
           [:rect {:width "1"}])))

  (testing "links other than fragments and embedded images are removed"
    (is (= (svg/sanitize-charge-data [:g {}
                                      [:use {:href "https://example.com/x.svg#b"}]
                                      [:image {:xlink:href "https://example.com/x.png"}]])
           [:g {}
            [:use {}]
            [:image {}]])))

  (testing "links become groups, keeping their content"
    (is (= (svg/sanitize-charge-data [:a {:href "https://example.com" :transform "scale(2)"}
                                      [:path {:d "M0 0"}]])
           [:g {:transform "scale(2)"} [:path {:d "M0 0"}]])))

  (testing "masks are removed"
    (is (= (svg/sanitize-charge-data [:g {}
                                      [:mask {:id "m"} [:rect {:fill "#fff"}]]
                                      [:path {:d "M0 0" :mask "url(#m)" :style {:mask "url(#m)"}}]])
           [:g {}
            nil
            [:path {:d "M0 0" :style {}}]])))

  (testing "filters are removed"
    (is (= (svg/sanitize-charge-data [:g {}
                                      [:filter {:id "f"} [:feColorMatrix {:values "-1 0 0 0 1"}]]
                                      [:g {:filter "url(#f)" :style {:filter "url(#f)"}}
                                       [:path {:d "M0 0"}]]])
           [:g {}
            nil
            [:g {:style {}}
             [:path {:d "M0 0"}]]])))

  (testing "references stay, as long as they refer into the charge"
    (is (= (svg/sanitize-charge-data [:g {}
                                      [:clipPath {:id "a"} [:path {:d "M0 0"}]]
                                      [:g {:clip-path "url(#a)"}]
                                      [:g {:clip-path "url('#a')"}]
                                      [:g {:clip-path "none"}]
                                      [:g {:clip-path "url(https://example.com/x.svg#a)"}]
                                      [:path {:fill "url(#g)" :stroke "url(//example.com/x.svg#g)"}]
                                      [:path {:style {:filter "url(http://example.com/f.svg#f)" :fill "#000"}}]])
           [:g {}
            [:clipPath {:id "a"} [:path {:d "M0 0"}]]
            [:g {:clip-path "url(#a)"}]
            [:g {:clip-path "url('#a')"}]
            [:g {:clip-path "none"}]
            [:g {}]
            [:path {:fill "url(#g)"}]
            [:path {:style {:fill "#000"}}]]))))

(defn- upload [data]
  (-> data
      svg/fix-string-style-values
      svg/process-style-blocks
      svg/strip-unnecessary-parts
      svg/fix-attribute-and-tag-names))

(deftest style-blocks
  (testing "class rules apply to elements with several classes, also from a style block without a type"
    (is (= (upload [:svg {}
                    [:style {} ".B{fill:#917a3b}.C{stroke:#231f20}.F{fill:#75632d}"]
                    [:path {:class "B C" :d "M0 0"}]
                    [:g {:class " F "} [:path {:d "M1 1"}]]
                    [:path {:class "F" :fill "#ffffff" :d "M2 2"}]])
           [:svg {}
            nil
            [:path {:fill "#917a3b" :stroke "#231f20" :d "M0 0"}]
            [:g {:fill "#75632d"} [:path {:d "M1 1"}]]
            [:path {:fill "#ffffff" :d "M2 2"}]]))))

(deftest referenced-ids
  (testing "uploads keep the ids that something refers to, and only those"
    (is (= (upload [:svg {}
                    [:defs {}
                     [:clippath {:id "a" :class "c"} [:path {:id "p" :d "M0 0"}]]
                     [:lineargradient {:id "g" :spreadmethod "reflect"}
                      [:stop {:offset "0" :style "stop-color:#ff0000;stop-opacity:0.5"}]]
                     [:pattern {:id "pt" :viewbox "0 0 2 2" :patterncontentunits "objectBoundingBox"}]
                     [:path {:id "u" :d "M1 1"}]
                     [:radialgradient {:id "unused"}]]
                    [:g {:id "x" :class "c" :style "clip-path:url(#a)"}
                     [:rect {:style "fill:url(#g)" :stroke "url(#pt)"}]
                     [:use {:xlink:href "#u"}]]])
           [:svg {}
            [:defs {}
             [:clipPath {:id "a"} [:path {:d "M0 0"}]]
             [:linearGradient {:id "g" :spreadMethod "reflect"}
              [:stop {:offset "0" :stop-color "#ff0000" :stop-opacity "0.5"}]]
             [:pattern {:id "pt" :viewBox "0 0 2 2" :patternContentUnits "objectBoundingBox"}]
             [:path {:id "u" :d "M1 1"}]
             [:radialGradient {}]]
            [:g {:clip-path "url(#a)"}
             [:rect {:fill "url(#g)" :stroke "url(#pt)"}]
             [:use {:href "#u"}]]])))

  (testing "the colour editor's ids don't replace them, and saving removes only its own"
    (let [data [:g {}
                [:clipPath {:id "a" :fill "#000"} [:path {:d "M0 0" :fill "#000"}]]
                [:g {:clip-path "url(#a)"}]]
          with-ids (svg/add-ids data)]
      (is (= (get-in with-ids [2 1 :id]) "a"))
      (is (some? (get-in with-ids [2 2 1 :id])))
      (is (= (svg/strip-ids with-ids) data)))))
